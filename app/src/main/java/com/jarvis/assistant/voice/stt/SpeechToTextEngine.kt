package com.jarvis.assistant.voice.stt

/**
 * Events emitted by a [SpeechToTextEngine] implementation.
 *
 * Keeps the ViewModel completely decoupled from Android's SpeechRecognizer
 * so Whisper / sherpa-onnx can replace it in a later phase without UI changes.
 */
sealed interface SpeechToTextEvent {
    data object Ready : SpeechToTextEvent
    data class RmsChanged(val normalizedLevel: Float) : SpeechToTextEvent
    data class PartialResult(val text: String) : SpeechToTextEvent
    data class FinalResult(val text: String) : SpeechToTextEvent
    data class Error(val message: String, val isRecoverable: Boolean = true) : SpeechToTextEvent
}

interface SpeechToTextEngine {
    val displayName: String
    val isAvailable: Boolean

    fun startListening(onEvent: (SpeechToTextEvent) -> Unit)
    fun stopListening()
    fun cancel()
    fun destroy()
}
