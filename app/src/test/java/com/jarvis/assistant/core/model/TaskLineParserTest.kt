package com.jarvis.assistant.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class TaskLineParserTest {

    private val now = LocalDateTime.of(2026, 12, 23, 14, 0)

    @Test
    fun parsesTodayTomorrowFutureAndOverdueTaskLines() {
        val reply = """
            Your pending tasks, sir:
            - Pay electricity bill — 2026-12-23 09:00
            - Buy groceries — 2026-12-23 18:30
            - Submit report — 2026-12-24 10:00
            - Dentist visit — 2026-12-28 00:05
        """.trimIndent()

        val segments = TaskLineParser.parse(reply, now)
        assertEquals(5, segments.size)

        val header = segments[0] as ReplySegment.PlainText
        assertEquals("Your pending tasks, sir:", header.text)

        val overdue = segments[1] as ReplySegment.TaskRow
        assertEquals("Pay electricity bill", overdue.title)
        assertEquals("Today · 9:00 AM", overdue.scheduleLabel)
        assertTrue(overdue.isOverdue)

        val todayLater = segments[2] as ReplySegment.TaskRow
        assertEquals("Buy groceries", todayLater.title)
        assertEquals("Today · 6:30 PM", todayLater.scheduleLabel)
        assertFalse(todayLater.isOverdue)

        val tomorrow = segments[3] as ReplySegment.TaskRow
        assertEquals("Submit report", tomorrow.title)
        assertEquals("Tomorrow · 10:00 AM", tomorrow.scheduleLabel)
        assertFalse(tomorrow.isOverdue)

        val future = segments[4] as ReplySegment.TaskRow
        assertEquals("Dentist visit", future.title)
        assertEquals("28 Dec · 12:05 AM", future.scheduleLabel)
        assertFalse(future.isOverdue)
    }

    @Test
    fun supportsBulletAndDashVariants() {
        val reply = """
            * Renew domain – 2026-12-24 12:00
            • Call mom - 2026-12-25 19:45
        """.trimIndent()

        val segments = TaskLineParser.parse(reply, now)
        assertEquals(2, segments.size)

        val first = segments[0] as ReplySegment.TaskRow
        assertEquals("Renew domain", first.title)
        assertEquals("Tomorrow · 12:00 PM", first.scheduleLabel)

        val second = segments[1] as ReplySegment.TaskRow
        assertEquals("Call mom", second.title)
        assertEquals("25 Dec · 7:45 PM", second.scheduleLabel)
    }

    @Test
    fun leavesPlainAndMalformedLinesAsPlainText() {
        val reply = """
            Just a normal sentence.
            - No date here
            - Invalid date — 2026-99-99 10:00
        """.trimIndent()

        val segments = TaskLineParser.parse(reply, now)
        assertEquals(1, segments.size)
        assertTrue(segments[0] is ReplySegment.PlainText)
        assertEquals(reply, (segments[0] as ReplySegment.PlainText).text)
    }

    @Test
    fun emptyReply_returnsEmptyList() {
        assertTrue(TaskLineParser.parse("   \n  ", now).isEmpty())
    }
}
