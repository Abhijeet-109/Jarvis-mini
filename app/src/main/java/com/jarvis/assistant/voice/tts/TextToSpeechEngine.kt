package com.jarvis.assistant.voice.tts

import kotlinx.coroutines.flow.StateFlow

/**
 * Abstraction for voice synthesis so Android built-in TTS can later be
 * swapped for Piper (via sherpa-onnx) without touching UI or ViewModel code.
 */
interface TextToSpeechEngine {
    val displayName: String
    val isReady: StateFlow<Boolean>
    val isSpeaking: StateFlow<Boolean>

    fun speak(text: String, onDone: () -> Unit = {})
    fun stop()
    fun shutdown()
}
