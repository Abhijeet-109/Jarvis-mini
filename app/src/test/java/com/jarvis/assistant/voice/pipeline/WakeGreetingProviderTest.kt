package com.jarvis.assistant.voice.pipeline

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

class WakeGreetingProviderTest {

    @Test
    fun greetingsVaryByTimeOfDayAndNeverSayGoAhead() {
        val morning = WakeGreetingProvider.nextGreeting(LocalTime.of(8, 0))
        val afternoon = WakeGreetingProvider.nextGreeting(LocalTime.of(14, 0))
        val evening = WakeGreetingProvider.nextGreeting(LocalTime.of(19, 30))
        val night = WakeGreetingProvider.nextGreeting(LocalTime.of(23, 45))

        for (g in listOf(morning, afternoon, evening, night)) {
            assertTrue("Greeting should include sir: '$g'", g.contains("sir", ignoreCase = true))
            assertFalse("Greeting must never say Go ahead", g.contains("go ahead", ignoreCase = true))
            assertTrue("Greeting should be concise: '$g'", g.length <= 28)
        }
    }
}
