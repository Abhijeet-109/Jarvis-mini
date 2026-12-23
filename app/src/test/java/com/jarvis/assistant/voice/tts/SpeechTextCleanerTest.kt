package com.jarvis.assistant.voice.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SpeechTextCleanerTest {

    private val today = LocalDate.of(2026, 12, 23)

    @Test
    fun stripsMarkdownAndFormatting() {
        val raw = "## Summary\nHere is **important** *info* with `code` and a [link](https://example.com)."
        val cleaned = SpeechTextCleaner.cleanForSpeech(raw, today)

        assertEquals("Summary. Here is important info with code and a link.", cleaned)
    }

    @Test
    fun convertsListBulletsAndAddsSentencePauses() {
        val raw = """
            Pending tasks:
            - Buy milk
            * Pay electricity bill
            • Renew domain
            1. Call dentist
        """.trimIndent()

        val cleaned = SpeechTextCleaner.cleanForSpeech(raw, today)
        assertEquals(
            "Pending tasks: Buy milk. Pay electricity bill. Renew domain. Call dentist.",
            cleaned,
        )
    }

    @Test
    fun formatsTodayTomorrowYesterdayAndFullDatesNaturally() {
        assertEquals(
            "Meeting today at 9 AM.",
            SpeechTextCleaner.cleanForSpeech("Meeting 2026-12-23 09:00", today),
        )
        assertEquals(
            "Noon today at 12 PM and midnight today at 12 AM.",
            SpeechTextCleaner.cleanForSpeech("Noon 2026-12-23 12:00 and midnight 2026-12-23 00:00", today),
        )
        assertEquals(
            "Call tomorrow at 6:30 PM.",
            SpeechTextCleaner.cleanForSpeech("Call 2026-12-24 18:30", today),
        )
        assertEquals(
            "Lunch yesterday at 1:15 PM.",
            SpeechTextCleaner.cleanForSpeech("Lunch 2026-12-22 13:15", today),
        )
        assertEquals(
            "Flight 26 December at 10 AM.",
            SpeechTextCleaner.cleanForSpeech("Flight 2026-12-26 10:00", today),
        )
    }

    @Test
    fun cleansCombinedTaskReplyWithTimestamps() {
        val raw = """
            **Your pending tasks, sir:**
            - Buy groceries (2026-12-23 09:00)
            - Submit report (2026-12-24 10:00)
            - Dentist (2026-12-28 16:30)
        """.trimIndent()

        val cleaned = SpeechTextCleaner.cleanForSpeech(raw, today)
        assertEquals(
            "Your pending tasks, sir: Buy groceries (today at 9 AM). Submit report (tomorrow at 10 AM). Dentist (28 December at 4:30 PM).",
            cleaned,
        )
    }

    @Test
    fun dropsHorizontalRulesAndBlankLines() {
        val raw = "First item\n---\n\nSecond item"
        assertEquals("First item. Second item.", SpeechTextCleaner.cleanForSpeech(raw, today))
    }

    @Test
    fun voiceRanker_doesNotMatchFemaleAsMale() {
        assertFalse(TtsVoiceRanker.isMaleVoiceName("en-gb-female-high"))
        assertTrue(TtsVoiceRanker.isFemaleVoiceName("en-gb-female-high"))
        assertTrue(TtsVoiceRanker.isMaleVoiceName("en-gb-male-standard"))
        assertTrue(TtsVoiceRanker.isMaleVoiceName("en-gb-x-rjs-local"))
        assertFalse(TtsVoiceRanker.isMaleVoiceName("en-gb-x-gba-local"))
    }

    @Test
    fun voiceRanker_prefersEnGbMaleOverQualityDifferences() {
        val enGbMaleLow = TtsVoiceRanker.score(
            name = "en-gb-x-gbd-local",
            localeTag = "en-GB",
            quality = 200,
            isNetworkConnectionRequired = true,
        )
        val enGbFemaleHigh = TtsVoiceRanker.score(
            name = "en-gb-female-high",
            localeTag = "en-GB",
            quality = 500,
            isNetworkConnectionRequired = false,
        )
        val enUsMaleHigh = TtsVoiceRanker.score(
            name = "en-us-male-high",
            localeTag = "en-US",
            quality = 500,
            isNetworkConnectionRequired = false,
        )

        assertTrue(enGbMaleLow > enGbFemaleHigh)
        assertTrue(enGbMaleLow > enUsMaleHigh)
    }
}
