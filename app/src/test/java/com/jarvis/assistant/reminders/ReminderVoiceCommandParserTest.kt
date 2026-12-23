package com.jarvis.assistant.reminders

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ReminderVoiceCommandParserTest {

    @Test
    fun parsesDoneCancelAndRescheduleCommands() {
        assertEquals(
            ReminderVoiceAction.MarkDone("drink water"),
            ReminderVoiceCommandParser.parse("mark as done jarvis", "drink water"),
        )
        assertEquals(
            ReminderVoiceAction.MarkDone("drink water"),
            ReminderVoiceCommandParser.parse("done jarvis", "drink water"),
        )
        assertEquals(
            ReminderVoiceAction.Cancel("drink water"),
            ReminderVoiceCommandParser.parse("cancel it", "drink water"),
        )
        assertEquals(
            ReminderVoiceAction.Reschedule("drink water", 10L),
            ReminderVoiceCommandParser.parse("reschedule it jarvis in 10 minutes", "drink water"),
        )
        assertEquals(
            ReminderVoiceAction.Reschedule("drink water", 120L),
            ReminderVoiceCommandParser.parse("remind me in 2 hours", "drink water"),
        )
        assertNull(ReminderVoiceCommandParser.parse("who is the prime minister", "drink water"))
    }

    @Test
    fun taskLineParserAcceptsTrailingSirPunctuation() {
        val now = LocalDateTime.of(2026, 12, 23, 22, 46)
        val segments = com.jarvis.assistant.core.model.TaskLineParser.parse(
            "- drink water — 2026-12-23 22:48, sir.",
            now,
        )
        assertEquals(1, segments.size)
        val row = segments[0] as com.jarvis.assistant.core.model.ReplySegment.TaskRow
        assertEquals("drink water", row.title)
        assertEquals("2026-12-23 22:48", row.rawDateTime)
        assertTrue(!row.isOverdue)
    }
}
