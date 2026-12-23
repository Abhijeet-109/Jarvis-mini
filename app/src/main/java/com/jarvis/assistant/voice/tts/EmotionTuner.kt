package com.jarvis.assistant.voice.tts

import java.util.Locale

/**
 * Context-aware delivery hints sent via Cartesia `generation_config.emotion` + `speed`.
 * Uses Cartesia Sonic-3's well-trained emotion labels while keeping the same speaker voice ID.
 */
data class VoiceDelivery(
    val emotion: String,
    val speed: Float,
)

object EmotionTuner {

    fun tuneFor(text: String): VoiceDelivery {
        val lower = text.lowercase(Locale.ROOT)
        return when {
            lower.contains("overdue") ||
                lower.contains("failed") ||
                lower.contains("can't reach") ||
                lower.contains("unable to") ||
                lower.contains("error") -> VoiceDelivery(emotion = "sympathetic", speed = 0.93f)

            lower.startsWith("good morning") ||
                lower.startsWith("good afternoon") ||
                lower.startsWith("good evening") ||
                lower.startsWith("at your service") -> VoiceDelivery(emotion = "content", speed = 0.96f)

            lower.contains("completed") ||
                lower.contains("marked") ||
                lower.contains("recorded") ||
                lower.contains("added") ||
                lower.contains("done") -> VoiceDelivery(emotion = "content", speed = 0.98f)

            lower.contains("did you complete") ||
                lower.contains("have you completed") ||
                text.trim().endsWith("?") -> VoiceDelivery(emotion = "curious", speed = 0.97f)

            else -> VoiceDelivery(emotion = "calm", speed = 0.96f)
        }
    }
}
