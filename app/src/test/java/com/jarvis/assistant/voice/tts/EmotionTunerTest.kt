package com.jarvis.assistant.voice.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmotionTunerTest {

    @Test
    fun selectsExpressiveCartesiaEmotionsPerContext() {
        val overdue = EmotionTuner.tuneFor("You have an overdue bill payment, sir.")
        assertEquals("sympathetic", overdue.emotion)
        assertTrue(overdue.speed < 0.96f)

        val greeting = EmotionTuner.tuneFor("Good evening, sir.")
        assertEquals("content", greeting.emotion)

        val done = EmotionTuner.tuneFor("Task marked completed, sir.")
        assertEquals("content", done.emotion)

        val checkIn = EmotionTuner.tuneFor("Did you complete buy milk, sir?")
        assertEquals("curious", checkIn.emotion)

        val normal = EmotionTuner.tuneFor("Your balance is 500 rupees, sir.")
        assertEquals("calm", normal.emotion)
    }
}
