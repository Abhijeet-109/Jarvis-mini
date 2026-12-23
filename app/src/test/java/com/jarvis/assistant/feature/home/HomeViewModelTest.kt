package com.jarvis.assistant.feature.home

import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.core.model.HistoryItem
import com.jarvis.assistant.core.model.JarvisRoute
import com.jarvis.assistant.data.local.BackendConfig
import com.jarvis.assistant.data.local.BackendConfigStore
import com.jarvis.assistant.data.local.HistoryRepository
import kotlinx.coroutines.flow.Flow
import com.jarvis.assistant.data.remote.BackendResult
import com.jarvis.assistant.data.remote.JarvisBackendClient
import com.jarvis.assistant.di.AppContainer
import com.jarvis.assistant.voice.stt.SpeechToTextEngine
import com.jarvis.assistant.voice.stt.SpeechToTextEvent
import com.jarvis.assistant.voice.tts.TextToSpeechEngine
import com.jarvis.assistant.voice.tts.TtsVoiceOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun initialState_isHonestInactive() = runTest {
        val viewModel = HomeViewModel()
        val state = viewModel.uiState.first()

        assertEquals(JarvisRoute.HOME, state.currentRoute)
        assertEquals(AssistantStatus.INACTIVE, state.status)
        assertFalse(state.alwaysListeningEnabled)
        assertFalse(state.microphonePermissionGranted)
        assertFalse(state.backendConfigured)
        assertTrue(state.history.isEmpty())
    }

    @Test
    fun factory_wiresDebugFlagFromAppContainer() = runTest {
        val container = AppContainer(isDebugBuild = true)
        val viewModel = HomeViewModel.provideFactory(container)
            .create(HomeViewModel::class.java)

        assertTrue(viewModel.isDebugBuild)
        assertEquals(container.initialAssistantState, viewModel.uiState.first())
    }

    @Test
    fun voiceLoop_sendsToN8nBackendSpeaksReplyAndLogsHistory() = runTest {
        val stt = FakeSttEngine()
        val tts = FakeTtsEngine(ready = true)
        val store = FakeConfigStore(
            BackendConfig(
                endpointUrl = "https://n8n.example.com/webhook/jarvis-voice",
                headerName = "X-Jarvis-Key",
                authToken = "test-token",
            ),
        )
        val client = FakeBackendClient(
            commandResult = BackendResult.Success("Added, sir: buy milk.", "jarvis-android"),
        )
        val vm = HomeViewModel(
            sttEngine = stt,
            ttsEngine = tts,
            backendConfigStore = store,
            backendClient = client,
        )
        runCurrent()

        vm.syncMicrophonePermission(true)
        assertFalse(vm.onRequestListening())
        testDispatcher.scheduler.advanceTimeBy(120L)
        runCurrent()
        assertEquals(AssistantStatus.LISTENING, vm.uiState.first().status)

        stt.emit(SpeechToTextEvent.RmsChanged(0.8f))
        stt.emit(SpeechToTextEvent.PartialResult("Buy milk"))
        runCurrent()
        assertEquals("Buy milk", vm.uiState.first().liveTranscript)
        assertTrue(vm.uiState.first().audioLevel > 0.3f)

        stt.emit(SpeechToTextEvent.FinalResult("Buy milk"))
        runCurrent()

        val speaking = vm.uiState.first()
        assertEquals(AssistantStatus.SPEAKING, speaking.status)
        assertEquals("Added, sir: buy milk.", speaking.lastResponse)
        assertEquals("n8n · live", speaking.lastResponseTag)
        assertEquals(1, speaking.history.size)
        assertEquals("Added, sir: buy milk.", tts.lastSpoken)

        tts.completeSpeech()
        testDispatcher.scheduler.advanceTimeBy(400L)
        runCurrent()
        assertEquals(AssistantStatus.INACTIVE, vm.uiState.first().status)
    }

    @Test
    fun backendNetworkError_setsOfflineBannerSpeaksWarningAndRecovers() = runTest {
        val tts = FakeTtsEngine(ready = true)
        val store = FakeConfigStore(
            BackendConfig(authToken = "test-token"),
        )
        val client = FakeBackendClient(
            commandResult = BackendResult.NetworkError("Connection timed out."),
        )
        val vm = HomeViewModel(
            ttsEngine = tts,
            backendConfigStore = store,
            backendClient = client,
        )
        vm.syncMicrophonePermission(true)

        vm.onTextCommandSubmitted("Pending tasks?")
        runCurrent()

        val state = vm.uiState.first()
        assertEquals(AssistantStatus.INACTIVE, state.status)
        assertTrue(state.backendOffline)
        assertEquals("Connection timed out.", state.noticeBanner)
        assertEquals("I can't reach the server right now.", tts.lastSpoken)
    }

    @Test
    fun testConnection_validationErrorCountsAsAuthOk() = runTest {
        val store = FakeConfigStore(BackendConfig(authToken = "test-token"))
        val client = FakeBackendClient(
            probeResult = BackendResult.ValidationError("Missing message"),
        )
        val vm = HomeViewModel(backendConfigStore = store, backendClient = client)

        vm.onTestConnectionClick()
        runCurrent()

        assertEquals("Connected (Auth OK)", vm.uiState.first().backendStatusLabel)
        assertFalse(vm.uiState.first().backendOffline)
    }

    @Test
    fun previewState_isBlockedWhenNotDebugBuild() = runTest {
        val releaseVm = HomeViewModel(isDebugBuild = false)
        releaseVm.applyPreviewState(AssistantStatus.LISTENING)
        assertEquals(AssistantStatus.INACTIVE, releaseVm.uiState.first().status)
    }

    @Test
    fun historyRepository_persistsAndClearsEntries() = runTest {
        val repo = FakeHistoryRepository()
        val store = FakeConfigStore(BackendConfig(authToken = "test-token"))
        val client = FakeBackendClient(
            commandResult = BackendResult.Success("- Buy milk — 2026-12-24 09:00", "jarvis-android"),
        )
        val vm = HomeViewModel(
            backendConfigStore = store,
            backendClient = client,
            historyRepository = repo,
        )
        runCurrent()

        vm.onTextCommandSubmitted("Tasks?")
        runCurrent()
        assertEquals(1, vm.uiState.first().history.size)

        vm.clearHistory()
        runCurrent()
        assertTrue(vm.uiState.first().history.isEmpty())
    }
}

private class FakeHistoryRepository : HistoryRepository {
    private val items = MutableStateFlow<List<HistoryItem>>(emptyList())
    private var nextId = 1
    override fun observeHistory(): Flow<List<HistoryItem>> = items
    override suspend fun addEntry(
        timestamp: String,
        userQuery: String,
        assistantReply: String,
        sourceTag: String?,
        createdAtMs: Long,
    ) {
        val entry = HistoryItem(
            id = "fake-${nextId++}",
            dayGroup = "TODAY",
            timestamp = timestamp,
            userQuery = userQuery,
            assistantReply = assistantReply,
            sourceTag = sourceTag,
        )
        items.value = listOf(entry) + items.value
    }
    override suspend fun clearAll() {
        items.value = emptyList()
    }
}

private class FakeConfigStore(var config: BackendConfig) : BackendConfigStore {
    override fun load(): BackendConfig = config
    override fun save(config: BackendConfig) { this.config = config }
}

private class FakeBackendClient(
    private val commandResult: BackendResult = BackendResult.Success("ok", "jarvis-android"),
    private val probeResult: BackendResult = BackendResult.ValidationError("ok"),
) : JarvisBackendClient {
    override suspend fun sendCommand(config: BackendConfig, message: String): BackendResult = commandResult
    override suspend fun testConnection(config: BackendConfig): BackendResult = probeResult
}

private class FakeSttEngine : SpeechToTextEngine {
    override val displayName: String = "Fake STT"
    override val isAvailable: Boolean = true
    private var cb: ((SpeechToTextEvent) -> Unit)? = null
    override fun startListening(onEvent: (SpeechToTextEvent) -> Unit) { cb = onEvent }
    fun emit(event: SpeechToTextEvent) { cb?.invoke(event) }
    override fun stopListening() = Unit
    override fun cancel() { cb = null }
    override fun destroy() { cb = null }
}

private class FakeTtsEngine(ready: Boolean) : TextToSpeechEngine {
    override val displayName: String = "Fake TTS"
    override val isReady: StateFlow<Boolean> = MutableStateFlow(ready)
    private val speakingFlow = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = speakingFlow
    override val availableVoices: StateFlow<List<TtsVoiceOption>> = MutableStateFlow(emptyList())
    var lastSpoken: String = ""
    private var onDoneCallback: (() -> Unit)? = null
    override fun speak(text: String, onDone: () -> Unit) {
        lastSpoken = text
        speakingFlow.value = true
        onDoneCallback = onDone
    }
    override fun selectVoice(voiceId: String) = Unit
    override fun previewVoice(voiceId: String) = Unit
    fun completeSpeech() {
        speakingFlow.value = false
        val done = onDoneCallback
        onDoneCallback = null
        done?.invoke()
    }
    override fun stop() {
        speakingFlow.value = false
        onDoneCallback = null
    }
    override fun shutdown() = stop()
}
