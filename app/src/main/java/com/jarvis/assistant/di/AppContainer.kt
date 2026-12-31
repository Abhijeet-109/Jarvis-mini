package com.jarvis.assistant.di

import android.app.KeyguardManager
import android.content.Context
import com.jarvis.assistant.brain.BlockedAppsStore
import com.jarvis.assistant.brain.LiteRtLmPlannerEngine
import com.jarvis.assistant.calls.FavoritesStore
import com.jarvis.assistant.calls.HeadsetAndRideModeManager
import com.jarvis.assistant.calls.LocalContactsLoader
import com.jarvis.assistant.calls.UtilityActionExecutor
import com.jarvis.assistant.core.model.AssistantState
import com.jarvis.assistant.data.local.BackendConfig
import com.jarvis.assistant.data.local.BackendConfigStore
import com.jarvis.assistant.data.local.CartesiaConfig
import com.jarvis.assistant.data.local.CartesiaConfigStore
import com.jarvis.assistant.data.local.HistoryRepository
import com.jarvis.assistant.data.local.JarvisDatabase
import com.jarvis.assistant.data.local.KeystoreBackendConfigStore
import com.jarvis.assistant.data.local.KeystoreCartesiaConfigStore
import com.jarvis.assistant.data.local.RoomHistoryRepository
import com.jarvis.assistant.data.remote.HttpJarvisBackendClient
import com.jarvis.assistant.data.remote.JarvisBackendClient
import com.jarvis.assistant.reminders.AlertAudioCache
import com.jarvis.assistant.reminders.CustomReminderEngine
import com.jarvis.assistant.reminders.TaskReminderScheduler
import com.jarvis.assistant.tools.AndroidPhoneToolExecutor
import com.jarvis.assistant.tools.PhoneToolExecutor
import com.jarvis.assistant.voice.audio.JarvisChimePlayer
import com.jarvis.assistant.voice.pipeline.VoiceCoordinator
import com.jarvis.assistant.voice.stt.AndroidSpeechToTextEngine
import com.jarvis.assistant.voice.stt.SpeechToTextEngine
import com.jarvis.assistant.voice.tts.BundledVoicePackPlayer
import com.jarvis.assistant.voice.tts.CartesiaTextToSpeechEngine
import com.jarvis.assistant.voice.tts.PersistentReplyCache
import com.jarvis.assistant.voice.tts.SherpaOnnxPiperTtsEngine
import com.jarvis.assistant.voice.tts.TextToSpeechEngine
import com.jarvis.assistant.voice.tts.VoiceBoostMath
import com.jarvis.assistant.voice.tts.VoiceBoostPreferences
import com.jarvis.assistant.voice.wakeword.SherpaOnnxWakeWordEngine
import com.jarvis.assistant.voice.wakeword.WakeWordEngine
import com.jarvis.assistant.voice.wakeword.WakeWordPreferences

/**
 * Manual dependency container for the app.
 *
 * Holds voice engines, encrypted config + n8n client, and the shared [VoiceCoordinator].
 */
class AppContainer(
    context: Context? = null,
    val isDebugBuild: Boolean = false,
    val wakeWordEngine: WakeWordEngine? = context?.let { SherpaOnnxWakeWordEngine(it) },
    val wakeWordPrefs: WakeWordPreferences? = context?.let { WakeWordPreferences(it) },
    val chimePlayer: JarvisChimePlayer? = context?.let { JarvisChimePlayer() },
    val speechToTextEngine: SpeechToTextEngine? = context?.let { AndroidSpeechToTextEngine(it) },
    val cartesiaConfigStore: CartesiaConfigStore? = context?.let { KeystoreCartesiaConfigStore(it) },
    val voiceBoostPrefs: VoiceBoostPreferences? = context?.let { VoiceBoostPreferences(it) },
    val bundledVoicePack: BundledVoicePackPlayer? = context?.let { BundledVoicePackPlayer(it) },
    val persistentReplyCache: PersistentReplyCache? = context?.let { PersistentReplyCache(it) },
    val piperTtsEngine: TextToSpeechEngine? = context?.let { SherpaOnnxPiperTtsEngine(it) },
    val textToSpeechEngine: TextToSpeechEngine? = if (piperTtsEngine != null && cartesiaConfigStore != null) {
        CartesiaTextToSpeechEngine(
            fallback = piperTtsEngine,
            configStore = cartesiaConfigStore,
            boostPrefs = voiceBoostPrefs,
            voicePack = bundledVoicePack,
            replyCache = persistentReplyCache,
        )
    } else {
        piperTtsEngine
    },
    val blockedAppsStore: BlockedAppsStore? = context?.let { BlockedAppsStore(it) },
    val favoritesStore: FavoritesStore? = context?.let { FavoritesStore(it) },
    val unlockSecretStore: com.jarvis.assistant.control.UnlockSecretStore? = context?.let {
        com.jarvis.assistant.control.UnlockSecretStore(it)
    },
    val phoneToolExecutor: PhoneToolExecutor? = context?.let { ctx ->
        AndroidPhoneToolExecutor(
            context = ctx,
            isPackageBlocked = { pkg -> blockedAppsStore?.isBlocked(pkg) == true },
        )
    },
    val contactsLoader: LocalContactsLoader? = context?.let { LocalContactsLoader(it) },
    val utilityActionExecutor: UtilityActionExecutor? = context?.let { UtilityActionExecutor(it) },
    val headsetAndRideManager: HeadsetAndRideModeManager? = context?.let { HeadsetAndRideModeManager(it) },
    val alertAudioCache: AlertAudioCache? = if (context != null && cartesiaConfigStore != null) {
        AlertAudioCache(context, cartesiaConfigStore)
    } else {
        null
    },
    val backendConfigStore: BackendConfigStore? = context?.let { KeystoreBackendConfigStore(it) },
    val backendClient: JarvisBackendClient? = HttpJarvisBackendClient(),
    val liteRtLmPlannerEngine: LiteRtLmPlannerEngine? = context?.let { LiteRtLmPlannerEngine(it) },
    val debugLogger: com.jarvis.assistant.diagnostics.ConversationDebugLogger? = context?.let {
        com.jarvis.assistant.diagnostics.ConversationDebugLogger(it)
    },
    private val appContext: Context? = context?.applicationContext,
    val reminderScheduler: TaskReminderScheduler? = context?.let { TaskReminderScheduler(it) },
    val historyRepository: HistoryRepository? = context?.let {
        RoomHistoryRepository(JarvisDatabase.getInstance(it).historyDao())
    },
) {
    private val initialConfig: BackendConfig = backendConfigStore?.load() ?: BackendConfig()
    private val initialCartesia: CartesiaConfig = cartesiaConfigStore?.load() ?: CartesiaConfig()

    val appVersionLabel: String = context?.let { ctx ->
        runCatching {
            val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
            "v${pi.versionName}"
        }.getOrDefault("v4.1.2.8")
    } ?: "v4.1.2.8"

    val customReminderEngine: CustomReminderEngine? = context?.let { ctx ->
        CustomReminderEngine(
            context = ctx,
            audioCache = alertAudioCache,
            alarmScheduler = reminderScheduler,
        ) { reminder, attempt ->
            voiceCoordinator.handleCustomReminderFired(reminder, attempt)
        }
    }

    val initialAssistantState: AssistantState = AssistantState(
        appVersionLabel = appVersionLabel,
        voiceBoost = voiceBoostPrefs?.loadBoost() ?: VoiceBoostMath.DEFAULT_BOOST,
        activeRemindersCount = customReminderEngine?.activeCount() ?: 0,
        alerts = customReminderEngine?.alertsFlow?.value.orEmpty(),
        defaultAlertTone = customReminderEngine?.defaultTone ?: com.jarvis.assistant.reminders.AlertTone.HARMONIC_BELL,
        defaultAlertVibrate = customReminderEngine?.defaultVibrate ?: true,
        sttConfigured = speechToTextEngine?.isAvailable == true,
        sttEngineLabel = speechToTextEngine?.displayName ?: "Not configured",
        ttsEngineLabel = textToSpeechEngine?.displayName ?: "Not configured",
        cartesiaPrimaryKeySet = initialCartesia.hasPrimaryKey,
        cartesiaBackupKeySet = initialCartesia.hasBackupKey,
        cartesiaVoiceId = initialCartesia.voiceId,
        cartesiaModelId = initialCartesia.modelId,
        cartesiaActiveSource = when {
            initialCartesia.hasPrimaryKey -> "Cartesia · Primary"
            initialCartesia.hasBackupKey -> "Cartesia · Backup"
            else -> "Android offline"
        },
        wakeWordReady = wakeWordEngine?.isAvailable == true,
        wakeWordLabel = wakeWordEngine?.displayName ?: "Unavailable",
        wakeSensitivity = wakeWordPrefs?.loadSensitivity() ?: 0.5f,
        backendEndpointUrl = initialConfig.endpointUrl,
        backendHeaderName = initialConfig.headerName,
        backendTokenSet = initialConfig.authToken.isNotBlank(),
        backendConfigured = initialConfig.isConfigured,
        backendStatusLabel = if (initialConfig.isConfigured) "Ready" else "Token unset",
    )

    val voiceCoordinator: VoiceCoordinator by lazy {
        val keyguardManager = context?.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        VoiceCoordinator(
            initialState = initialAssistantState,
            wakeWordEngine = wakeWordEngine,
            wakeWordPrefs = wakeWordPrefs,
            chimePlayer = chimePlayer,
            sttEngine = speechToTextEngine,
            ttsEngine = textToSpeechEngine,
            backendConfigStore = backendConfigStore,
            backendClient = backendClient,
            cartesiaConfigStore = cartesiaConfigStore,
            phoneToolExecutor = phoneToolExecutor,
            blockedAppsStore = blockedAppsStore,
            favoritesStore = favoritesStore,
            contactsLoader = contactsLoader,
            utilityActionExecutor = utilityActionExecutor,
            headsetAndRideManager = headsetAndRideManager,
            reminderScheduler = null,
            customReminderEngine = customReminderEngine,
            fallbackTtsEngine = piperTtsEngine,
            historyRepository = historyRepository,
            isDeviceLockedProvider = { keyguardManager?.isKeyguardLocked == true },
            unlockSecretStore = unlockSecretStore,
            onLaunchUnlock = context?.let { ctx ->
                { pin, cb ->
                    com.jarvis.assistant.control.UnlockWakeActivity.launch(ctx, pin, cb)
                }
            },
            localLlmEngine = liteRtLmPlannerEngine,
            debugLogger = debugLogger,
            appContext = appContext,
        )
    }

    fun release() {
        voiceCoordinator.release()
        liteRtLmPlannerEngine?.unload()
        wakeWordEngine?.release()
        speechToTextEngine?.destroy()
        textToSpeechEngine?.shutdown()
    }
}
