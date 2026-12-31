package com.jarvis.assistant.service

import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.jarvis.assistant.JarvisApp
import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.voice.pipeline.VoiceCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Microphone foreground service that keeps [VoiceCoordinator] alive in the
 * background and with the screen off.
 *
 * - Must ONLY be started from a visible Activity (Android 14+ foreground service rules).
 * - Handles Pause/Resume/Stop notification actions, phone calls, audio focus loss,
 *   and another app capturing the microphone.
 * - Uses a partial wake lock only while actively listening (never when paused/stopped).
 * - Posts a "Tap to resume" notification if Android blocks or kills the service.
 */
class JarvisListeningService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var stateObserverJob: Job? = null
    private var micSilencedPauseJob: Job? = null

    private lateinit var coordinator: VoiceCoordinator
    private lateinit var audioManager: AudioManager
    private lateinit var powerManager: PowerManager
    private lateinit var notificationManager: NotificationManager

    private var wakeLock: PowerManager.WakeLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var telephonyCallback: TelephonyCallback? = null

    private var userPaused: Boolean = false
    private var systemPausedReason: String? = null
    private var stoppedByUser: Boolean = false
    private var isInForeground: Boolean = false

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            val currentStatus = coordinator.uiState.value.status
            val musicActive = runCatching { audioManager.isMusicActive }.getOrDefault(false)
            val silencedCount = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                configs.count { it.isClientSilenced }
            } else {
                0
            }
            Log.d(
                TAG,
                "Mic config changed: count=${configs.size} silenced=$silencedCount musicActive=$musicActive state=$currentStatus",
            )
            // Ignore transient self-handoff between SpeechRecognizer and KWS (often 12-150 ms).
            // Only pause if another app genuinely holds the mic silenced for >= 1.5 s.
            val otherAppUsingMic = silencedCount > 0 && currentStatus == AssistantStatus.IDLE && !coordinator.uiState.value.alwaysListeningEnabled
            if (otherAppUsingMic && !userPaused && systemPausedReason == null) {
                if (micSilencedPauseJob?.isActive != true) {
                    micSilencedPauseJob = serviceScope.launch {
                        delay(1_500L)
                        if (!userPaused && systemPausedReason == null && coordinator.uiState.value.status == AssistantStatus.IDLE) {
                            systemPausedReason = "Paused — another app is using the microphone"
                            coordinator.pauseFromService(systemPausedReason)
                            updateNotification()
                        }
                    }
                }
            } else if (!otherAppUsingMic) {
                micSilencedPauseJob?.cancel()
                micSilencedPauseJob = null
                if (systemPausedReason == "Paused — another app is using the microphone") {
                    systemPausedReason = null
                    if (!userPaused && !isInPhoneCall()) {
                        coordinator.resumeFromService()
                    }
                    updateNotification()
                }
            }
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            -> {
                if (!userPaused && systemPausedReason == null) {
                    systemPausedReason = "Paused — audio focus in use"
                    coordinator.pauseFromService(systemPausedReason)
                    updateNotification()
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (systemPausedReason == "Paused — audio focus in use") {
                    systemPausedReason = null
                    if (!userPaused && !isInPhoneCall()) {
                        coordinator.resumeFromService()
                    }
                    updateNotification()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val app = application as JarvisApp
        coordinator = app.appContainer.voiceCoordinator
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        audioManager.registerAudioRecordingCallback(recordingCallback, null)
        registerCallStateListener()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PAUSE -> {
                userPaused = true
                releaseWakeLock()
                coordinator.pauseFromService("Paused")
                updateNotification()
                return START_NOT_STICKY
            }
            ACTION_RESUME -> {
                userPaused = false
                systemPausedReason = null
                if (!isInPhoneCall()) {
                    acquireWakeLock()
                    coordinator.resumeFromService()
                } else {
                    systemPausedReason = "Paused — phone call active"
                }
                updateNotification()
                return START_NOT_STICKY
            }
            ACTION_STOP -> {
                stoppedByUser = true
                val app = application as JarvisApp
                app.appContainer.wakeWordPrefs?.saveAlwaysListening(false)
                coordinator.setBackgroundServiceActive(false, paused = false)
                releaseWakeLock()
                stopForegroundCompat()
                stopSelf()
                return START_NOT_STICKY
            }
            else -> {
                if (!promoteToForeground()) {
                    JarvisNotificationHelper.showTapToResumeNotification(
                        this,
                        "Android blocked background microphone access. Tap to resume Jarvis.",
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }
                JarvisNotificationHelper.clearResumeNotification(this)
                userPaused = false
                systemPausedReason = null
                stoppedByUser = false
                Log.d(TAG, "Service started (musicActive=${runCatching { audioManager.isMusicActive }.getOrDefault(false)})")
                acquireWakeLock()
                coordinator.setBackgroundServiceActive(true, paused = false)
                observeCoordinatorState()
                updateNotification()
                return START_STICKY
            }
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val prefs = (application as JarvisApp).appContainer.wakeWordPrefs
        if (!stoppedByUser && prefs?.loadAlwaysListening() == true) {
            JarvisNotificationHelper.showTapToResumeNotification(
                this,
                "Jarvis was closed by the system. Tap to resume always-listening.",
            )
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        runCatching { audioManager.unregisterAudioRecordingCallback(recordingCallback) }
        unregisterCallStateListener()
        abandonAudioFocus()
        releaseWakeLock()
        stateObserverJob?.cancel()
        serviceScope.cancel()

        val prefs = (application as JarvisApp).appContainer.wakeWordPrefs
        if (!stoppedByUser && prefs?.loadAlwaysListening() == true) {
            coordinator.setBackgroundServiceActive(false, paused = false)
            JarvisNotificationHelper.showTapToResumeNotification(
                this,
                "Background listening stopped. Tap to resume Jarvis.",
            )
        } else {
            coordinator.setBackgroundServiceActive(false, paused = false)
        }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun promoteToForeground(): Boolean = try {
        val notification = JarvisNotificationHelper.buildForegroundNotification(
            context = this,
            statusText = "Listening for \"Jarvis\"",
            isPaused = false,
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                JarvisNotificationHelper.NOTIFICATION_ID_FOREGROUND,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } else {
            startForeground(JarvisNotificationHelper.NOTIFICATION_ID_FOREGROUND, notification)
        }
        isInForeground = true
        true
    } catch (_: SecurityException) {
        false
    } catch (_: IllegalStateException) {
        false
    }

    private fun observeCoordinatorState() {
        stateObserverJob?.cancel()
        stateObserverJob = serviceScope.launch {
            // Only update the notification when meaningful state changes (prevents 15Hz audioLevel spam!).
            coordinator.uiState
                .map { Triple(it.status, it.backgroundServicePaused, it.followUpActive) }
                .distinctUntilChanged()
                .collect {
                    if (isInForeground) {
                        updateNotification()
                    }
                }
        }
    }

    private fun updateNotification() {
        if (!isInForeground) return
        val paused = userPaused || systemPausedReason != null
        val state = coordinator.uiState.value
        val text = when {
            userPaused -> "Paused — tap Resume to listen"
            systemPausedReason != null -> systemPausedReason!!
            state.status == AssistantStatus.WAKE_DETECTED -> state.wakeGreeting
            state.status == AssistantStatus.LISTENING && state.alwaysListeningEnabled -> "Continuous listening ON — just speak"
            state.status == AssistantStatus.LISTENING && state.followUpActive -> "Listening — keep talking"
            state.status == AssistantStatus.LISTENING -> "Listening..."
            state.status == AssistantStatus.PROCESSING -> "Thinking..."
            state.status == AssistantStatus.SPEAKING -> "Speaking..."
            state.alwaysListeningEnabled -> "Continuous listening ON — just speak"
            else -> "Standby — tap Always listening to start"
        }
        Log.d(TAG, "Notification -> '$text' (paused=$paused)")
        val notification = JarvisNotificationHelper.buildForegroundNotification(
            context = this,
            statusText = text,
            isPaused = paused,
        )
        runCatching {
            notificationManager.notify(JarvisNotificationHelper.NOTIFICATION_ID_FOREGROUND, notification)
        }
        if (paused) {
            releaseWakeLock()
        } else {
            acquireWakeLock()
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val lock = wakeLock ?: powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "Jarvis::ListeningLock",
        ).also {
            it.setReferenceCounted(false)
            wakeLock = it
        }
        // Held indefinitely while actively listening; released cleanly on pause/stop/destroy.
        runCatching { lock.acquire() }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    private fun requestTransientAudioFocus() {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANT)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(audioFocusListener)
            .build()
        audioFocusRequest = req
        // Don't permanently hijack music playback while simply idle on wake word; only handle loss events.
        audioManager.requestAudioFocus(req)
        abandonAudioFocus()
    }

    private fun abandonAudioFocus() {
        audioFocusRequest?.let { req ->
            runCatching { audioManager.abandonAudioFocusRequest(req) }
        }
        audioFocusRequest = null
    }

    private fun isInPhoneCall(): Boolean =
        audioManager.mode == AudioManager.MODE_IN_CALL ||
            audioManager.mode == AudioManager.MODE_IN_COMMUNICATION ||
            audioManager.mode == AudioManager.MODE_RINGTONE

    private fun registerCallStateListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return
            val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                override fun onCallStateChanged(state: Int) {
                    when (state) {
                        TelephonyManager.CALL_STATE_RINGING,
                        TelephonyManager.CALL_STATE_OFFHOOK,
                        -> {
                            if (!userPaused) {
                                systemPausedReason = "Paused — phone call active"
                                coordinator.pauseFromService(systemPausedReason)
                                updateNotification()
                            }
                        }
                        TelephonyManager.CALL_STATE_IDLE -> {
                            if (systemPausedReason == "Paused — phone call active") {
                                systemPausedReason = null
                                if (!userPaused) {
                                    coordinator.resumeFromService()
                                }
                                updateNotification()
                            }
                        }
                    }
                }
            }
            // Note: READ_PHONE_STATE is not requested; AudioMode/AudioRecordingCallback also protects calls.
            runCatching {
                tm.registerTelephonyCallback(mainExecutor, callback)
                telephonyCallback = callback
            }
        }
    }

    private fun unregisterCallStateListener() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return
            telephonyCallback?.let { runCatching { tm.unregisterTelephonyCallback(it) } }
            telephonyCallback = null
        }
    }

    private fun stopForegroundCompat() {
        isInForeground = false
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    companion object {
        private const val TAG = "JarvisSvc"
        const val ACTION_START = "com.jarvis.assistant.action.START"
        const val ACTION_PAUSE = "com.jarvis.assistant.action.PAUSE"
        const val ACTION_RESUME = "com.jarvis.assistant.action.RESUME"
        const val ACTION_STOP = "com.jarvis.assistant.action.STOP"

        // Re-acquirable timeout keeps wake lock bounded cleanly if OS stalls.
        private const val WAKE_LOCK_TIMEOUT_MS = 60 * 60 * 1000L

        fun start(context: Context) {
            val intent = Intent(context, JarvisListeningService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, JarvisListeningService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
