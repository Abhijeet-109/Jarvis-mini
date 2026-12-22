package com.jarvis.assistant.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.jarvis.assistant.core.model.AssistantState
import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.core.model.HistoryItem
import com.jarvis.assistant.core.model.JarvisRoute
import com.jarvis.assistant.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Holds UI and navigation state for Jarvis across Home, History, and Settings.
 *
 * No microphone, wake-word, STT, TTS, or backend services are wired in Phase 2B.
 * All preview states are strictly gated by [isDebugBuild].
 */
class HomeViewModel(
    initialState: AssistantState = AssistantState(),
    val isDebugBuild: Boolean = false,
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<AssistantState> = _uiState.asStateFlow()

    fun navigateTo(route: JarvisRoute) {
        _uiState.update { it.copy(currentRoute = route) }
    }

    /** Handles Android back navigation cleanly across routes and active states. Returns true if consumed. */
    fun navigateBack(): Boolean {
        val current = _uiState.value
        return when {
            current.currentRoute != JarvisRoute.HOME -> {
                _uiState.update { it.copy(currentRoute = JarvisRoute.HOME) }
                true
            }
            current.status != AssistantStatus.INACTIVE -> {
                _uiState.update {
                    it.copy(
                        status = AssistantStatus.INACTIVE,
                        alwaysListeningEnabled = false,
                        isPreviewMode = false,
                        audioLevel = 0f,
                        statusMessage = "Microphone features are not enabled in this build.",
                    )
                }
                true
            }
            else -> false
        }
    }

    /**
     * Real user tap on "Turn listening on" / mic control.
     * Honestly transitions to [AssistantStatus.PERMISSION_REQUIRED] rather than
     * pretending microphone monitoring is active.
     */
    fun onRequestListening() {
        _uiState.update {
            it.copy(
                currentRoute = JarvisRoute.HOME,
                status = AssistantStatus.PERMISSION_REQUIRED,
                alwaysListeningEnabled = false,
                isPreviewMode = false,
                statusMessage = "Microphone access and voice capture will be enabled in Phase 3.",
            )
        }
    }

    fun onContinueWithTextOnly() {
        _uiState.update {
            it.copy(
                status = AssistantStatus.INACTIVE,
                alwaysListeningEnabled = false,
                isPreviewMode = false,
                statusMessage = "Text-only mode selected. Backend integration arrives in Phase 5.",
            )
        }
    }

    fun onDismissActive() {
        _uiState.update {
            it.copy(
                status = AssistantStatus.INACTIVE,
                alwaysListeningEnabled = false,
                isPreviewMode = false,
                audioLevel = 0f,
                statusMessage = "Microphone features are not enabled in this build.",
            )
        }
    }

    fun onTextCommandAttempt() {
        _uiState.update {
            it.copy(
                backendOffline = true,
                statusMessage = "Backend not configured yet (Phase 5). No command was sent.",
            )
        }
    }

    fun onRetryConnection() {
        _uiState.update {
            it.copy(
                backendOffline = false,
                statusMessage = if (it.isPreviewMode) {
                    it.statusMessage
                } else {
                    "Microphone features are not enabled in this build."
                },
            )
        }
    }

    /** Debug-only helper to inspect every blob visual state without fake backend logic. */
    fun applyPreviewState(status: AssistantStatus) {
        if (!isDebugBuild) return
        _uiState.update {
            when (status) {
                AssistantStatus.INACTIVE -> it.copy(
                    status = AssistantStatus.INACTIVE,
                    alwaysListeningEnabled = false,
                    isPreviewMode = false,
                    audioLevel = 0f,
                    history = emptyList(),
                    statusMessage = "Microphone features are not enabled in this build.",
                )
                AssistantStatus.IDLE -> it.copy(
                    status = AssistantStatus.IDLE,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = 0f,
                    history = samplePreviewHistory(),
                    statusMessage = "Tap to speak anytime",
                )
                AssistantStatus.LISTENING -> it.copy(
                    status = AssistantStatus.LISTENING,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = it.audioLevel.takeIf { lvl -> lvl > 0.05f } ?: 0.58f,
                    liveTranscript = "Remind me to pay the electricity bill tomorrow evening",
                    history = samplePreviewHistory(),
                )
                AssistantStatus.PROCESSING -> it.copy(
                    status = AssistantStatus.PROCESSING,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = 0f,
                    lastCommandEcho = "Remind me to pay the electricity bill tomorrow evening.",
                    processingHint = "Routing to tasks workflow",
                    history = samplePreviewHistory(),
                )
                AssistantStatus.SPEAKING -> it.copy(
                    status = AssistantStatus.SPEAKING,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = it.audioLevel.takeIf { lvl -> lvl > 0.05f } ?: 0.65f,
                    lastCommandEcho = "Remind me to pay the electricity bill tomorrow evening.",
                    lastResponse = "Got it. I added electricity bill payment to your tasks for tomorrow at 6:00 PM.",
                    lastResponseTag = "n8n · tasks",
                    history = samplePreviewHistory(),
                )
                AssistantStatus.PERMISSION_REQUIRED -> it.copy(
                    status = AssistantStatus.PERMISSION_REQUIRED,
                    alwaysListeningEnabled = false,
                    isPreviewMode = true,
                    audioLevel = 0f,
                    history = samplePreviewHistory(),
                )
            }
        }
    }

    fun setPreviewAudioLevel(level: Float) {
        if (!isDebugBuild) return
        _uiState.update { it.copy(audioLevel = level.coerceIn(0f, 1f)) }
    }

    fun togglePreviewOfflineBanner() {
        if (!isDebugBuild) return
        _uiState.update { it.copy(backendOffline = !it.backendOffline) }
    }

    private fun samplePreviewHistory(): List<HistoryItem> = listOf(
        HistoryItem(
            id = "sample-1",
            dayGroup = "TODAY",
            timestamp = "22:41",
            userQuery = "What did I spend on groceries this week?",
            assistantReply = "You logged three grocery expenses totaling ₹2,480 this week.",
            sourceTag = "finance",
        ),
        HistoryItem(
            id = "sample-2",
            dayGroup = "TODAY",
            timestamp = "21:14",
            userQuery = "Remind me to pay the electricity bill tomorrow evening.",
            assistantReply = "Added to your tasks for tomorrow at 6:00 PM.",
            sourceTag = "tasks",
        ),
        HistoryItem(
            id = "sample-3",
            dayGroup = "YESTERDAY",
            timestamp = "09:05",
            userQuery = "Show pending tasks for this week.",
            assistantReply = "Three open tasks: review monthly budget, send design notes, and renew domain.",
            sourceTag = "tasks",
        ),
        HistoryItem(
            id = "sample-4",
            dayGroup = "YESTERDAY",
            timestamp = "08:30",
            userQuery = "Log coffee ₹180",
            assistantReply = "Logged ₹180 under Food & Drink.",
        ),
    )

    companion object {
        fun provideFactory(appContainer: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(HomeViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return HomeViewModel(
                        initialState = appContainer.initialAssistantState,
                        isDebugBuild = appContainer.isDebugBuild,
                    ) as T
                }
            }
    }
}
