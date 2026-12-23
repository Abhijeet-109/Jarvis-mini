package com.jarvis.assistant.voice.tts

import kotlinx.coroutines.flow.StateFlow

data class TtsVoiceOption(
    val id: String,
    val label: String,
    val localeTag: String,
    val isHighQuality: Boolean,
    val isSelected: Boolean,
)

/**
 * Abstraction for voice synthesis so Android built-in TTS can later be
 * swapped for Piper (via sherpa-onnx) without touching UI or ViewModel code.
 */
interface TextToSpeechEngine {
    val displayName: String
    val isReady: StateFlow<Boolean>
    val isSpeaking: StateFlow<Boolean>
    val availableVoices: StateFlow<List<TtsVoiceOption>>

    fun speak(text: String, onDone: () -> Unit = {})
    fun selectVoice(voiceId: String)
    fun previewVoice(voiceId: String)
    fun stop()
    fun shutdown()
}
