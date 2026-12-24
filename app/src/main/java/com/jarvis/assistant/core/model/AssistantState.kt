package com.jarvis.assistant.core.model

import com.jarvis.assistant.data.local.BackendConfig
import com.jarvis.assistant.reminders.AlertTone
import com.jarvis.assistant.reminders.CustomReminder
import com.jarvis.assistant.voice.tts.TtsVoiceOption
import com.jarvis.assistant.voice.tts.VoiceBoostMath

/**
 * Top-level navigation routes (4-route structure).
 * Voice states remain inside [HOME] rather than pushing separate screens.
 */
enum class JarvisRoute {
    HOME,
    HISTORY,
    ALERTS,
    SETTINGS,
}

/**
 * High-level visual and interaction status of Jarvis.
 */
enum class AssistantStatus(val displayLabel: String) {
    INACTIVE("Inactive"),
    IDLE("Ready"),
    WAKE_DETECTED("Waking"),
    LISTENING("Listening"),
    PROCESSING("Thinking"),
    SPEAKING("Speaking"),
    PERMISSION_REQUIRED("Permission needed"),
}

/**
 * Represents a single editorial conversation entry in History.
 */
data class HistoryItem(
    val id: String,
    val dayGroup: String,
    val timestamp: String,
    val userQuery: String,
    val assistantReply: String,
    val sourceTag: String? = null,
)

/**
 * Immutable UI state snapshot driving Home, History, and Settings.
 */
data class AssistantState(
    val currentRoute: JarvisRoute = JarvisRoute.HOME,
    val status: AssistantStatus = AssistantStatus.INACTIVE,
    val statusMessage: String = "Tap below to grant microphone access for manual voice mode.",
    val liveTranscript: String = "",
    val lastCommandEcho: String = "",
    val lastResponse: String = "",
    val lastResponseTitle: String = "Mini Jarvis",
    val lastResponseTag: String? = null,
    val processingHint: String = "",
    val noticeBanner: String? = null,
    val alwaysListeningEnabled: Boolean = false,
    val backgroundServiceRunning: Boolean = false,
    val backgroundServicePaused: Boolean = false,
    val readDetailsWhenLocked: Boolean = false,
    val wakeWordEnabled: Boolean = false,
    val wakeWordReady: Boolean = false,
    val wakeWordLabel: String = "Unavailable",
    val wakeSensitivity: Float = 0.62f,
    val wakePhrase: String = "Jarvis",
    val wakePhraseTesting: Boolean = false,
    val wakePhraseTestStatus: String? = null,
    val wakeGreeting: String = "At your service, sir.",
    val followUpActive: Boolean = false,
    val microphonePermissionGranted: Boolean = false,
    val backendOffline: Boolean = false,
    val backendEndpointUrl: String = BackendConfig.DEFAULT_ENDPOINT_URL,
    val backendHeaderName: String = BackendConfig.DEFAULT_HEADER_NAME,
    val backendTokenSet: Boolean = false,
    val backendStatusLabel: String = "Token unset",
    val backendConfigured: Boolean = false,
    val backendTesting: Boolean = false,
    val sttConfigured: Boolean = false,
    val sttEngineLabel: String = "Not configured",
    val ttsConfigured: Boolean = false,
    val ttsEngineLabel: String = "Not configured",
    val cartesiaPrimaryKeySet: Boolean = false,
    val cartesiaBackupKeySet: Boolean = false,
    val cartesiaVoiceId: String = com.jarvis.assistant.data.local.CartesiaConfig.DEFAULT_VOICE_ID,
    val cartesiaModelId: String = com.jarvis.assistant.data.local.CartesiaConfig.DEFAULT_MODEL_ID,
    val cartesiaActiveSource: String = "Android offline",
    val cartesiaPreviewStatus: String? = null,
    val voiceBoost: Float = VoiceBoostMath.DEFAULT_BOOST,
    val availableTtsVoices: List<TtsVoiceOption> = emptyList(),
    val audioLevel: Float = 0f,
    val isPreviewMode: Boolean = false,
    val devPreviewUnlocked: Boolean = false,
    val appVersionLabel: String = "v3.0.0.0 (3)",
    val activeRemindersCount: Int = 0,
    val alerts: List<CustomReminder> = emptyList(),
    val defaultAlertTone: AlertTone = AlertTone.HARMONIC_BELL,
    val defaultAlertVibrate: Boolean = true,
    val lastChimeToSpeechGapMs: Long? = null,
    val history: List<HistoryItem> = emptyList(),
)
