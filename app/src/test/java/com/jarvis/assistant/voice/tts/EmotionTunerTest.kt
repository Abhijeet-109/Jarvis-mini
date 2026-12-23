package com.jarvis.assistant.voice.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmotionTunerTest {

    @Test
    fun selectsCalmConsistentVoiceWithSubtleSpeedShifts() {
        val overdue = EmotionTuner.tuneFor("You have an overdue bill payment, sir.")
        assertEquals("calm", overdue.emotion)
        assertTrue(overdue.speed < 0.96f)

        val greeting = EmotionTuner.tuneFor("Good evening, sir.")
        assertEquals("calm", greeting.emotion)
        assertTrue(greeting.speed <= 0.96f)

        val normal = EmotionTuner.tuneFor("Your balance is 500 rupees, sir.")
        assertEquals("calm", normal.emotion)
    }
}
