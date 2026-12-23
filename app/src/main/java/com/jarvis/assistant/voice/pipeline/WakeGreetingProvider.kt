package com.jarvis.assistant.voice.pipeline

import java.time.LocalTime
import java.util.concurrent.atomic.AtomicInteger

/**
 * Provides brief, calm British wake greetings that vary naturally by time of day.
 */
object WakeGreetingProvider {

    private val counter = AtomicInteger(0)

    private val morningGreetings = listOf(
        "Good morning, sir.",
        "At your service, sir.",
    )
    private val afternoonGreetings = listOf(
        "Good afternoon, sir.",
        "At your service, sir.",
    )
    private val eveningGreetings = listOf(
        "Good evening, sir.",
        "At your service, sir.",
    )
    private val nightGreetings = listOf(
        "At your service, sir.",
        "Yes, sir?",
    )

    fun nextGreeting(now: LocalTime = LocalTime.now()): String {
        val pool = when (now.hour) {
            in 5..11 -> morningGreetings
            in 12..16 -> afternoonGreetings
            in 17..21 -> eveningGreetings
            else -> nightGreetings
        }
        val index = Math.floorMod(counter.getAndIncrement(), pool.size)
        return pool[index]
    }
}
