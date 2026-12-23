package com.jarvis.assistant.voice.tts

import java.util.Locale

/**
 * Subtle delivery hints for Cartesia Sonic TTS so Jarvis sounds like a calm,
 * composed British butler rather than a flat reader.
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
                lower.contains("error") -> VoiceDelivery(emotion = "concerned", speed = 0.94f)

            lower.startsWith("good morning") ||
                lower.startsWith("good afternoon") ||
                lower.startsWith("good evening") ||
                lower.startsWith("at your service") -> VoiceDelivery(emotion = "warm", speed = 0.95f)

            lower.contains("completed") ||
                lower.contains("marked") ||
                lower.contains("recorded") ||
                lower.contains("added") ||
                lower.contains("done") -> VoiceDelivery(emotion = "calm", speed = 0.98f)

            text.trim().endsWith("?") -> VoiceDelivery(emotion = "curious", speed = 0.97f)

            else -> VoiceDelivery(emotion = "calm", speed = 0.96f)
        }
    }
}
