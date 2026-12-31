package com.jarvis.assistant.voice.pipeline

import android.util.Log
import com.jarvis.assistant.brain.BlockedAppsStore
import com.jarvis.assistant.calls.CallLockPolicyGate
import com.jarvis.assistant.calls.ContactMatchResult
import com.jarvis.assistant.calls.FavoritesMatcher
import com.jarvis.assistant.calls.FavoritesStore
import com.jarvis.assistant.calls.HeadsetAndRideModeManager
import com.jarvis.assistant.calls.LocalContact
import com.jarvis.assistant.calls.LocalContactMatcher
import com.jarvis.assistant.calls.LocalContactsLoader
import com.jarvis.assistant.calls.UtilityActionExecutor
import com.jarvis.assistant.core.model.AssistantState
import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.core.model.HistoryItem
import com.jarvis.assistant.core.model.JarvisRoute
import com.jarvis.assistant.data.local.BackendConfig
import com.jarvis.assistant.data.local.BackendConfigStore
import com.jarvis.assistant.data.local.CartesiaConfig
import com.jarvis.assistant.data.local.CartesiaConfigStore
import com.jarvis.assistant.data.local.HistoryRepository
import com.jarvis.assistant.data.remote.BackendResult
import com.jarvis.assistant.data.remote.JarvisBackendClient
import com.jarvis.assistant.diagnostics.DiagnosticsLog
import com.jarvis.assistant.intelligence.OfflineCommandEngine
import com.jarvis.assistant.intelligence.OfflineIntent
import com.jarvis.assistant.intelligence.RouteTarget
import com.jarvis.assistant.reminders.AlertTone
import com.jarvis.assistant.reminders.CustomReminder
import com.jarvis.assistant.reminders.CustomReminderEngine
import com.jarvis.assistant.reminders.ReminderVoiceAction
import com.jarvis.assistant.reminders.ReminderVoiceCommandParser
import com.jarvis.assistant.reminders.TaskReminderChimePlayer
import com.jarvis.assistant.reminders.TaskReminderScheduler
import com.jarvis.assistant.tools.LocalCommandRouter
import com.jarvis.assistant.tools.PhoneToolExecutor
import com.jarvis.assistant.voice.audio.JarvisChimePlayer
import com.jarvis.assistant.voice.stt.SpeechToTextEngine
import com.jarvis.assistant.voice.stt.SpeechToTextEvent
import com.jarvis.assistant.voice.tts.CartesiaTextToSpeechEngine
import com.jarvis.assistant.voice.tts.TextToSpeechEngine
import com.jarvis.assistant.voice.wakeword.WakePhraseResult
import com.jarvis.assistant.voice.wakeword.WakePhraseTokenizer
import com.jarvis.assistant.voice.wakeword.WakeWordEngine
import com.jarvis.assistant.voice.wakeword.WakeWordEvent
import com.jarvis.assistant.voice.wakeword.WakeWordPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.sin

/**
 * Coordinates the full Jarvis voice loop (wake word -> chime + ack -> STT -> n8n -> TTS -> 6s follow-up).
 *
 * Designed to be owned by [com.jarvis.assistant.di.AppContainer] in Stage 1 and
 * lifted straight into a microphone foreground service in Stage 2 without rewriting logic.
 */
class VoiceCoordinator(
    initialState: AssistantState = AssistantState(),
    private val wakeWordEngine: WakeWordEngine? = null,
    private val wakeWordPrefs: WakeWordPreferences? = null,
    private val chimePlayer: JarvisChimePlayer? = null,
    private val sttEngine: SpeechToTextEngine? = null,
    private val ttsEngine: TextToSpeechEngine? = null,
    private val backendConfigStore: BackendConfigStore? = null,
    private val backendClient: JarvisBackendClient? = null,
    private val cartesiaConfigStore: CartesiaConfigStore? = null,
    private val phoneToolExecutor: PhoneToolExecutor? = null,
    private val blockedAppsStore: BlockedAppsStore? = null,
    private val favoritesStore: FavoritesStore? = null,
    private val contactsLoader: LocalContactsLoader? = null,
    private val utilityActionExecutor: UtilityActionExecutor? = null,
    private val headsetAndRideManager: HeadsetAndRideModeManager? = null,
    private val reminderScheduler: TaskReminderScheduler? = null,
    private val customReminderEngine: CustomReminderEngine? = null,
    private val fallbackTtsEngine: TextToSpeechEngine? = null,
    private val historyRepository: HistoryRepository? = null,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    private val isDeviceLockedProvider: () -> Boolean = { false },
    private val postTtsGuardDelayMs: Long = POST_TTS_ECHO_GUARD_MS,
    private val postWakeAckDelayMs: Long = POST_WAKE_ACK_GUARD_MS,
    private val unlockSecretStore: com.jarvis.assistant.control.UnlockSecretStore? = null,
    private val onLaunchUnlock: ((pin: String?, onResult: (Boolean, String) -> Unit) -> Unit)? = null,
    private val localLlmEngine: com.jarvis.assistant.brain.LiteRtLmPlannerEngine? = null,
    private val debugLogger: com.jarvis.assistant.diagnostics.ConversationDebugLogger? = null,
    private val appContext: android.content.Context? = null,
) {
    private val stateMachine = VoiceStateMachine()
    private val offlineEngine = OfflineCommandEngine()
    private val policyGate = com.jarvis.assistant.brain.PolicyGate(
        extraBlockedPackages = { blockedAppsStore?.loadBlockedPackages().orEmpty() },
    )
    private var pendingUnlockPassphrase: Boolean = false
    private var unlockFailedAttempts: Int = 0
    private var pendingCallContact: LocalContact? = null
    private var pendingCallExpiresAtMs: Long = 0L
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    private val initialSensitivity = wakeWordPrefs?.loadSensitivity()
        ?: initialState.wakeSensitivity.coerceIn(0f, 1f)
    private val initialWakePhrase = wakeWordPrefs?.loadWakePhrase()
        ?: initialState.wakePhrase
    private val initialWakeSpec = wakeWordPrefs?.loadWakePhraseSpec()
        ?: WakePhraseTokenizer.DEFAULT_ENCODED_SPEC
    private val initialAlwaysListening = wakeWordPrefs?.loadAlwaysListening()
        ?: initialState.alwaysListeningEnabled
    private val initialReadWhenLocked = wakeWordPrefs?.loadReadDetailsWhenLocked()
        ?: initialState.readDetailsWhenLocked

    private val _uiState = MutableStateFlow(
        initialState.copy(
            wakeWordReady = wakeWordEngine?.isAvailable == true,
            wakeWordLabel = wakeWordEngine?.displayName ?: "Unavailable",
            wakeSensitivity = initialSensitivity,
            wakePhrase = initialWakePhrase,
            alwaysListeningEnabled = initialAlwaysListening,
            readDetailsWhenLocked = initialReadWhenLocked,
        ),
    )
    val uiState: StateFlow<AssistantState> = _uiState.asStateFlow()

    private var pipelineState: VoicePipelineState = VoicePipelineState.INACTIVE
    private var wakeModeDesired: Boolean = wakeWordEngine?.isAvailable == true
    private var activeWakePhraseSpec: String = initialWakeSpec
    private var wakeRetryCount: Int = 0
    private var backgroundServiceActive: Boolean = false
    private var servicePaused: Boolean = false
    private var phraseTestJob: Job? = null
    private var replyTtsSafetyJob: Job? = null
    private var currentConfig: BackendConfig = backendConfigStore?.load() ?: BackendConfig(
        endpointUrl = initialState.backendEndpointUrl,
        headerName = initialState.backendHeaderName,
    )
    private var lastQuery: String = ""
    private var nextEntryNumber = 1

    private var activeFlowJob: Job? = null
    private var processingJob: Job? = null
    private var speakingPulseJob: Job? = null
    private var followUpTimerJob: Job? = null
    private var followUpDeadlineMs: Long = 0L
    private var transientWarningActive: Boolean = false
    private var onHapticPulse: (() -> Unit)? = null
    private var onRequestOverlayPermission: (() -> Unit)? = null
    private var onVibrateAlert: (() -> Unit)? = null

    fun bindDeviceCallbacks(
        haptic: () -> Unit,
        requestOverlay: () -> Unit,
        vibrate: () -> Unit,
    ) {
        onHapticPulse = haptic
        onRequestOverlayPermission = requestOverlay
        onVibrateAlert = vibrate
    }

    fun unbindDeviceCallbacks() {
        onHapticPulse = null
        onRequestOverlayPermission = null
        onVibrateAlert = null
    }

    init {
        ttsEngine?.let { engine ->
            scope.launch {
                engine.isReady.collect { ready ->
                    _uiState.update {
                        it.copy(
                            ttsConfigured = ready,
                            ttsEngineLabel = engine.displayName,
                        )
                    }
                }
            }
            scope.launch {
                engine.availableVoices.collect { voices ->
                    _uiState.update {
                        it.copy(
                            availableTtsVoices = voices,
                            ttsEngineLabel = engine.displayName,
                        )
                    }
                }
            }
            if (engine is CartesiaTextToSpeechEngine) {
                scope.launch {
                    engine.liveAmplitude.collect { amp ->
                        if (pipelineState == VoicePipelineState.SPEAKING && amp > 0.01f) {
                            _uiState.update { current ->
                                current.copy(audioLevel = current.audioLevel * 0.35f + amp * 0.65f)
                            }
                        }
                    }
                }
                scope.launch {
                    engine.activeSourceLabel.collect { src ->
                        _uiState.update { it.copy(cartesiaActiveSource = src, ttsEngineLabel = engine.displayName) }
                    }
                }
            }
        }
        historyRepository?.let { repo ->
            scope.launch {
                repo.observeHistory().collect { items ->
                    _uiState.update { it.copy(history = items) }
                }
            }
        }
        customReminderEngine?.let { engine ->
            scope.launch {
                engine.alertsFlow.collect { list ->
                    _uiState.update {
                        it.copy(
                            alerts = list,
                            activeRemindersCount = engine.activeCount(),
                        )
                    }
                }
            }
        }
    }

    fun unlockDevPreview() {
        _uiState.update { it.copy(devPreviewUnlocked = true) }
    }

    fun updateVoiceBoost(boost: Float) {
        val clamped = boost.coerceIn(0f, 1f)
        (ttsEngine as? CartesiaTextToSpeechEngine)?.updateVoiceBoost(clamped)
        _uiState.update { it.copy(voiceBoost = clamped) }
    }

    fun addManualAlert(
        title: String,
        dueMillis: Long,
        snoozeMin: Int,
        tone: AlertTone,
        vibrate: Boolean,
    ) {
        customReminderEngine?.addManualAlert(title, dueMillis, snoozeMin, tone, vibrate)
    }

    fun updateAlert(
        id: String,
        title: String,
        dueMillis: Long,
        snoozeMin: Int,
        tone: AlertTone,
        vibrate: Boolean,
        enabled: Boolean,
    ) {
        customReminderEngine?.updateAlert(id, title, dueMillis, snoozeMin, tone, vibrate, enabled)
    }

    fun toggleAlert(id: String, enabled: Boolean) {
        customReminderEngine?.toggleAlertEnabled(id, enabled)
    }

    fun deleteAlert(id: String) {
        customReminderEngine?.deleteAlert(id)
    }

    fun saveAlertDefaults(tone: AlertTone, vibrate: Boolean) {
        customReminderEngine?.setDefaults(tone, vibrate)
        _uiState.update { it.copy(defaultAlertTone = tone, defaultAlertVibrate = vibrate) }
    }

    fun previewAlertTone(tone: AlertTone) {
        scope.launch {
            TaskReminderChimePlayer.play(urgent = true, tone = tone)
        }
    }

    fun clearHistory() {
        val repo = historyRepository
        if (repo != null) {
            scope.launch { repo.clearAll() }
        } else {
            _uiState.update { it.copy(history = emptyList()) }
        }
    }

    fun syncMicrophonePermission(granted: Boolean) {
        _uiState.update {
            it.copy(
                microphonePermissionGranted = granted,
                sttConfigured = sttEngine?.isAvailable == true,
                sttEngineLabel = sttEngine?.displayName ?: it.sttEngineLabel,
                wakeWordReady = wakeWordEngine?.isAvailable == true,
                wakeWordLabel = wakeWordEngine?.displayName ?: it.wakeWordLabel,
            )
        }
        if (!_uiState.value.isPreviewMode) {
            dispatch(VoiceEvent.PermissionChanged(granted))
        }
    }

    fun onAppForegrounded(hasPermission: Boolean) {
        syncMicrophonePermission(hasPermission)
        if (_uiState.value.isPreviewMode) return
        if (hasPermission && wakeModeDesired && pipelineState == VoicePipelineState.INACTIVE) {
            dispatch(VoiceEvent.EnableWakeWord)
        }
    }

    fun onAppBackgrounded() {
        // Stage 2: keep running when the microphone foreground service owns background listening.
        if (backgroundServiceActive || _uiState.value.isPreviewMode) return
        if (pipelineState == VoicePipelineState.IDLE_WAKE_LISTENING ||
            pipelineState == VoicePipelineState.WAKE_DETECTED ||
            pipelineState == VoicePipelineState.LISTENING ||
            pipelineState == VoicePipelineState.FOLLOW_UP_LISTENING
        ) {
            dispatch(VoiceEvent.PauseForBackground)
        }
    }

    fun setBackgroundServiceActive(active: Boolean, paused: Boolean) {
        backgroundServiceActive = active
        servicePaused = paused
        _uiState.update {
            it.copy(
                backgroundServiceRunning = active,
                backgroundServicePaused = paused,
                alwaysListeningEnabled = if (active) true else (wakeWordPrefs?.loadAlwaysListening() ?: false),
            )
        }
        if (active && !paused && _uiState.value.microphonePermissionGranted) {
            wakeModeDesired = true
            if (pipelineState == VoicePipelineState.INACTIVE) {
                dispatch(VoiceEvent.EnableWakeWord)
            }
        }
    }

    fun pauseFromService(reason: String?) {
        servicePaused = true
        _uiState.update {
            it.copy(
                backgroundServicePaused = true,
                statusMessage = reason ?: "Paused",
            )
        }
        dispatch(VoiceEvent.PauseForBackground)
    }

    fun resumeFromService() {
        servicePaused = false
        _uiState.update {
            it.copy(
                backgroundServicePaused = false,
                noticeBanner = null,
            )
        }
        if (_uiState.value.microphonePermissionGranted && wakeWordEngine?.isAvailable == true) {
            wakeModeDesired = true
            dispatch(VoiceEvent.EnableWakeWord)
        }
    }

    fun setAlwaysListeningPreference(enabled: Boolean) {
        wakeWordPrefs?.saveAlwaysListening(enabled)
        _uiState.update { it.copy(alwaysListeningEnabled = enabled) }
        if (enabled && _uiState.value.microphonePermissionGranted && !servicePaused) {
            // Skip unreliable wake word when user turns Always Listening ON — jump straight to continuous STT.
            logD("Continuous Active Listening enabled (bypassing KWS)")
            dispatch(VoiceEvent.ManualTapToSpeak)
        } else if (!enabled) {
            logD("Continuous Active Listening OFF — returning to Standby")
            dispatch(VoiceEvent.DisableWakeWord)
        }
    }

    fun setReadDetailsWhenLocked(allowed: Boolean) {
        wakeWordPrefs?.saveReadDetailsWhenLocked(allowed)
        _uiState.update { it.copy(readDetailsWhenLocked = allowed) }
    }

    fun handleCustomReminderFired(reminder: CustomReminder, attemptNumber: Int) {
        val spoken = if (attemptNumber <= 1) {
            "Reminder sir, please ${reminder.title}."
        } else {
            "Second reminder sir, please ${reminder.title}."
        }
        val cachedPcm = customReminderEngine?.audioCache?.getCachedPcm(reminder.id, attemptNumber)
        _uiState.update { it.copy(activeRemindersCount = customReminderEngine?.activeCount() ?: 0) }
        if (reminder.vibrate) {
            runCatching { onVibrateAlert?.invoke() }
        }
        scope.launch {
            TaskReminderChimePlayer.play(urgent = true, tone = reminder.tone)
            val chimeEndedMs = System.currentTimeMillis()
            speakReminderAlertInstant(
                message = spoken,
                cachedPcm = cachedPcm,
                chimeEndedMs = chimeEndedMs,
                openFollowUp = true,
            )
        }
    }

    private fun speakReminderAlertInstant(
        message: String,
        cachedPcm: ByteArray?,
        chimeEndedMs: Long,
        openFollowUp: Boolean,
    ) {
        stopAllSideEffects()
        transientWarningActive = true
        _uiState.update {
            it.copy(
                status = AssistantStatus.SPEAKING,
                lastResponse = message,
                lastResponseTitle = if (openFollowUp) "Task Check-in" else "Upcoming Reminder",
            )
        }

        val finishCallback = {
            stopSpeakingCadence()
            scope.launch {
                delay(postTtsGuardDelayMs)
                transientWarningActive = false
                if (openFollowUp && _uiState.value.microphonePermissionGranted) {
                    pipelineState = VoicePipelineState.SPEAKING
                    dispatch(VoiceEvent.TtsFinished)
                } else if (!servicePaused &&
                    _uiState.value.microphonePermissionGranted &&
                    wakeModeDesired
                ) {
                    pipelineState = VoicePipelineState.IDLE_WAKE_LISTENING
                    applyPipelineUiState(VoicePipelineState.IDLE_WAKE_LISTENING, VoiceEvent.Cancel)
                    startWakeWordInternal()
                }
            }
        }

        val cartesia = ttsEngine as? CartesiaTextToSpeechEngine
        if (cachedPcm != null && cartesia != null) {
            startSpeakingCadence()
            cartesia.playCachedPcm(
                pcmBytes = cachedPcm,
                useAlarmStream = false,
                onFirstAudioWritten = {
                    val gap = (System.currentTimeMillis() - chimeEndedMs).coerceAtLeast(0L)
                    logD("Instant alert chime->speech gap=${gap}ms (cached PCM, matched volume, 0 network)")
                    _uiState.update { it.copy(lastChimeToSpeechGapMs = gap) }
                },
                onDone = { finishCallback() },
            )
            return
        }

        // No cache available: use offline Android TTS immediately (ZERO network wait!).
        val immediateFallback = fallbackTtsEngine ?: ttsEngine
        if (immediateFallback != null && immediateFallback.isReady.value) {
            val gap = (System.currentTimeMillis() - chimeEndedMs).coerceAtLeast(0L)
            logD("Instant alert chime->speech gap=${gap}ms (Android TTS fallback)")
            _uiState.update { it.copy(lastChimeToSpeechGapMs = gap) }
            startSpeakingCadence()
            immediateFallback.speak(message) { finishCallback() }
        } else {
            transientWarningActive = false
        }
    }

    /**
     * Speaks a scheduled reminder aloud in Jarvis's voice without overlapping KWS/STT.
     * When [openFollowUp] is true (due-time check-in), opens the 12 s hands-free reply window.
     */
    fun speakReminderAlert(message: String, openFollowUp: Boolean) {
        scope.launch {
            val tts = ttsEngine
            stopAllSideEffects()
            transientWarningActive = true
            _uiState.update {
                it.copy(
                    status = AssistantStatus.SPEAKING,
                    lastResponse = message,
                    lastResponseTitle = if (openFollowUp) "Task Check-in" else "Upcoming Reminder",
                )
            }
            if (tts != null && tts.isReady.value) {
                startSpeakingCadence()
                tts.speak(message) {
                    stopSpeakingCadence()
                    scope.launch {
                        delay(postTtsGuardDelayMs)
                        transientWarningActive = false
                        if (openFollowUp && _uiState.value.microphonePermissionGranted) {
                            pipelineState = VoicePipelineState.SPEAKING
                            dispatch(VoiceEvent.TtsFinished)
                        } else if (!servicePaused &&
                            _uiState.value.microphonePermissionGranted &&
                            wakeModeDesired
                        ) {
                            pipelineState = VoicePipelineState.IDLE_WAKE_LISTENING
                            applyPipelineUiState(VoicePipelineState.IDLE_WAKE_LISTENING, VoiceEvent.Cancel)
                            startWakeWordInternal()
                        }
                    }
                }
            } else {
                transientWarningActive = false
            }
        }
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        wakeModeDesired = enabled
        if (enabled) {
            dispatch(VoiceEvent.EnableWakeWord)
        } else {
            dispatch(VoiceEvent.DisableWakeWord)
        }
    }

    fun updateWakeSensitivity(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        wakeWordPrefs?.saveSensitivity(clamped)
        _uiState.update { it.copy(wakeSensitivity = clamped) }
        logD("Sensitivity updated to %.2f".format(clamped))
        val shouldRestart = pipelineState == VoicePipelineState.IDLE_WAKE_LISTENING && !servicePaused
        if (shouldRestart) {
            wakeWordEngine?.stop()
        }
        wakeWordEngine?.updateSensitivity(clamped)
        if (shouldRestart) {
            startWakeWordInternal()
        }
    }

    fun validateWakePhrase(phrase: String): WakePhraseResult =
        wakeWordEngine?.validatePhrase(phrase)
            ?: WakePhraseResult(phrase, emptyList(), "Wake-word engine unavailable.")

    fun saveWakePhrase(rawPhrase: String): WakePhraseResult {
        val result = validateWakePhrase(rawPhrase)
        if (!result.isValid) return result
        activeWakePhraseSpec = result.sherpaStreamSpec
        wakeWordPrefs?.saveWakePhrase(result.displayPhrase, result.sherpaStreamSpec)
        _uiState.update {
            it.copy(
                wakePhrase = result.displayPhrase,
                wakePhraseTestStatus = null,
            )
        }
        logD("Wake phrase updated to '${result.displayPhrase}'")
        if (pipelineState == VoicePipelineState.IDLE_WAKE_LISTENING && !servicePaused) {
            wakeWordEngine?.stop()
            startWakeWordInternal()
        }
        return result
    }

    fun startPhraseTest(candidatePhrase: String? = null) {
        val engine = wakeWordEngine ?: return
        if (!engine.isAvailable || !_uiState.value.microphonePermissionGranted) {
            _uiState.update {
                it.copy(wakePhraseTestStatus = "Grant microphone permission first.")
            }
            return
        }
        val phraseToTest = candidatePhrase ?: _uiState.value.wakePhrase
        val encoded = engine.validatePhrase(phraseToTest)
        if (!encoded.isValid) {
            _uiState.update { it.copy(wakePhraseTestStatus = encoded.error) }
            return
        }

        phraseTestJob?.cancel()
        engine.stop()
        _uiState.update {
            it.copy(
                wakePhraseTesting = true,
                wakePhraseTestStatus = "Listening — say \"${encoded.displayPhrase}\"...",
            )
        }

        var matched = false
        engine.start(_uiState.value.wakeSensitivity, encoded.sherpaStreamSpec) { event ->
            scope.launch {
                when (event) {
                    is WakeWordEvent.Detected -> {
                        matched = true
                        phraseTestJob?.cancel()
                        _uiState.update {
                            it.copy(
                                wakePhraseTesting = false,
                                wakePhraseTestStatus = "Detected \"${encoded.displayPhrase}\"!",
                            )
                        }
                        if (pipelineState == VoicePipelineState.IDLE_WAKE_LISTENING && !servicePaused) {
                            startWakeWordInternal()
                        }
                    }
                    is WakeWordEvent.Error -> {
                        matched = true
                        phraseTestJob?.cancel()
                        _uiState.update {
                            it.copy(
                                wakePhraseTesting = false,
                                wakePhraseTestStatus = event.message,
                            )
                        }
                    }
                    is WakeWordEvent.AudioLevel -> Unit
                }
            }
        }

        phraseTestJob = scope.launch {
            delay(6_000L)
            if (!matched) {
                engine.stop()
                _uiState.update {
                    it.copy(
                        wakePhraseTesting = false,
                        wakePhraseTestStatus = "Not detected — speak closer or raise sensitivity.",
                    )
                }
                if (pipelineState == VoicePipelineState.IDLE_WAKE_LISTENING && !servicePaused) {
                    startWakeWordInternal()
                }
            }
        }
    }

    fun clearPhraseTestStatus() {
        phraseTestJob?.cancel()
        phraseTestJob = null
        val wasTesting = _uiState.value.wakePhraseTesting
        _uiState.update {
            it.copy(wakePhraseTesting = false, wakePhraseTestStatus = null)
        }
        if (wasTesting && pipelineState == VoicePipelineState.IDLE_WAKE_LISTENING && !servicePaused) {
            wakeWordEngine?.stop()
            startWakeWordInternal()
        }
    }

    fun selectTtsVoice(voiceId: String) {
        val engine = ttsEngine ?: return
        engine.selectVoice(voiceId)
        _uiState.update { it.copy(ttsEngineLabel = engine.displayName) }
    }

    fun previewTtsVoice(voiceId: String) {
        ttsEngine?.previewVoice(voiceId)
    }

    fun saveCartesiaConfig(
        primaryApiKey: String?,
        backupApiKey: String?,
        voiceId: String,
        modelId: String,
    ) {
        val store = cartesiaConfigStore ?: return
        val current = store.load()
        val updated = current.copy(
            primaryApiKey = if (primaryApiKey != null) primaryApiKey.trim() else current.primaryApiKey,
            backupApiKey = if (backupApiKey != null) backupApiKey.trim() else current.backupApiKey,
            voiceId = voiceId.trim().ifBlank { CartesiaConfig.DEFAULT_VOICE_ID },
            modelId = modelId.trim().ifBlank { CartesiaConfig.DEFAULT_MODEL_ID },
        )
        store.save(updated)
        (ttsEngine as? CartesiaTextToSpeechEngine)?.reloadConfig()
        _uiState.update {
            it.copy(
                cartesiaPrimaryKeySet = updated.hasPrimaryKey,
                cartesiaBackupKeySet = updated.hasBackupKey,
                cartesiaVoiceId = updated.voiceId,
                cartesiaModelId = updated.modelId,
                ttsEngineLabel = ttsEngine?.displayName ?: it.ttsEngineLabel,
                cartesiaPreviewStatus = null,
            )
        }
    }

    fun previewCartesiaVoice() {
        val cartesia = ttsEngine as? CartesiaTextToSpeechEngine
        if (cartesia == null) {
            _uiState.update { it.copy(cartesiaPreviewStatus = "Cartesia engine unavailable.") }
            return
        }
        cartesia.previewCartesia { status ->
            scope.launch {
                _uiState.update { it.copy(cartesiaPreviewStatus = status) }
            }
        }
    }

    fun onVoiceInputSettingsUnavailable() {
        _uiState.update {
            it.copy(noticeBanner = "Voice input settings are not available on this device.")
        }
    }

    fun navigateTo(route: JarvisRoute) {
        _uiState.update { it.copy(currentRoute = route) }
    }

    fun navigateBack(): Boolean {
        val current = _uiState.value
        return when {
            current.currentRoute != JarvisRoute.HOME -> {
                _uiState.update { it.copy(currentRoute = JarvisRoute.HOME) }
                true
            }
            pipelineState == VoicePipelineState.WAKE_DETECTED ||
                pipelineState == VoicePipelineState.LISTENING ||
                pipelineState == VoicePipelineState.FOLLOW_UP_LISTENING ||
                pipelineState == VoicePipelineState.PROCESSING ||
                pipelineState == VoicePipelineState.SPEAKING -> {
                onCancelActive()
                true
            }
            current.isPreviewMode -> {
                exitPreviewMode()
                true
            }
            else -> false
        }
    }

    fun onRequestListening(): Boolean {
        val current = _uiState.value
        if (!current.microphonePermissionGranted) {
            _uiState.update {
                it.copy(
                    currentRoute = JarvisRoute.HOME,
                    status = AssistantStatus.PERMISSION_REQUIRED,
                    isPreviewMode = false,
                    noticeBanner = null,
                    statusMessage = "Jarvis needs microphone access to listen for your voice.",
                )
            }
            pipelineState = VoicePipelineState.PERMISSION_REQUIRED
            return true
        }
        _uiState.update { it.copy(currentRoute = JarvisRoute.HOME, isPreviewMode = false) }
        dispatch(VoiceEvent.ManualTapToSpeak)
        return false
    }

    fun onPermissionResult(granted: Boolean) {
        syncMicrophonePermission(granted)
        if (granted) {
            if (wakeWordEngine?.isAvailable == true) {
                wakeModeDesired = true
                dispatch(VoiceEvent.EnableWakeWord)
            } else {
                dispatch(VoiceEvent.ManualTapToSpeak)
            }
        } else {
            _uiState.update {
                it.copy(
                    status = AssistantStatus.PERMISSION_REQUIRED,
                    noticeBanner = "Microphone permission was denied.",
                )
            }
        }
    }

    fun onContinueWithTextOnly() {
        wakeModeDesired = false
        _uiState.update {
            it.copy(
                isPreviewMode = false,
                alwaysListeningEnabled = false,
                wakeWordEnabled = false,
                statusMessage = "Microphone is closed. You can type commands anytime.",
            )
        }
        dispatch(VoiceEvent.DisableWakeWord)
    }

    fun onStopListening() {
        dispatch(VoiceEvent.StopListening)
    }

    fun onCancelActive() {
        _uiState.update { it.copy(isPreviewMode = false) }
        dispatch(VoiceEvent.Cancel)
    }

    fun onDismissNotice() {
        _uiState.update { it.copy(noticeBanner = null, backendOffline = false) }
    }

    fun onTextCommandSubmitted(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        _uiState.update { it.copy(currentRoute = JarvisRoute.HOME, isPreviewMode = false) }
        dispatch(VoiceEvent.TextCommandSubmitted(text))
    }

    fun saveBackendConfig(endpointUrl: String, headerName: String, authToken: String?) {
        val cleanedToken = if (authToken != null) authToken.trim() else currentConfig.authToken
        val updated = currentConfig.copy(
            endpointUrl = endpointUrl.trim().ifBlank { BackendConfig.DEFAULT_ENDPOINT_URL },
            headerName = headerName.trim().ifBlank { BackendConfig.DEFAULT_HEADER_NAME },
            authToken = cleanedToken,
        )
        currentConfig = updated
        backendConfigStore?.save(updated)
        _uiState.update {
            it.copy(
                backendEndpointUrl = updated.endpointUrl,
                backendHeaderName = updated.headerName,
                backendTokenSet = updated.authToken.isNotBlank(),
                backendConfigured = updated.isConfigured,
                backendOffline = false,
                backendStatusLabel = if (updated.isConfigured) "Saved" else "Token unset",
                noticeBanner = null,
            )
        }
    }

    fun onTestConnectionClick() {
        val client = backendClient ?: return
        if (!currentConfig.isConfigured) {
            _uiState.update {
                it.copy(
                    backendStatusLabel = "Token unset",
                    noticeBanner = "Set your HTTPS endpoint and Jarvis API key first.",
                )
            }
            return
        }

        _uiState.update { it.copy(backendTesting = true, backendStatusLabel = "Testing...") }
        scope.launch {
            val result = client.testConnection(currentConfig)
            _uiState.update {
                when (result) {
                    is BackendResult.ValidationError,
                    is BackendResult.Success,
                    -> it.copy(
                        backendTesting = false,
                        backendOffline = false,
                        backendStatusLabel = "Connected (Auth OK)",
                        noticeBanner = null,
                    )
                    BackendResult.Unauthorized -> it.copy(
                        backendTesting = false,
                        backendOffline = false,
                        backendStatusLabel = "Auth failed (401/403)",
                        noticeBanner = "Invalid Jarvis API key. Check Header Auth in Settings.",
                    )
                    is BackendResult.ServerError -> it.copy(
                        backendTesting = false,
                        backendOffline = false,
                        backendStatusLabel = "HTTP ${result.code}",
                        noticeBanner = result.message,
                    )
                    is BackendResult.NetworkError -> it.copy(
                        backendTesting = false,
                        backendOffline = true,
                        backendStatusLabel = "Offline",
                        noticeBanner = result.message,
                    )
                }
            }
        }
    }

    fun applyPreviewState(status: AssistantStatus) {
        stopAllSideEffects()
        _uiState.update {
            when (status) {
                AssistantStatus.INACTIVE -> it.copy(
                    status = AssistantStatus.INACTIVE,
                    alwaysListeningEnabled = false,
                    isPreviewMode = false,
                    audioLevel = 0f,
                    followUpActive = false,
                    statusMessage = "Microphone is closed. Tap below to turn on listening.",
                )
                AssistantStatus.IDLE -> it.copy(
                    status = AssistantStatus.IDLE,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = 0f,
                    followUpActive = false,
                    statusMessage = "Say \"Jarvis\" or tap to speak",
                )
                AssistantStatus.WAKE_DETECTED -> it.copy(
                    status = AssistantStatus.WAKE_DETECTED,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = 0.35f,
                    followUpActive = false,
                    statusMessage = VoiceEffect.DEFAULT_WAKE_ACK,
                )
                AssistantStatus.LISTENING -> it.copy(
                    status = AssistantStatus.LISTENING,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = it.audioLevel.takeIf { lvl -> lvl > 0.05f } ?: 0.58f,
                    followUpActive = false,
                    liveTranscript = "Remind me to pay the electricity bill tomorrow evening",
                )
                AssistantStatus.PROCESSING -> it.copy(
                    status = AssistantStatus.PROCESSING,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = 0f,
                    followUpActive = false,
                    lastCommandEcho = "Remind me to pay the electricity bill tomorrow evening.",
                    processingHint = "Routing to tasks workflow",
                )
                AssistantStatus.SPEAKING -> it.copy(
                    status = AssistantStatus.SPEAKING,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = it.audioLevel.takeIf { lvl -> lvl > 0.05f } ?: 0.65f,
                    followUpActive = false,
                    lastCommandEcho = "Remind me to pay the electricity bill tomorrow evening.",
                    lastResponse = "Got it. I added electricity bill payment to your tasks for tomorrow at 6:00 PM.",
                    lastResponseTitle = "Sample response",
                    lastResponseTag = "n8n · tasks",
                )
                AssistantStatus.PERMISSION_REQUIRED -> it.copy(
                    status = AssistantStatus.PERMISSION_REQUIRED,
                    alwaysListeningEnabled = false,
                    isPreviewMode = true,
                    audioLevel = 0f,
                    followUpActive = false,
                )
            }
        }
    }

    fun setPreviewAudioLevel(level: Float) {
        _uiState.update { it.copy(audioLevel = level.coerceIn(0f, 1f)) }
    }

    fun togglePreviewOfflineBanner() {
        _uiState.update { it.copy(backendOffline = !it.backendOffline) }
    }

    fun exitPreviewMode() {
        _uiState.update { it.copy(isPreviewMode = false) }
        dispatch(VoiceEvent.Cancel)
    }

    fun release() {
        customReminderEngine?.stop()
        stopAllSideEffects()
        scope.cancel()
    }

    private fun dispatch(event: VoiceEvent) {
        if (event is VoiceEvent.TextCommandSubmitted) {
            lastQuery = event.text.trim()
        } else if (event is VoiceEvent.SpeechFinal && event.text.isNotBlank()) {
            lastQuery = event.text.trim()
        }

        // Continuous Active Mode: never drop back into wake-word standby on follow-up timeout.
        if (event is VoiceEvent.FollowUpTimeout &&
            _uiState.value.alwaysListeningEnabled &&
            _uiState.value.microphonePermissionGranted &&
            !servicePaused
        ) {
            logD("Continuous mode: re-arming STT instead of FollowUpTimeout")
            dispatch(VoiceEvent.ManualTapToSpeak)
            return
        }

        val current = _uiState.value
        val transition = stateMachine.reduce(
            current = pipelineState,
            event = event,
            hasPermission = current.microphonePermissionGranted,
            wakeWordEnabled = wakeModeDesired && wakeWordEngine?.isAvailable == true,
            lastQuery = lastQuery,
        )
        pipelineState = transition.nextState
        logD("State -> ${transition.nextState} (event=${event::class.simpleName})")
        applyPipelineUiState(transition.nextState, event)
        transition.effects.forEach(::executeEffect)
    }

    private fun applyPipelineUiState(state: VoicePipelineState, event: VoiceEvent) {
        _uiState.update { current ->
            when (state) {
                VoicePipelineState.INACTIVE -> current.copy(
                    status = AssistantStatus.INACTIVE,
                    wakeWordEnabled = false,
                    followUpActive = false,
                    audioLevel = 0f,
                    liveTranscript = "",
                    statusMessage = if (servicePaused) {
                        current.statusMessage
                    } else {
                        "Standby · toggle Always listening ON to speak"
                    },
                )
                VoicePipelineState.PERMISSION_REQUIRED -> current.copy(
                    status = AssistantStatus.PERMISSION_REQUIRED,
                    wakeWordEnabled = false,
                    alwaysListeningEnabled = false,
                    followUpActive = false,
                    audioLevel = 0f,
                    statusMessage = "Jarvis needs microphone access to listen for your voice.",
                )
                VoicePipelineState.IDLE_WAKE_LISTENING -> current.copy(
                    status = AssistantStatus.IDLE,
                    wakeWordEnabled = true,
                    followUpActive = false,
                    audioLevel = 0f,
                    liveTranscript = "",
                    statusMessage = if (current.alwaysListeningEnabled) {
                        "Continuous listening ON · just speak"
                    } else {
                        "Standby · toggle Always listening ON or say \"${current.wakePhrase}\""
                    },
                )
                VoicePipelineState.WAKE_DETECTED -> current.copy(
                    status = AssistantStatus.WAKE_DETECTED,
                    wakeWordEnabled = true,
                    followUpActive = false,
                    audioLevel = 0.28f,
                    liveTranscript = "",
                    noticeBanner = null,
                    statusMessage = current.wakeGreeting,
                )
                VoicePipelineState.LISTENING -> current.copy(
                    status = AssistantStatus.LISTENING,
                    followUpActive = false,
                    liveTranscript = if (event is VoiceEvent.StopListening) current.liveTranscript else "",
                    audioLevel = if (event is VoiceEvent.StopListening) current.audioLevel else 0.08f,
                    noticeBanner = null,
                    statusMessage = if (current.alwaysListeningEnabled) {
                        "Continuous listening ON · just speak"
                    } else {
                        current.statusMessage
                    },
                )
                VoicePipelineState.FOLLOW_UP_LISTENING -> current.copy(
                    status = AssistantStatus.LISTENING,
                    followUpActive = true,
                    liveTranscript = "",
                    audioLevel = 0.08f,
                    noticeBanner = null,
                    statusMessage = "Listening · just keep talking",
                )
                VoicePipelineState.PROCESSING -> current.copy(
                    status = AssistantStatus.PROCESSING,
                    followUpActive = false,
                    audioLevel = 0f,
                    liveTranscript = "",
                    lastCommandEcho = lastQuery,
                    processingHint = if (localLlmEngine?.isModelPresent == true) {
                        "Gemma 4 thinking..."
                    } else {
                        "Processing..."
                    },
                    noticeBanner = null,
                )
                VoicePipelineState.SPEAKING -> current.copy(
                    status = AssistantStatus.SPEAKING,
                    followUpActive = false,
                    backendOffline = if (event is VoiceEvent.BackendReply && event.tag.startsWith("n8n")) false else current.backendOffline,
                    backendStatusLabel = when {
                        event is VoiceEvent.BackendReply && event.tag == "setup needed" -> "Token unset"
                        event is VoiceEvent.BackendReply && event.tag.startsWith("n8n") -> "Connected"
                        else -> current.backendStatusLabel
                    },
                )
            }
        }
    }

    private fun executeEffect(effect: VoiceEffect) {
        when (effect) {
            VoiceEffect.StartWakeWord -> startWakeWordInternal()
            VoiceEffect.StopWakeWord -> wakeWordEngine?.stop()
            is VoiceEffect.PlayChime -> {
                activeFlowJob?.cancel()
                activeFlowJob = scope.launch {
                    chimePlayer?.playWakeChime(shortMode = effect.shortMode)
                }
            }
            is VoiceEffect.SpeakWakeAck -> {
                _uiState.update { it.copy(wakeGreeting = effect.text, statusMessage = effect.text) }
                val previousChime = activeFlowJob
                activeFlowJob = scope.launch {
                    previousChime?.join()
                    val tts = ttsEngine
                    if (tts != null && tts.isReady.value) {
                        var completed = false
                        logD("Speaking wake greeting: '${effect.text}'")
                        tts.speak(effect.text) {
                            if (!completed) {
                                completed = true
                                scope.launch {
                                    delay(postWakeAckDelayMs)
                                    dispatch(VoiceEvent.WakeAckFinished)
                                }
                            }
                        }
                        // Safety fallback in case OEM TTS drops its completion callback.
                        delay(2_600L)
                        if (!completed) {
                            completed = true
                            logW("Wake ack TTS timed out; advancing to STT")
                            tts.stop()
                            dispatch(VoiceEvent.WakeAckFinished)
                        }
                    } else {
                        delay(postWakeAckDelayMs)
                        dispatch(VoiceEvent.WakeAckFinished)
                    }
                }
            }
            is VoiceEffect.StartStt -> {
                val pendingChime = activeFlowJob
                activeFlowJob = scope.launch {
                    if (!effect.isFollowUp) {
                        pendingChime?.join()
                        // Brief settle delay after AudioRecord release prevents Android AudioPolicy silenced overlap.
                        delay(POST_MIC_RELEASE_SETTLE_MS)
                    }
                    startSttInternal(effect.isFollowUp)
                }
            }
            VoiceEffect.StopStt -> sttEngine?.stopListening()
            VoiceEffect.CancelStt -> {
                activeFlowJob?.cancel()
                activeFlowJob = null
                sttEngine?.cancel()
            }
            is VoiceEffect.SendToBackend -> sendToBackendInternal(effect.text)
            is VoiceEffect.SpeakReply -> speakReplyInternal(effect.text)
            VoiceEffect.StopTts -> {
                stopSpeakingCadence()
                activeFlowJob?.cancel()
                activeFlowJob = null
                ttsEngine?.stop()
            }
            is VoiceEffect.StartFollowUpTimer -> {
                followUpTimerJob?.cancel()
                followUpDeadlineMs = System.currentTimeMillis() + effect.durationMs
                followUpTimerJob = scope.launch {
                    delay(effect.durationMs)
                    if (pipelineState == VoicePipelineState.FOLLOW_UP_LISTENING &&
                        _uiState.value.liveTranscript.isBlank()
                    ) {
                        followUpDeadlineMs = 0L
                        dispatch(VoiceEvent.FollowUpTimeout)
                    }
                }
            }
            VoiceEffect.CancelFollowUpTimer -> {
                followUpTimerJob?.cancel()
                followUpTimerJob = null
                followUpDeadlineMs = 0L
            }
            is VoiceEffect.EmitNotice -> {
                _uiState.update { it.copy(noticeBanner = effect.message) }
            }
            is VoiceEffect.RecordReply -> {
                val ts = LocalTime.now().format(timeFormatter)
                // Never persist spoken unlock passphrases in plaintext Room history.
                val safeQuery = if (effect.tag == "local · security" || effect.tag == "local · unlock") "Unlock request" else effect.query
                val repo = historyRepository
                if (repo != null) {
                    scope.launch {
                        repo.addEntry(
                            timestamp = ts,
                            userQuery = safeQuery,
                            assistantReply = effect.reply,
                            sourceTag = effect.tag,
                        )
                    }
                    _uiState.update {
                        it.copy(
                            lastCommandEcho = safeQuery,
                            lastResponse = effect.reply,
                            lastResponseTitle = effect.title,
                            lastResponseTag = effect.tag,
                        )
                    }
                } else {
                    val entry = HistoryItem(
                        id = "entry-${nextEntryNumber++}",
                        dayGroup = "TODAY",
                        timestamp = ts,
                        userQuery = safeQuery,
                        assistantReply = effect.reply,
                        sourceTag = effect.tag,
                    )
                    _uiState.update {
                        it.copy(
                            lastCommandEcho = safeQuery,
                            lastResponse = effect.reply,
                            lastResponseTitle = effect.title,
                            lastResponseTag = effect.tag,
                            history = listOf(entry) + it.history,
                        )
                    }
                }
            }
        }
    }

    private fun startWakeWordInternal() {
        if (transientWarningActive || servicePaused || _uiState.value.wakePhraseTesting) return
        val engine = wakeWordEngine ?: return
        if (!engine.isAvailable || !_uiState.value.microphonePermissionGranted) return

        val sensitivity = _uiState.value.wakeSensitivity
        engine.start(sensitivity, activeWakePhraseSpec) { event ->
            scope.launch {
                when (event) {
                    is WakeWordEvent.Detected -> {
                        wakeRetryCount = 0
                        dispatch(
                            VoiceEvent.WakeDetected(
                                keyword = event.keyword,
                                continuedSpeech = event.continuedSpeech,
                            ),
                        )
                    }
                    is WakeWordEvent.AudioLevel -> {
                        if (pipelineState == VoicePipelineState.IDLE_WAKE_LISTENING) {
                            _uiState.update {
                                it.copy(audioLevel = it.audioLevel * 0.65f + event.normalizedLevel * 0.35f)
                            }
                        }
                    }
                    is WakeWordEvent.Error -> {
                        logW("Wake error: ${event.message} (retry=$wakeRetryCount)")
                        if (wakeRetryCount < 1 &&
                            pipelineState == VoicePipelineState.IDLE_WAKE_LISTENING &&
                            !servicePaused
                        ) {
                            wakeRetryCount++
                            delay(400L)
                            startWakeWordInternal()
                            return@launch
                        }
                        wakeRetryCount = 0
                        _uiState.update {
                            it.copy(
                                wakeWordEnabled = false,
                                noticeBanner = event.message,
                            )
                        }
                        if (pipelineState == VoicePipelineState.IDLE_WAKE_LISTENING) {
                            pipelineState = VoicePipelineState.INACTIVE
                            _uiState.update { it.copy(status = AssistantStatus.INACTIVE) }
                        }
                    }
                }
            }
        }
    }

    private fun startSttInternal(isFollowUp: Boolean) {
        val engine = sttEngine
        if (engine == null || !engine.isAvailable) {
            dispatch(
                VoiceEvent.SpeechError(
                    message = "No speech recognition service available on this device.",
                    isTimeoutOrNoMatch = false,
                ),
            )
            return
        }

        engine.startListening { event ->
            scope.launch {
                when (event) {
                    is SpeechToTextEvent.Ready -> Unit
                    is SpeechToTextEvent.RmsChanged -> {
                        if (pipelineState == VoicePipelineState.LISTENING ||
                            pipelineState == VoicePipelineState.FOLLOW_UP_LISTENING
                        ) {
                            _uiState.update { current ->
                                val smoothed = current.audioLevel * 0.45f + event.normalizedLevel * 0.55f
                                current.copy(audioLevel = smoothed)
                            }
                        }
                    }
                    is SpeechToTextEvent.PartialResult -> {
                        if (pipelineState == VoicePipelineState.LISTENING ||
                            pipelineState == VoicePipelineState.FOLLOW_UP_LISTENING
                        ) {
                            _uiState.update { it.copy(liveTranscript = event.text) }
                            // User is actively speaking during follow-up — cancel the idle timeout.
                            if (isFollowUp) {
                                followUpTimerJob?.cancel()
                                followUpTimerJob = null
                            }
                        }
                    }
                    is SpeechToTextEvent.FinalResult -> {
                        val activeReminder = customReminderEngine?.activePromptReminder
                        if (activeReminder != null) {
                            when (val action = ReminderVoiceCommandParser.parse(event.text, activeReminder.title)) {
                                is ReminderVoiceAction.MarkDone -> {
                                    customReminderEngine.markActiveDone()
                                    _uiState.update {
                                        it.copy(activeRemindersCount = customReminderEngine.activeCount())
                                    }
                                    dispatch(VoiceEvent.SpeechFinal("Mark \"${action.title}\" as done"))
                                    return@launch
                                }
                                is ReminderVoiceAction.Reschedule -> {
                                    customReminderEngine.rescheduleActive(action.minutesFromNow)
                                    _uiState.update {
                                        it.copy(activeRemindersCount = customReminderEngine.activeCount())
                                    }
                                    speakReminderAlert(
                                        "Rescheduled ${action.title} for ${action.minutesFromNow} minutes from now, sir.",
                                        openFollowUp = false,
                                    )
                                    return@launch
                                }
                                is ReminderVoiceAction.Cancel -> {
                                    customReminderEngine.cancelActive()
                                    _uiState.update {
                                        it.copy(activeRemindersCount = customReminderEngine.activeCount())
                                    }
                                    speakReminderAlert(
                                        "Reminder cancelled, sir.",
                                        openFollowUp = false,
                                    )
                                    return@launch
                                }
                                null -> {
                                    customReminderEngine.clearActivePrompt()
                                }
                            }
                        }
                        dispatch(VoiceEvent.SpeechFinal(event.text))
                    }
                    is SpeechToTextEvent.Error -> {
                        val isTimeout = event.message.contains("No speech", ignoreCase = true) ||
                            event.message.contains("Didn't catch", ignoreCase = true)
                        // Continuous Active Mode: keep listening seamlessly when Always Listening is ON
                        // across ANY transient STT error (timeout, busy, audio hiccup, client interrupt).
                        val continuousOn = _uiState.value.alwaysListeningEnabled &&
                            _uiState.value.microphonePermissionGranted &&
                            !servicePaused
                        if (continuousOn &&
                            (pipelineState == VoicePipelineState.LISTENING ||
                                pipelineState == VoicePipelineState.FOLLOW_UP_LISTENING)
                        ) {
                            val retryDelayMs = if (isTimeout) FOLLOW_UP_REARM_DELAY_MS else 1_000L
                            debugLogger?.logTurn(
                                event = "stt_retry",
                                route = "STT",
                                reply = event.message,
                                ok = false,
                                note = "rearm_ms=$retryDelayMs",
                            )
                            activeFlowJob?.cancel()
                            activeFlowJob = scope.launch {
                                delay(retryDelayMs)
                                if (_uiState.value.alwaysListeningEnabled && !servicePaused &&
                                    (pipelineState == VoicePipelineState.LISTENING ||
                                        pipelineState == VoicePipelineState.FOLLOW_UP_LISTENING)
                                ) {
                                    startSttInternal(isFollowUp = isFollowUp)
                                }
                            }
                            return@launch
                        }
                        // Android's SpeechRecognizer often times out after ~2-3s of silence.
                        // Keep the real 12s conversation window alive by re-arming seamlessly.
                        val remainingMs = followUpDeadlineMs - System.currentTimeMillis()
                        if (isFollowUp && isTimeout &&
                            pipelineState == VoicePipelineState.FOLLOW_UP_LISTENING &&
                            remainingMs > 1_200L
                        ) {
                            activeFlowJob?.cancel()
                            activeFlowJob = scope.launch {
                                delay(FOLLOW_UP_REARM_DELAY_MS)
                                if (pipelineState == VoicePipelineState.FOLLOW_UP_LISTENING) {
                                    startSttInternal(isFollowUp = true)
                                }
                            }
                            return@launch
                        }
                        dispatch(VoiceEvent.SpeechError(event.message, isTimeoutOrNoMatch = isTimeout))
                    }
                }
            }
        }
    }

    private fun sendToBackendInternal(text: String) {
        val lower = text.trim().lowercase()

        // 0a. Handle pending unlock passphrase verification (never persisted to history/logs).
        if (pendingUnlockPassphrase) {
            pendingUnlockPassphrase = false
            lastQuery = ""
            val store = unlockSecretStore
            if (lower in setOf("cancel", "stop", "never mind")) {
                dispatch(VoiceEvent.BackendReply("Unlock cancelled, sir.", "Unlock", "local · cancelled"))
                return
            }
            if (store != null && store.verifyPassphrase(text)) {
                startRealVoiceUnlock(store.readPin())
            } else {
                unlockFailedAttempts++
                dispatch(
                    VoiceEvent.BackendReply(
                        reply = if (unlockFailedAttempts >= 2) {
                            "Wrong passphrase twice. Voice unlock is paused until you unlock manually, sir."
                        } else {
                            "That passphrase didn't match, sir."
                        },
                        title = "Unlock Failed",
                        tag = "local · security",
                    ),
                )
            }
            return
        }

        // 0. Handle voice confirmation for a pending local contact call (expires after 20 s).
        if (pendingCallContact != null && System.currentTimeMillis() > pendingCallExpiresAtMs) {
            pendingCallContact = null
            pendingCallExpiresAtMs = 0L
        }
        pendingCallContact?.let { contact ->
            when {
                lower in setOf("yes", "yes please", "yeah", "call", "go ahead", "confirm", "sure", "yep") -> {
                    pendingCallContact = null
                    pendingCallExpiresAtMs = 0L
                    val util = utilityActionExecutor
                    val res = util?.placeConfirmedCall(contact.phoneNumber)
                    val ok = res?.succeeded == true
                    DiagnosticsLog.record("CALL_CONFIRM_YES", 1.0f, "LOCAL_CALL", 0L)
                    if (ok) offlineEngine.recordContactCall(contact.displayName)
                    dispatch(
                        VoiceEvent.BackendReply(
                            reply = res?.spokenReply ?: "Calling unavailable, sir.",
                            title = "Phone Call",
                            tag = if (ok) "local · calling" else "local · blocked",
                        ),
                    )
                    return
                }
                lower in setOf("no", "no thanks", "cancel", "stop", "don't", "nope") -> {
                    pendingCallContact = null
                    DiagnosticsLog.record("CALL_CONFIRM_NO", 1.0f, "LOCAL_CALL", 0L)
                    dispatch(
                        VoiceEvent.BackendReply(
                            reply = "Call cancelled, sir.",
                            title = "Phone Call",
                            tag = "local · cancelled",
                        ),
                    )
                    return
                }
                else -> {
                    pendingCallContact = null
                }
            }
        }

        // 0b. Instant zero-LLM time/date answers (< 1 ms, never prints literal {time}/{date}).
        if (lower in setOf(
                "time", "what time", "what time is it", "whats the time", "what's the time",
                "what time it is", "tell me the time", "current time",
            )
        ) {
            val nowTime = LocalTime.now().format(DateTimeFormatter.ofPattern("h:mm a", java.util.Locale.ENGLISH))
            val reply = "It's $nowTime, sir."
            debugLogger?.logTurn(event = "turn", heard = text, route = "RULES", tool = "time", reply = reply, ok = true)
            dispatch(VoiceEvent.BackendReply(reply, "Time", "local · instant"))
            return
        }
        if (lower in setOf(
                "date", "what date", "what date is it", "what is the date", "what's the date",
                "todays date", "today's date", "what day is it", "what day is today",
            )
        ) {
            val nowDate = java.time.LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", java.util.Locale.ENGLISH))
            val reply = "Today is $nowDate, sir."
            debugLogger?.logTurn(event = "turn", heard = text, route = "RULES", tool = "date", reply = reply, ok = true)
            dispatch(VoiceEvent.BackendReply(reply, "Date", "local · instant"))
            return
        }

        // 1. Run J.A.R.V.I.S v4 OfflineCommandEngine BEFORE calling n8n.
        val decision = offlineEngine.process(text)
        DiagnosticsLog.record(
            intent = decision.intent.name,
            confidence = decision.confidence,
            route = decision.route.name,
            latencyMs = decision.latencyMs,
        )

        if (decision.route == RouteTarget.ASK_CLARIFICATION && decision.clarifyQuestion != null) {
            dispatch(
                VoiceEvent.BackendReply(
                    reply = decision.clarifyQuestion,
                    title = "Clarification",
                    tag = "local · ask",
                ),
            )
            return
        }

        if (decision.route == RouteTarget.LOCAL_ACTION) {
            // 1a. Local device command(s) including chains ("torch on and volume 40") & undo.
            if (decision.commands.isNotEmpty() && phoneToolExecutor != null) {
                val replies = mutableListOf<String>()
                var anyBlocked = false
                var needsOverlay = false
                for (cmd in decision.commands) {
                    if (cmd is com.jarvis.assistant.tools.PhoneToolCommand.OpenApp) {
                        val gateRes = policyGate.evaluate(
                            call = com.jarvis.assistant.brain.ToolCall("open_app", mapOf("name" to cmd.appName)),
                            isDeviceLocked = isDeviceLockedProvider(),
                        )
                        if (gateRes is com.jarvis.assistant.brain.PolicyDecision.Deny) {
                            anyBlocked = true
                            replies.add(gateRes.spoken)
                            continue
                        }
                    }
                    val result = phoneToolExecutor.execute(cmd)
                    if (result.succeeded) {
                        offlineEngine.recordExecuted(cmd)
                    } else {
                        anyBlocked = true
                    }
                    if (result.needsOverlayPermission) needsOverlay = true
                    replies.add(result.spokenReply)
                }
                runCatching { onHapticPulse?.invoke() }
                if (needsOverlay) {
                    runCatching { onRequestOverlayPermission?.invoke() }
                }
                dispatch(
                    VoiceEvent.BackendReply(
                        reply = replies.joinToString(" "),
                        title = "Device action",
                        tag = if (!anyBlocked) "local · instant" else "local · blocked",
                    ),
                )
                return
            }

            // 1b. Local voice-confirmed contact call (100% on-device, zero network!).
            if (decision.intent == OfflineIntent.CALL_CONTACT) {
                val loader = contactsLoader
                val savedAliases = favoritesStore?.loadAll().orEmpty()
                val deviceContacts = if (loader != null && loader.hasPermission()) loader.loadAll() else emptyList()
                val ranked = FavoritesMatcher.rankMatches(decision.targetText, deviceContacts, savedAliases)
                val match = when {
                    ranked.size == 1 -> ContactMatchResult.Single(ranked.first())
                    ranked.size > 1 -> ContactMatchResult.Ambiguous(ranked.take(5))
                    loader == null || !loader.hasPermission() -> {
                        dispatch(
                            VoiceEvent.BackendReply(
                                reply = "Please add a Favourite Contact in Settings or allow Contacts permission, sir.",
                                title = "Contacts needed",
                                tag = "local · blocked",
                            ),
                        )
                        return
                    }
                    else -> ContactMatchResult.NotFound
                }
                when (match) {
                    is ContactMatchResult.Single -> {
                        val policy = headsetAndRideManager?.lockScreenCallPolicy
                            ?: com.jarvis.assistant.calls.LockScreenCallPolicy.ALL_CONTACTS
                        val allowed = CallLockPolicyGate.isAllowed(
                            policy = policy,
                            isDeviceLocked = isDeviceLockedProvider(),
                            isFavorite = match.contact.isFavorite,
                        )
                        if (!allowed) {
                            dispatch(
                                VoiceEvent.BackendReply(
                                    reply = "Please unlock your phone to place that call, sir.",
                                    title = "Locked",
                                    tag = "local · privacy",
                                ),
                            )
                            return
                        }
                        pendingCallContact = match.contact
                        pendingCallExpiresAtMs = System.currentTimeMillis() + 20_000L
                        dispatch(
                            VoiceEvent.BackendReply(
                                reply = "Shall I call ${match.contact.displayName}?",
                                title = "Confirm Call",
                                tag = "local · private",
                            ),
                        )
                        return
                    }
                    is ContactMatchResult.Ambiguous -> {
                        val names = match.candidates.take(3).joinToString(", ") { it.displayName }
                        dispatch(
                            VoiceEvent.BackendReply(
                                reply = "I found several matches: $names. Which one should I call, sir?",
                                title = "Choose Contact",
                                tag = "local · private",
                            ),
                        )
                        return
                    }
                    ContactMatchResult.NotFound -> {
                        dispatch(
                            VoiceEvent.BackendReply(
                                reply = "I couldn't find that contact on your phone, sir.",
                                title = "Not Found",
                                tag = "local · private",
                            ),
                        )
                        return
                    }
                }
            }

            // 1c. Native utility actions (alarm, timer, maps navigation, find my phone).
            val util = utilityActionExecutor
            if (util != null) {
                val res = when (decision.intent) {
                    OfflineIntent.FIND_PHONE -> util.findMyPhone()
                    OfflineIntent.NAVIGATE -> util.navigateTo(decision.targetText)
                    OfflineIntent.SET_ALARM -> {
                        val timeMatch = Regex("""(\d{1,2})(?::|\s+)?(\d{2})?\s*(am|pm)?""").find(decision.targetText)
                        var h = timeMatch?.groupValues?.get(1)?.toIntOrNull() ?: 7
                        val m = timeMatch?.groupValues?.get(2)?.toIntOrNull() ?: 0
                        val ampm = timeMatch?.groupValues?.get(3).orEmpty()
                        if (ampm == "pm" && h < 12) h += 12
                        if (ampm == "am" && h == 12) h = 0
                        util.setSystemAlarm(h, m)
                    }
                    OfflineIntent.SET_TIMER -> {
                        val num = Regex("""(\d+)""").find(decision.targetText)?.groupValues?.get(1)?.toIntOrNull() ?: 5
                        val secs = if (decision.targetText.contains("sec")) num else if (decision.targetText.contains("hour")) num * 3600 else num * 60
                        util.setSystemTimer(secs)
                    }
                    else -> null
                }
                if (res != null) {
                    dispatch(
                        VoiceEvent.BackendReply(
                            reply = res.spokenReply,
                            title = "Utility",
                            tag = if (res.succeeded) "local · instant" else "local · blocked",
                        ),
                    )
                    return
                }
            }
        }

        // 2. Lock / Unlock phone via AccessibilityService.
        if (lower in setOf("lock my phone", "lock screen", "lock phone")) {
            val a11y = com.jarvis.assistant.control.JarvisAccessibilityService.instance
            val ok = a11y?.performLockScreen() == true
            dispatch(
                VoiceEvent.BackendReply(
                    reply = if (ok) "Locked, sir." else "Enable J.A.R.V.I.S Accessibility Service in Settings → Unlock & Security PIN first, sir.",
                    title = "Lock Screen",
                    tag = if (ok) "local · instant" else "local · setup",
                ),
            )
            return
        }
        if (lower in setOf("unlock my phone", "unlock phone", "unlock screen", "unlock device")) {
            val a11y = com.jarvis.assistant.control.JarvisAccessibilityService.instance
            if (a11y == null) {
                dispatch(
                    VoiceEvent.BackendReply(
                        reply = "Please turn on Jarvis Accessibility Service in Settings first, sir.",
                        title = "Unlock Setup",
                        tag = "local · setup",
                    ),
                )
                return
            }
            val store = unlockSecretStore
            if (store == null || !store.enabled) {
                dispatch(
                    VoiceEvent.BackendReply(
                        reply = "Please enable Voice Unlock in Settings first, sir.",
                        title = "Unlock Setup",
                        tag = "local · setup",
                    ),
                )
                return
            }
            if (!isDeviceLockedProvider()) {
                unlockFailedAttempts = 0
                dispatch(VoiceEvent.BackendReply("Your phone is already unlocked, sir.", "Unlock", "local · instant"))
                return
            }
            if (unlockFailedAttempts >= 2) {
                dispatch(
                    VoiceEvent.BackendReply(
                        reply = "Voice unlock is paused after two failed tries. Please unlock once manually, sir.",
                        title = "Unlock Paused",
                        tag = "local · security",
                    ),
                )
                return
            }
            val savedPin = store.readPin()
            if (savedPin.isNullOrBlank()) {
                dispatch(
                    VoiceEvent.BackendReply(
                        reply = "Save your Screen Lock PIN in Settings first, sir.",
                        title = "Unlock Setup",
                        tag = "local · setup",
                    ),
                )
                return
            }
            if (store.hasPassphrase) {
                pendingUnlockPassphrase = true
                dispatch(
                    VoiceEvent.BackendReply(
                        reply = "Please say your unlock passphrase, sir.",
                        title = "Voice Passphrase",
                        tag = "local · security",
                    ),
                )
                return
            }
            startRealVoiceUnlock(savedPin)
            return
        }

        // 2b. On-device Gemma 4 Ep3 Surgical (via LiteRT-LM directly from app storage — zero Gallery needed!).
        val llm = localLlmEngine
        if (llm != null && llm.isModelPresent) {
            processingJob?.cancel()
            processingJob = scope.launch {
                val t0 = System.currentTimeMillis()
                val parsed = llm.infer(text)
                val llmMs = System.currentTimeMillis() - t0
                if (parsed != null && parsed.actions.isNotEmpty()) {
                    val primary = parsed.actions.first()
                    DiagnosticsLog.record(
                        intent = primary.tool,
                        confidence = 0.90f,
                        route = "LOCAL_GEMMA4",
                        latencyMs = llmMs,
                    )
                    // Silent ignore for non-commands, 3rd-party talk, or non-English speech!
                    if (parsed.isIgnore) {
                        logD("Gemma4 ignored non-command: '$text' (${llmMs}ms)")
                        debugLogger?.logTurn(
                            event = "ignore",
                            heard = text,
                            route = "GEMMA4",
                            tool = "ignore",
                            rawModel = parsed.rawLine,
                            llmMs = llmMs,
                            totalMs = llmMs,
                            ok = true,
                        )
                        if (_uiState.value.alwaysListeningEnabled && _uiState.value.microphonePermissionGranted && !servicePaused) {
                            dispatch(VoiceEvent.ManualTapToSpeak)
                        } else {
                            dispatch(VoiceEvent.Cancel)
                        }
                        return@launch
                    }
                    // Safety lock always runs BEFORE any model-requested device action.
                    val gate = policyGate.evaluate(primary, isDeviceLocked = isDeviceLockedProvider())
                    if (gate is com.jarvis.assistant.brain.PolicyDecision.Deny) {
                        debugLogger?.logTurn(
                            event = "blocked",
                            heard = text,
                            route = "POLICY",
                            tool = primary.tool,
                            rawModel = parsed.rawLine,
                            reply = gate.spoken,
                            llmMs = llmMs,
                            totalMs = llmMs,
                            ok = false,
                        )
                        dispatch(VoiceEvent.BackendReply(gate.spoken, "Blocked", "local · policy"))
                        return@launch
                    }
                    val filledReply = if (appContext != null) {
                        com.jarvis.assistant.brain.TemplatePlaceholderFiller.fillFromAndroid(appContext, parsed.reply)
                    } else {
                        parsed.reply
                    }
                    // Execute supported real device tools returned by Gemma 4.
                    val toolReply = executeParsedModelTool(primary, filledReply)
                    if (toolReply != null) {
                        debugLogger?.logTurn(
                            event = "turn",
                            heard = text,
                            route = "GEMMA4",
                            tool = primary.tool,
                            rawModel = parsed.rawLine,
                            reply = toolReply.first,
                            llmMs = llmMs,
                            totalMs = llmMs,
                            ok = true,
                        )
                        dispatch(VoiceEvent.BackendReply(toolReply.first, toolReply.second, "gemma4 · local"))
                        return@launch
                    }
                    if (filledReply.isNotBlank()) {
                        debugLogger?.logTurn(
                            event = "turn",
                            heard = text,
                            route = "GEMMA4",
                            tool = primary.tool,
                            rawModel = parsed.rawLine,
                            reply = filledReply,
                            llmMs = llmMs,
                            totalMs = llmMs,
                            ok = true,
                        )
                        dispatch(
                            VoiceEvent.BackendReply(
                                reply = filledReply,
                                title = if (parsed.isChat) "Jarvis" else if (parsed.isAsk) "Clarification" else "Gemma 4",
                                tag = "gemma4 · ${llmMs}ms",
                            ),
                        )
                        return@launch
                    }
                }
                // Fall through to n8n only if Gemma returned nothing / unavailable.
                callN8nBackend(text, decision.intent, decision.targetText)
            }
            return
        }

        callN8nBackend(text, decision.intent, decision.targetText)
    }

    private fun executeParsedModelTool(
        call: com.jarvis.assistant.brain.ToolCall,
        fallbackReply: String,
    ): Pair<String, String>? {
        val executor = phoneToolExecutor
        val util = utilityActionExecutor
        return when (call.tool) {
            "torch" -> {
                val on = call.args["state"]?.toString()?.equals("on", true) == true
                val res = executor?.execute(com.jarvis.assistant.tools.PhoneToolCommand.Torch(on)) ?: return null
                (fallbackReply.ifBlank { res.spokenReply }) to "Torch"
            }
            "set_volume" -> {
                val pct = call.args["arg0"]?.toString()?.toIntOrNull()?.coerceIn(0, 100) ?: return null
                val res = executor?.execute(com.jarvis.assistant.tools.PhoneToolCommand.VolumeSetPercent(pct)) ?: return null
                (fallbackReply.ifBlank { res.spokenReply }) to "Volume"
            }
            "adjust_volume" -> {
                val raw = call.args["arg0"]?.toString()?.trim().orEmpty()
                val delta = raw.toIntOrNull() ?: return null
                val res = executor?.execute(com.jarvis.assistant.tools.PhoneToolCommand.VolumeAdjustBy(delta)) ?: return null
                (fallbackReply.ifBlank { res.spokenReply }) to "Volume"
            }
            "set_mute" -> {
                val res = executor?.execute(com.jarvis.assistant.tools.PhoneToolCommand.VolumeMute) ?: return null
                (fallbackReply.ifBlank { res.spokenReply }) to "Volume"
            }
            "open_app" -> {
                val name = call.args["name"]?.toString()?.trim().orEmpty()
                if (name.isEmpty()) return null
                val res = executor?.execute(com.jarvis.assistant.tools.PhoneToolCommand.OpenApp(name)) ?: return null
                res.spokenReply to "App Launch"
            }
            "system_status" -> {
                if (call.args["arg0"]?.toString()?.equals("battery", true) == true) {
                    val res = executor?.execute(com.jarvis.assistant.tools.PhoneToolCommand.BatteryLevel) ?: return null
                    res.spokenReply to "Battery"
                } else null
            }
            "media_control" -> {
                val cmd = when (call.args["arg0"]?.toString()?.lowercase()) {
                    "next" -> com.jarvis.assistant.tools.PhoneToolCommand.MediaNext
                    "prev", "previous" -> com.jarvis.assistant.tools.PhoneToolCommand.MediaPrevious
                    "play", "pause", "resume" -> com.jarvis.assistant.tools.PhoneToolCommand.MediaPlayPause
                    else -> return null
                }
                val res = executor?.execute(cmd) ?: return null
                (fallbackReply.ifBlank { res.spokenReply }) to "Media"
            }
            "find_phone" -> {
                val res = util?.findMyPhone() ?: return null
                res.spokenReply to "Find Phone"
            }
            "navigate" -> {
                val place = call.args["arg0"]?.toString()?.trim().orEmpty()
                if (place.isEmpty()) return null
                val res = util?.navigateTo(place) ?: return null
                res.spokenReply to "Navigation"
            }
            "alarm_action" -> {
                if (call.args["action"]?.toString()?.equals("set", true) == true) {
                    val v = call.args["value"]?.toString().orEmpty()
                    val m = Regex("""(\d{1,2}):(\d{2})""").find(v) ?: return null
                    val h = m.groupValues[1].toIntOrNull() ?: return null
                    val min = m.groupValues[2].toIntOrNull() ?: return null
                    val res = util?.setSystemAlarm(h, min) ?: return null
                    res.spokenReply to "Alarm"
                } else null
            }
            "lock_phone" -> {
                val ok = com.jarvis.assistant.control.JarvisAccessibilityService.instance?.performLockScreen() == true
                (if (ok) "Locked, sir." else "Enable J.A.R.V.I.S Accessibility Service in Settings first, sir.") to "Lock Screen"
            }
            else -> null
        }
    }

    private fun callN8nBackend(text: String, intent: OfflineIntent, targetText: String) {
        val backendQuery = if (intent == OfflineIntent.MORNING_BRIEFING) targetText else text
        val client = backendClient
        if (client == null || !currentConfig.isConfigured) {
            dispatch(
                VoiceEvent.BackendReply(
                    reply = "Add your Jarvis API key in Settings to connect Mini Jarvis.",
                    title = "Not connected",
                    tag = "setup needed",
                ),
            )
            return
        }

        processingJob?.cancel()
        processingJob = scope.launch {
            when (val result = client.sendCommand(currentConfig, backendQuery)) {
                is BackendResult.Success -> {
                    if (customReminderEngine != null) {
                        customReminderEngine.syncFromReply(result.reply)
                        _uiState.update {
                            it.copy(activeRemindersCount = customReminderEngine.activeCount())
                        }
                    } else {
                        reminderScheduler?.syncFromReply(result.reply)
                    }
                    dispatch(
                        VoiceEvent.BackendReply(
                            reply = result.reply,
                            title = "Mini Jarvis",
                            tag = "n8n · live",
                        ),
                    )
                }
                BackendResult.Unauthorized -> {
                    _uiState.update { it.copy(backendOffline = false, backendStatusLabel = "Auth failed") }
                    dispatch(
                        VoiceEvent.BackendError(
                            message = "Authentication failed. Check your X-Jarvis-Key in Settings.",
                            offline = false,
                            statusLabel = "Auth failed",
                        ),
                    )
                }
                is BackendResult.ValidationError -> {
                    _uiState.update { it.copy(backendOffline = false, backendStatusLabel = "Bad request") }
                    dispatch(
                        VoiceEvent.BackendError(
                            message = result.message,
                            offline = false,
                            statusLabel = "Bad request",
                        ),
                    )
                }
                is BackendResult.ServerError -> {
                    _uiState.update { it.copy(backendOffline = false, backendStatusLabel = "HTTP ${result.code}") }
                    dispatch(
                        VoiceEvent.BackendError(
                            message = result.message,
                            offline = false,
                            statusLabel = "HTTP ${result.code}",
                        ),
                    )
                }
                is BackendResult.NetworkError -> {
                    _uiState.update { it.copy(backendOffline = true, backendStatusLabel = "Offline") }
                    // Hold wake-word restart until the spoken offline warning finishes (prevents mic/TTS overlap).
                    transientWarningActive = ttsEngine?.isReady?.value == true
                    dispatch(
                        VoiceEvent.BackendError(
                            message = result.message,
                            offline = true,
                            statusLabel = "Offline",
                        ),
                    )
                    if (transientWarningActive) {
                        speakTransientWarning(LockedScreenSpeechGuard.NETWORK_UNREACHABLE_SPEECH)
                    }
                }
            }
        }
    }

    private fun startRealVoiceUnlock(pin: String?) {
        val launcher = onLaunchUnlock
        if (launcher == null) {
            dispatch(
                VoiceEvent.BackendReply(
                    reply = "Unlock launcher is unavailable right now, sir.",
                    title = "Unlock",
                    tag = "local · error",
                ),
            )
            return
        }
        dispatch(
            VoiceEvent.BackendReply(
                reply = "Unlocking now, sir.",
                title = "Unlocking",
                tag = "local · unlock",
            ),
        )
        launcher(pin) { success, spoken ->
            scope.launch {
                if (success) {
                    unlockFailedAttempts = 0
                } else {
                    unlockFailedAttempts++
                }
                speakReminderAlert(spoken, openFollowUp = false)
            }
        }
    }

    private fun speakReplyInternal(reply: String) {
        val tts = ttsEngine
        if (tts == null || !tts.isReady.value) {
            dispatch(VoiceEvent.TtsFinished)
            return
        }
        val textToSpeak = LockedScreenSpeechGuard.speechTextForLockState(
            fullReply = reply,
            isDeviceLocked = isDeviceLockedProvider(),
            allowDetailsWhenLocked = _uiState.value.readDetailsWhenLocked,
        )
        startSpeakingCadence()
        var completed = false
        replyTtsSafetyJob?.cancel()
        // Generous budget covering synthesis latency + full playback of long task lists.
        val safetyTimeoutMs = maxOf(22_000L, textToSpeak.length * 160L)
        replyTtsSafetyJob = scope.launch {
            delay(safetyTimeoutMs)
            if (!completed) {
                completed = true
                logW("Reply TTS completion callback timed out; resuming wake/follow-up")
                stopSpeakingCadence()
                tts.stop()
                dispatch(VoiceEvent.TtsFinished)
            }
        }
        logD("Speaking reply (len=${textToSpeak.length}, locked=${isDeviceLockedProvider()})")
        tts.speak(textToSpeak) {
            if (completed) return@speak
            completed = true
            replyTtsSafetyJob?.cancel()
            replyTtsSafetyJob = null
            stopSpeakingCadence()
            scope.launch {
                delay(postTtsGuardDelayMs)
                dispatch(VoiceEvent.TtsFinished)
            }
        }
    }

    private fun speakTransientWarning(message: String) {
        val tts = ttsEngine ?: run {
            transientWarningActive = false
            return
        }
        if (!tts.isReady.value) {
            transientWarningActive = false
            return
        }
        wakeWordEngine?.stop()
        tts.speak(message) {
            scope.launch {
                delay(postTtsGuardDelayMs)
                transientWarningActive = false
                if (!servicePaused &&
                    _uiState.value.microphonePermissionGranted &&
                    wakeModeDesired &&
                    pipelineState == VoicePipelineState.IDLE_WAKE_LISTENING
                ) {
                    startWakeWordInternal()
                }
            }
        }
    }

    private fun startSpeakingCadence() {
        speakingPulseJob?.cancel()
        val cartesiaEngine = ttsEngine as? CartesiaTextToSpeechEngine
        speakingPulseJob = scope.launch {
            var t = 0f
            while (true) {
                // Only run fallback cadence when live Cartesia PCM amplitude is not active.
                val liveAmp = cartesiaEngine?.liveAmplitude?.value ?: 0f
                if (liveAmp <= 0.01f) {
                    val env = (0.45f + 0.35f * sin(t * 5.2f) + 0.15f * sin(t * 9.7f)).coerceIn(0.15f, 0.95f)
                    _uiState.update { current ->
                        if (current.status == AssistantStatus.SPEAKING) {
                            current.copy(audioLevel = env)
                        } else {
                            current
                        }
                    }
                }
                delay(48L)
                t += 0.048f
            }
        }
    }

    private fun stopSpeakingCadence() {
        speakingPulseJob?.cancel()
        speakingPulseJob = null
    }

    private fun stopAllSideEffects() {
        phraseTestJob?.cancel()
        phraseTestJob = null
        replyTtsSafetyJob?.cancel()
        replyTtsSafetyJob = null
        followUpTimerJob?.cancel()
        followUpTimerJob = null
        activeFlowJob?.cancel()
        activeFlowJob = null
        processingJob?.cancel()
        processingJob = null
        stopSpeakingCadence()
        wakeWordEngine?.stop()
        sttEngine?.cancel()
        ttsEngine?.stop()
    }

    private fun logD(msg: String) {
        runCatching { Log.d(TAG, msg) }
    }

    private fun logW(msg: String) {
        runCatching { Log.w(TAG, msg) }
    }

    companion object {
        private const val TAG = "JarvisVoice"
        const val POST_WAKE_ACK_GUARD_MS = 100L
        const val POST_TTS_ECHO_GUARD_MS = 260L
        const val POST_MIC_RELEASE_SETTLE_MS = 40L
        const val FOLLOW_UP_REARM_DELAY_MS = 160L
    }
}
