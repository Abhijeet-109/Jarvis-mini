package com.jarvis.assistant.di

import android.content.Context
import com.jarvis.assistant.core.model.AssistantState
import com.jarvis.assistant.data.local.BackendConfig
import com.jarvis.assistant.data.local.BackendConfigStore
import com.jarvis.assistant.data.local.KeystoreBackendConfigStore
import com.jarvis.assistant.data.remote.HttpJarvisBackendClient
import com.jarvis.assistant.data.remote.JarvisBackendClient
import com.jarvis.assistant.voice.stt.AndroidSpeechToTextEngine
import com.jarvis.assistant.voice.stt.SpeechToTextEngine
import com.jarvis.assistant.voice.tts.AndroidTextToSpeechEngine
import com.jarvis.assistant.voice.tts.TextToSpeechEngine

/**
 * Manual dependency container for the app.
 *
 * Holds Phase 3 swappable voice engines and Phase 5 encrypted config + n8n client.
 */
class AppContainer(
    context: Context? = null,
    val isDebugBuild: Boolean = false,
    val speechToTextEngine: SpeechToTextEngine? = context?.let { AndroidSpeechToTextEngine(it) },
    val textToSpeechEngine: TextToSpeechEngine? = context?.let { AndroidTextToSpeechEngine(it) },
    val backendConfigStore: BackendConfigStore? = context?.let { KeystoreBackendConfigStore(it) },
    val backendClient: JarvisBackendClient? = HttpJarvisBackendClient(),
) {
    private val initialConfig: BackendConfig = backendConfigStore?.load() ?: BackendConfig()

    val initialAssistantState: AssistantState = AssistantState(
        sttConfigured = speechToTextEngine?.isAvailable == true,
        sttEngineLabel = speechToTextEngine?.displayName ?: "Not configured",
        ttsEngineLabel = textToSpeechEngine?.displayName ?: "Not configured",
        backendEndpointUrl = initialConfig.endpointUrl,
        backendHeaderName = initialConfig.headerName,
        backendTokenSet = initialConfig.authToken.isNotBlank(),
        backendConfigured = initialConfig.isConfigured,
        backendStatusLabel = if (initialConfig.isConfigured) "Ready" else "Token unset",
    )

    fun release() {
        speechToTextEngine?.destroy()
        textToSpeechEngine?.shutdown()
    }
}
