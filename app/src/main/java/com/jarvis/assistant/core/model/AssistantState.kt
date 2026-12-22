package com.jarvis.assistant.core.model

/**
 * Top-level navigation routes (3-route structure per design spec).
 * Voice states remain inside [HOME] rather than pushing separate screens.
 */
enum class JarvisRoute {
    HOME,
    HISTORY,
    SETTINGS,
}

/**
 * High-level visual and interaction status of Jarvis.
 *
 * In Phase 2B no microphone, wake-word, STT, TTS, or backend services run;
 * the app always launches in [INACTIVE] to represent actual state honestly.
 */
enum class AssistantStatus(val displayLabel: String) {
    INACTIVE("Inactive"),
    IDLE("Ready"),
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
    val statusMessage: String = "Microphone features are not enabled in this build.",
    val liveTranscript: String = "",
    val lastCommandEcho: String = "",
    val lastResponse: String = "",
    val lastResponseTag: String? = null,
    val processingHint: String = "",
    val alwaysListeningEnabled: Boolean = false,
    val microphonePermissionGranted: Boolean = false,
    val backendOffline: Boolean = false,
    val backendConfigured: Boolean = false,
    val sttConfigured: Boolean = false,
    val ttsConfigured: Boolean = false,
    val audioLevel: Float = 0f,
    val isPreviewMode: Boolean = false,
    val history: List<HistoryItem> = emptyList(),
)
