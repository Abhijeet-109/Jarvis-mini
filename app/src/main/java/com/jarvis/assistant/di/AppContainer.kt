package com.jarvis.assistant.di

import android.app.KeyguardManager
import android.content.Context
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
import com.jarvis.assistant.reminders.CustomReminderEngine
import com.jarvis.assistant.reminders.TaskReminderScheduler
import com.jarvis.assistant.voice.audio.JarvisChimePlayer
import com.jarvis.assistant.voice.pipeline.VoiceCoordinator
import com.jarvis.assistant.voice.stt.AndroidSpeechToTextEngine
import com.jarvis.assistant.voice.stt.SpeechToTextEngine
import com.jarvis.assistant.voice.tts.AndroidTextToSpeechEngine
import com.jarvis.assistant.voice.tts.CartesiaTextToSpeechEngine
import com.jarvis.assistant.voice.tts.TextToSpeechEngine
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
    val androidTtsEngine: TextToSpeechEngine? = context?.let { AndroidTextToSpeechEngine(it) },
    val textToSpeechEngine: TextToSpeechEngine? = if (androidTtsEngine != null && cartesiaConfigStore != null) {
        CartesiaTextToSpeechEngine(
            fallback = androidTtsEngine,
            configStore = cartesiaConfigStore,
        )
    } else {
        androidTtsEngine
    },
    val backendConfigStore: BackendConfigStore? = context?.let { KeystoreBackendConfigStore(it) },
    val backendClient: JarvisBackendClient? = HttpJarvisBackendClient(),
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
            "v${pi.versionName} (${pi.longVersionCode})"
        }.getOrDefault("v2.0.0 (2)")
    } ?: "v2.0.0 (2)"

    val customReminderEngine: CustomReminderEngine? = context?.let { ctx ->
        CustomReminderEngine(ctx) { reminder, attempt ->
            voiceCoordinator.handleCustomReminderFired(reminder.title, attempt)
        }
    }

    val initialAssistantState: AssistantState = AssistantState(
        appVersionLabel = appVersionLabel,
        activeRemindersCount = customReminderEngine?.activeCount() ?: 0,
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
            reminderScheduler = null,
            customReminderEngine = customReminderEngine,
            historyRepository = historyRepository,
            isDeviceLockedProvider = { keyguardManager?.isKeyguardLocked == true },
        )
    }

    fun release() {
        voiceCoordinator.release()
        wakeWordEngine?.release()
        speechToTextEngine?.destroy()
        textToSpeechEngine?.shutdown()
    }
}
