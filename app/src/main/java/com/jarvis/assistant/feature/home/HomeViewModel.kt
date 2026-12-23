package com.jarvis.assistant.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.jarvis.assistant.core.model.AssistantState
import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.core.model.HistoryItem
import com.jarvis.assistant.core.model.JarvisRoute
import com.jarvis.assistant.data.local.BackendConfig
import com.jarvis.assistant.data.local.BackendConfigStore
import com.jarvis.assistant.data.remote.BackendResult
import com.jarvis.assistant.data.remote.JarvisBackendClient
import com.jarvis.assistant.di.AppContainer
import com.jarvis.assistant.voice.stt.SpeechToTextEngine
import com.jarvis.assistant.voice.stt.SpeechToTextEvent
import com.jarvis.assistant.voice.tts.TextToSpeechEngine
import kotlinx.coroutines.Job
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
 * Coordinates UI, navigation, Phase 3 voice engines, and Phase 5 n8n backend calls.
 */
class HomeViewModel(
    initialState: AssistantState = AssistantState(),
    val isDebugBuild: Boolean = false,
    private val sttEngine: SpeechToTextEngine? = null,
    private val ttsEngine: TextToSpeechEngine? = null,
    private val backendConfigStore: BackendConfigStore? = null,
    private val backendClient: JarvisBackendClient? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(initialState)
    val uiState: StateFlow<AssistantState> = _uiState.asStateFlow()

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private var speakingPulseJob: Job? = null
    private var processingJob: Job? = null
    private var nextEntryNumber = 1
    private var currentConfig: BackendConfig = backendConfigStore?.load() ?: BackendConfig(
        endpointUrl = initialState.backendEndpointUrl,
        headerName = initialState.backendHeaderName,
    )

    init {
        ttsEngine?.let { engine ->
            viewModelScope.launch {
                engine.isReady.collect { ready ->
                    _uiState.update {
                        it.copy(
                            ttsConfigured = ready,
                            ttsEngineLabel = engine.displayName,
                        )
                    }
                }
            }
            viewModelScope.launch {
                engine.availableVoices.collect { voices ->
                    _uiState.update {
                        it.copy(
                            availableTtsVoices = voices,
                            ttsEngineLabel = engine.displayName,
                        )
                    }
                }
            }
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

    fun onVoiceInputSettingsUnavailable() {
        _uiState.update {
            it.copy(noticeBanner = "Voice input settings are not available on this device.")
        }
    }

    fun syncMicrophonePermission(granted: Boolean) {
        _uiState.update { current ->
            val updatedStatus = when {
                current.isPreviewMode -> current.status
                granted && current.status == AssistantStatus.PERMISSION_REQUIRED -> AssistantStatus.IDLE
                !granted && (current.status == AssistantStatus.IDLE || current.status == AssistantStatus.LISTENING) -> {
                    AssistantStatus.PERMISSION_REQUIRED
                }
                else -> current.status
            }
            current.copy(
                microphonePermissionGranted = granted,
                status = updatedStatus,
                sttConfigured = sttEngine?.isAvailable == true,
                sttEngineLabel = sttEngine?.displayName ?: current.sttEngineLabel,
                statusMessage = if (granted && updatedStatus == AssistantStatus.IDLE) {
                    "Tap the blob or mic button to speak."
                } else {
                    current.statusMessage
                },
            )
        }
    }

    fun navigateTo(route: JarvisRoute) {
        _uiState.update { it.copy(currentRoute = route) }
    }

    /** Handles Android back navigation cleanly across routes and active voice states. */
    fun navigateBack(): Boolean {
        val current = _uiState.value
        return when {
            current.currentRoute != JarvisRoute.HOME -> {
                _uiState.update { it.copy(currentRoute = JarvisRoute.HOME) }
                true
            }
            current.status == AssistantStatus.LISTENING ||
                current.status == AssistantStatus.PROCESSING ||
                current.status == AssistantStatus.SPEAKING -> {
                onCancelActive()
                true
            }
            current.isPreviewMode -> {
                _uiState.update {
                    it.copy(
                        status = if (it.microphonePermissionGranted) AssistantStatus.IDLE else AssistantStatus.INACTIVE,
                        isPreviewMode = false,
                        alwaysListeningEnabled = false,
                        audioLevel = 0f,
                    )
                }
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
                    statusMessage = "Jarvis needs microphone access to capture your voice commands.",
                )
            }
            return true
        }

        startRealListening()
        return false
    }

    fun onPermissionResult(granted: Boolean) {
        syncMicrophonePermission(granted)
        if (granted) {
            startRealListening()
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
        stopVoiceEngines()
        _uiState.update {
            it.copy(
                status = AssistantStatus.INACTIVE,
                alwaysListeningEnabled = false,
                isPreviewMode = false,
                audioLevel = 0f,
                statusMessage = "Microphone is closed. You can type commands anytime.",
            )
        }
    }

    fun onDismissActive() {
        onCancelActive()
    }

    fun onStopListening() {
        if (_uiState.value.status == AssistantStatus.LISTENING) {
            sttEngine?.stopListening()
        }
    }

    fun onCancelActive() {
        stopVoiceEngines()
        _uiState.update {
            val resting = if (it.microphonePermissionGranted) AssistantStatus.IDLE else AssistantStatus.INACTIVE
            it.copy(
                status = resting,
                isPreviewMode = false,
                audioLevel = 0f,
                liveTranscript = "",
                statusMessage = if (resting == AssistantStatus.IDLE) {
                    "Tap the blob or mic button to speak."
                } else {
                    "Microphone is closed. Tap below to turn on manual voice mode."
                },
            )
        }
    }

    fun onAppBackgrounded() {
        if (_uiState.value.status == AssistantStatus.LISTENING) {
            sttEngine?.cancel()
            _uiState.update {
                it.copy(
                    status = if (it.microphonePermissionGranted) AssistantStatus.IDLE else AssistantStatus.INACTIVE,
                    audioLevel = 0f,
                    liveTranscript = "",
                )
            }
        }
    }

    fun onDismissNotice() {
        _uiState.update { it.copy(noticeBanner = null, backendOffline = false) }
    }

    fun onTextCommandSubmitted(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty()) return
        _uiState.update { it.copy(currentRoute = JarvisRoute.HOME) }
        handleUserUtterance(text)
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
        viewModelScope.launch {
            val result = client.testConnection(currentConfig)
            _uiState.update {
                when (result) {
                    // Empty `{}` probe returning 400 proves BOTH HTTPS reachability AND valid header auth!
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

    private fun startRealListening() {
        val engine = sttEngine
        if (engine == null || !engine.isAvailable) {
            _uiState.update {
                it.copy(
                    status = AssistantStatus.IDLE,
                    noticeBanner = "No speech recognition service available on this device.",
                )
            }
            return
        }

        stopVoiceEngines()
        _uiState.update {
            it.copy(
                currentRoute = JarvisRoute.HOME,
                status = AssistantStatus.LISTENING,
                isPreviewMode = false,
                liveTranscript = "",
                audioLevel = 0.08f,
                noticeBanner = null,
            )
        }

        engine.startListening { event ->
            when (event) {
                is SpeechToTextEvent.Ready -> Unit
                is SpeechToTextEvent.RmsChanged -> {
                    _uiState.update { current ->
                        if (current.status == AssistantStatus.LISTENING) {
                            val smoothed = current.audioLevel * 0.45f + event.normalizedLevel * 0.55f
                            current.copy(audioLevel = smoothed)
                        } else {
                            current
                        }
                    }
                }
                is SpeechToTextEvent.PartialResult -> {
                    _uiState.update { current ->
                        if (current.status == AssistantStatus.LISTENING) {
                            current.copy(liveTranscript = event.text)
                        } else {
                            current
                        }
                    }
                }
                is SpeechToTextEvent.FinalResult -> {
                    handleUserUtterance(event.text)
                }
                is SpeechToTextEvent.Error -> {
                    _uiState.update { current ->
                        current.copy(
                            status = if (current.microphonePermissionGranted) {
                                AssistantStatus.IDLE
                            } else {
                                AssistantStatus.PERMISSION_REQUIRED
                            },
                            audioLevel = 0f,
                            liveTranscript = "",
                            noticeBanner = event.message,
                        )
                    }
                }
            }
        }
    }

    private fun handleUserUtterance(text: String) {
        stopVoiceEngines()

        val client = backendClient
        if (client == null || !currentConfig.isConfigured) {
            val reply = "Add your Jarvis API key in Settings to connect Mini Jarvis, sir."
            presentReply(
                query = text,
                reply = reply,
                title = "Not connected",
                tag = "setup needed",
                offline = false,
                statusLabel = "Token unset",
            )
            return
        }

        _uiState.update {
            it.copy(
                status = AssistantStatus.PROCESSING,
                audioLevel = 0f,
                liveTranscript = "",
                lastCommandEcho = text,
                processingHint = "Sending to Mini Jarvis...",
                noticeBanner = null,
            )
        }

        processingJob = viewModelScope.launch {
            when (val result = client.sendCommand(currentConfig, text)) {
                is BackendResult.Success -> {
                    presentReply(
                        query = text,
                        reply = result.reply,
                        title = "Mini Jarvis",
                        tag = "n8n · live",
                        offline = false,
                        statusLabel = "Connected",
                    )
                }
                BackendResult.Unauthorized -> {
                    presentError(
                        text = text,
                        message = "Authentication failed. Check your X-Jarvis-Key in Settings.",
                        offline = false,
                        statusLabel = "Auth failed",
                    )
                }
                is BackendResult.ValidationError -> {
                    presentError(
                        text = text,
                        message = result.message,
                        offline = false,
                        statusLabel = "Bad request",
                    )
                }
                is BackendResult.ServerError -> {
                    presentError(
                        text = text,
                        message = result.message,
                        offline = false,
                        statusLabel = "HTTP ${result.code}",
                    )
                }
                is BackendResult.NetworkError -> {
                    presentError(
                        text = text,
                        message = result.message,
                        offline = true,
                        statusLabel = "Offline",
                    )
                }
            }
        }
    }

    private fun presentReply(
        query: String,
        reply: String,
        title: String,
        tag: String,
        offline: Boolean,
        statusLabel: String,
    ) {
        val entry = HistoryItem(
            id = "entry-${nextEntryNumber++}",
            dayGroup = "TODAY",
            timestamp = LocalTime.now().format(timeFormatter),
            userQuery = query,
            assistantReply = reply,
            sourceTag = tag,
        )
        _uiState.update {
            it.copy(
                status = AssistantStatus.SPEAKING,
                lastCommandEcho = query,
                lastResponse = reply,
                lastResponseTitle = title,
                lastResponseTag = tag,
                backendOffline = offline,
                backendStatusLabel = statusLabel,
                history = listOf(entry) + it.history,
            )
        }

        val tts = ttsEngine
        if (tts != null && tts.isReady.value) {
            startSpeakingCadence()
            tts.speak(reply) {
                stopSpeakingCadence()
                _uiState.update { current ->
                    if (current.status == AssistantStatus.SPEAKING && !current.isPreviewMode) {
                        current.copy(
                            status = if (current.microphonePermissionGranted) {
                                AssistantStatus.IDLE
                            } else {
                                AssistantStatus.INACTIVE
                            },
                            audioLevel = 0f,
                        )
                    } else {
                        current
                    }
                }
            }
        }
    }

    private fun presentError(
        text: String,
        message: String,
        offline: Boolean,
        statusLabel: String,
    ) {
        _uiState.update { current ->
            current.copy(
                status = if (current.microphonePermissionGranted) AssistantStatus.IDLE else AssistantStatus.INACTIVE,
                audioLevel = 0f,
                lastCommandEcho = text,
                backendOffline = offline,
                backendStatusLabel = statusLabel,
                noticeBanner = message,
            )
        }
    }

    private fun startSpeakingCadence() {
        speakingPulseJob?.cancel()
        speakingPulseJob = viewModelScope.launch {
            var t = 0f
            while (true) {
                val env = (0.45f + 0.35f * sin(t * 5.2f) + 0.15f * sin(t * 9.7f)).coerceIn(0.15f, 0.95f)
                _uiState.update { current ->
                    if (current.status == AssistantStatus.SPEAKING) {
                        current.copy(audioLevel = env)
                    } else {
                        current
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

    private fun stopVoiceEngines() {
        processingJob?.cancel()
        processingJob = null
        stopSpeakingCadence()
        sttEngine?.cancel()
        ttsEngine?.stop()
    }

    override fun onCleared() {
        stopVoiceEngines()
        super.onCleared()
    }

    /** Debug-only helper to inspect every blob visual state without touching mic/backend. */
    fun applyPreviewState(status: AssistantStatus) {
        if (!isDebugBuild) return
        stopVoiceEngines()
        _uiState.update {
            when (status) {
                AssistantStatus.INACTIVE -> it.copy(
                    status = AssistantStatus.INACTIVE,
                    alwaysListeningEnabled = false,
                    isPreviewMode = false,
                    audioLevel = 0f,
                    statusMessage = "Microphone is closed. Tap below to turn on manual voice mode.",
                )
                AssistantStatus.IDLE -> it.copy(
                    status = AssistantStatus.IDLE,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = 0f,
                    statusMessage = "Tap to speak anytime",
                )
                AssistantStatus.LISTENING -> it.copy(
                    status = AssistantStatus.LISTENING,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = it.audioLevel.takeIf { lvl -> lvl > 0.05f } ?: 0.58f,
                    liveTranscript = "Remind me to pay the electricity bill tomorrow evening",
                )
                AssistantStatus.PROCESSING -> it.copy(
                    status = AssistantStatus.PROCESSING,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = 0f,
                    lastCommandEcho = "Remind me to pay the electricity bill tomorrow evening.",
                    processingHint = "Routing to tasks workflow",
                )
                AssistantStatus.SPEAKING -> it.copy(
                    status = AssistantStatus.SPEAKING,
                    alwaysListeningEnabled = true,
                    isPreviewMode = true,
                    audioLevel = it.audioLevel.takeIf { lvl -> lvl > 0.05f } ?: 0.65f,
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
                        sttEngine = appContainer.speechToTextEngine,
                        ttsEngine = appContainer.textToSpeechEngine,
                        backendConfigStore = appContainer.backendConfigStore,
                        backendClient = appContainer.backendClient,
                    ) as T
                }
            }
    }
}
