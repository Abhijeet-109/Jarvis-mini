package com.jarvis.assistant.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.jarvis.assistant.core.model.AssistantState
import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.core.model.JarvisRoute
import com.jarvis.assistant.data.local.BackendConfigStore
import com.jarvis.assistant.data.local.HistoryRepository
import com.jarvis.assistant.data.remote.JarvisBackendClient
import com.jarvis.assistant.di.AppContainer
import com.jarvis.assistant.reminders.AlertTone
import com.jarvis.assistant.voice.pipeline.VoiceCoordinator
import com.jarvis.assistant.voice.stt.SpeechToTextEngine
import com.jarvis.assistant.voice.tts.TextToSpeechEngine
import com.jarvis.assistant.voice.wakeword.WakePhraseResult
import kotlinx.coroutines.flow.StateFlow

/**
 * Thin UI facade over [VoiceCoordinator].
 *
 * Stage 1 keeps the coordinator in [AppContainer]; Stage 2 moves lifecycle
 * ownership into the microphone foreground service while this ViewModel stays unchanged.
 */
class HomeViewModel(
    initialState: AssistantState = AssistantState(),
    val isDebugBuild: Boolean = false,
    sttEngine: SpeechToTextEngine? = null,
    ttsEngine: TextToSpeechEngine? = null,
    backendConfigStore: BackendConfigStore? = null,
    backendClient: JarvisBackendClient? = null,
    historyRepository: HistoryRepository? = null,
    private val coordinator: VoiceCoordinator = VoiceCoordinator(
        initialState = initialState,
        sttEngine = sttEngine,
        ttsEngine = ttsEngine,
        backendConfigStore = backendConfigStore,
        backendClient = backendClient,
        historyRepository = historyRepository,
    ),
) : ViewModel() {

    val uiState: StateFlow<AssistantState> = coordinator.uiState

    fun selectTtsVoice(voiceId: String) = coordinator.selectTtsVoice(voiceId)

    fun previewTtsVoice(voiceId: String) = coordinator.previewTtsVoice(voiceId)

    fun saveCartesiaConfig(
        primaryApiKey: String?,
        backupApiKey: String?,
        voiceId: String,
        modelId: String,
    ) = coordinator.saveCartesiaConfig(primaryApiKey, backupApiKey, voiceId, modelId)

    fun previewCartesiaVoice() = coordinator.previewCartesiaVoice()

    fun updateVoiceBoost(boost: Float) = coordinator.updateVoiceBoost(boost)

    fun unlockDevPreview() = coordinator.unlockDevPreview()

    fun addManualAlert(title: String, dueMillis: Long, snoozeMin: Int, tone: AlertTone, vibrate: Boolean) =
        coordinator.addManualAlert(title, dueMillis, snoozeMin, tone, vibrate)

    fun updateAlert(
        id: String,
        title: String,
        dueMillis: Long,
        snoozeMin: Int,
        tone: AlertTone,
        vibrate: Boolean,
        enabled: Boolean,
    ) = coordinator.updateAlert(id, title, dueMillis, snoozeMin, tone, vibrate, enabled)

    fun toggleAlert(id: String, enabled: Boolean) = coordinator.toggleAlert(id, enabled)

    fun deleteAlert(id: String) = coordinator.deleteAlert(id)

    fun saveAlertDefaults(tone: AlertTone, vibrate: Boolean) = coordinator.saveAlertDefaults(tone, vibrate)

    fun previewAlertTone(tone: AlertTone) = coordinator.previewAlertTone(tone)

    fun updateWakeSensitivity(value: Float) = coordinator.updateWakeSensitivity(value)

    fun validateWakePhrase(phrase: String): WakePhraseResult = coordinator.validateWakePhrase(phrase)

    fun saveWakePhrase(phrase: String): WakePhraseResult = coordinator.saveWakePhrase(phrase)

    fun startPhraseTest(candidatePhrase: String? = null) = coordinator.startPhraseTest(candidatePhrase)

    fun clearPhraseTestStatus() = coordinator.clearPhraseTestStatus()

    fun setWakeWordEnabled(enabled: Boolean) = coordinator.setWakeWordEnabled(enabled)

    fun setAlwaysListeningPreference(enabled: Boolean) = coordinator.setAlwaysListeningPreference(enabled)

    fun setReadDetailsWhenLocked(allowed: Boolean) = coordinator.setReadDetailsWhenLocked(allowed)

    fun onVoiceInputSettingsUnavailable() = coordinator.onVoiceInputSettingsUnavailable()

    fun syncMicrophonePermission(granted: Boolean) = coordinator.syncMicrophonePermission(granted)

    fun onAppForegrounded(granted: Boolean) = coordinator.onAppForegrounded(granted)

    fun onAppBackgrounded() = coordinator.onAppBackgrounded()

    fun navigateTo(route: JarvisRoute) = coordinator.navigateTo(route)

    fun navigateBack(): Boolean = coordinator.navigateBack()

    fun onRequestListening(): Boolean = coordinator.onRequestListening()

    fun onPermissionResult(granted: Boolean) = coordinator.onPermissionResult(granted)

    fun onContinueWithTextOnly() = coordinator.onContinueWithTextOnly()

    fun onDismissActive() = coordinator.onCancelActive()

    fun onStopListening() = coordinator.onStopListening()

    fun onCancelActive() = coordinator.onCancelActive()

    fun onDismissNotice() = coordinator.onDismissNotice()

    fun clearHistory() = coordinator.clearHistory()

    fun onTextCommandSubmitted(rawText: String) = coordinator.onTextCommandSubmitted(rawText)

    fun saveBackendConfig(endpointUrl: String, headerName: String, authToken: String?) =
        coordinator.saveBackendConfig(endpointUrl, headerName, authToken)

    fun onTestConnectionClick() = coordinator.onTestConnectionClick()

    fun applyPreviewState(status: AssistantStatus) {
        if (!isDebugBuild) return
        coordinator.applyPreviewState(status)
    }

    fun setPreviewAudioLevel(level: Float) {
        if (!isDebugBuild) return
        coordinator.setPreviewAudioLevel(level)
    }

    fun togglePreviewOfflineBanner() {
        if (!isDebugBuild) return
        coordinator.togglePreviewOfflineBanner()
    }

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
                        coordinator = appContainer.voiceCoordinator,
                    ) as T
                }
            }
    }
}
