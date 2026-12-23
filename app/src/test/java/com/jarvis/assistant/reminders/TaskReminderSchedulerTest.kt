package com.jarvis.assistant.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class TaskReminderSchedulerTest {

    private val zone = ZoneId.of("Asia/Kolkata")
    private val now = LocalDateTime.of(2026, 12, 23, 14, 0)

    @Test
    fun schedules15MinHeadsUpAndDueCheckInForFutureTask() {
        val reply = """
            Added, sir:
            - Buy milk — 2026-12-23 18:00
        """.trimIndent()

        val plans = TaskReminderPlanner.computePlans(reply, now = now, zoneId = zone)
        assertEquals(2, plans.size)

        val headsUp = plans.first { it.kind == ReminderKind.HEADS_UP_15_MIN }
        val due = plans.first { it.kind == ReminderKind.DUE_CHECK_IN }
        assertEquals("Buy milk", headsUp.title)
        assertEquals(
            due.triggerAtMillis - 15 * 60_000L,
            headsUp.triggerAtMillis,
        )
    }

    @Test
    fun skipsHeadsUpWhenTaskIsLessThan15MinAway() {
        val reply = "- Quick stretch — 2026-12-23 14:10"
        val plans = TaskReminderPlanner.computePlans(reply, now = now, zoneId = zone)

        assertEquals(1, plans.size)
        assertEquals(ReminderKind.DUE_CHECK_IN, plans.first().kind)
    }

    @Test
    fun skipsPastTasksCompletely() {
        val reply = "- Old task — 2026-12-23 09:00"
        val plans = TaskReminderPlanner.computePlans(reply, now = now, zoneId = zone)
        assertTrue(plans.isEmpty())
    }
}
