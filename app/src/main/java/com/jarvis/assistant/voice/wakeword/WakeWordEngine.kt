package com.jarvis.assistant.voice.wakeword

/**
 * Events emitted by an offline wake-word engine.
 */
sealed interface WakeWordEvent {
    /**
     * Emitted after the microphone has been fully released so the pipeline
     * can safely play audio feedback and start [android.speech.SpeechRecognizer].
     *
     * @param keyword Recognized keyword display label (e.g. "JARVIS").
     * @param continuedSpeech True when speech energy stayed elevated immediately
     * after the wake word (e.g. "Jarvis, what's my schedule?" in one breath).
     */
    data class Detected(
        val keyword: String,
        val continuedSpeech: Boolean = false,
    ) : WakeWordEvent

    /** Throttled normalized microphone RMS level (0f..1f). */
    data class AudioLevel(val normalizedLevel: Float) : WakeWordEvent

    /** Non-fatal or fatal wake-word engine error. */
    data class Error(val message: String) : WakeWordEvent
}

/**
 * Maps a user-facing sensitivity slider (0f = strict .. 1f = sensitive)
 * onto sherpa-onnx KWS parameters.
 */
data class WakeSensitivityConfig(
    val sensitivity: Float,
    val keywordsScore: Float,
    val keywordsThreshold: Float,
) {
    companion object {
        const val DEFAULT_SENSITIVITY = 0.78f

        fun fromSlider(raw: Float): WakeSensitivityConfig {
            val s = raw.coerceIn(0f, 1f)
            // Higher boosting score & lower trigger threshold make all 4 wake phrases catch crisply.
            val score = (1.6f + s * 1.6f).coerceIn(1.6f, 3.2f)
            val threshold = (0.42f - s * 0.34f).coerceIn(0.08f, 0.42f)
            return WakeSensitivityConfig(
                sensitivity = s,
                keywordsScore = score,
                keywordsThreshold = threshold,
            )
        }
    }
}

/**
 * Swappable contract for offline wake-word detection.
 */
interface WakeWordEngine {
    val displayName: String
    val isAvailable: Boolean
    val isRunning: Boolean

    fun start(
        sensitivity: Float,
        keywordsSpec: String = WakePhraseTokenizer.DEFAULT_ENCODED_SPEC,
        onEvent: (WakeWordEvent) -> Unit,
    )

    /** Stops capture and releases the microphone synchronously before returning. */
    fun stop()

    fun updateSensitivity(sensitivity: Float)

    fun validatePhrase(phrase: String): WakePhraseResult = WakePhraseResult(
        displayPhrase = phrase,
        encodedLines = listOf(WakePhraseTokenizer.DEFAULT_ENCODED_SPEC),
    )

    fun release()
}
