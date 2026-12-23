package com.jarvis.assistant.voice.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmotionTunerTest {

    @Test
    fun selectsConcernedForOverdueOrErrors() {
        val overdue = EmotionTuner.tuneFor("You have an overdue bill payment, sir.")
        assertEquals("concerned", overdue.emotion)
        assertTrue(overdue.speed < 0.96f)

        val offline = EmotionTuner.tuneFor("I can't reach the server right now.")
        assertEquals("concerned", offline.emotion)
    }

    @Test
    fun selectsWarmForGreetings() {
        val greeting = EmotionTuner.tuneFor("Good evening, sir.")
        assertEquals("warm", greeting.emotion)
    }

    @Test
    fun selectsCalmForCompletedAndDefault() {
        assertEquals("calm", EmotionTuner.tuneFor("Task marked completed, sir.").emotion)
        assertEquals("calm", EmotionTuner.tuneFor("Your balance is 500 rupees, sir.").emotion)
    }

    @Test
    fun selectsCuriousForQuestions() {
        assertEquals("curious", EmotionTuner.tuneFor("Which task should I remove, sir?").emotion)
    }
}
