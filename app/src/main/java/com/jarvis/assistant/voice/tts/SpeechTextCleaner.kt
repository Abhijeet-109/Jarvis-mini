package com.jarvis.assistant.voice.tts

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/**
 * Cleans assistant text strictly for spoken TTS output.
 * On-screen text stays completely unchanged.
 */
object SpeechTextCleaner {

    private val isoDateTimeRegex = Regex("""\b(\d{4}-\d{2}-\d{2})[ T](\d{2}:\d{2})\b""")
    private val isoDateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val markdownLinkRegex = Regex("""\[([^\]]+)\]\([^)]+\)""")
    private val headingRegex = Regex("""^\s{0,3}#{1,6}\s+""")
    private val bulletRegex = Regex("""^\s*(?:[-*+•]|\d+[.)])\s+""")
    private val horizontalRuleRegex = Regex("""^\s*[-*_]{3,}\s*$""")
    private val codeFenceRegex = Regex("""^```.*$""")
    private val boldItalicRegex = Regex("""(\*\*|__|~~|\*|_)""")
    private val endsWithPauseRegex = Regex("""[.!?:;]$""")
    private val whitespaceRegex = Regex("""[ \t]{2,}""")
    private val multiPeriodRegex = Regex("""\.{2,}""")
    private val jarvisAcronymRegex = Regex("""\bJ\s*\.\s*A\s*\.\s*R\s*\.\s*V\s*\.\s*I\s*\.\s*S\.?(?=\s|$|[,.!?':;])""", RegexOption.IGNORE_CASE)
    private val gpayRegex = Regex("""\bG\s*Pay\b""", RegexOption.IGNORE_CASE)

    /**
     * Converts markdown/list formatting and `yyyy-MM-dd HH:mm` timestamps
     * into natural, paused speech suitable for TTS playback.
     */
    fun cleanForSpeech(
        text: String,
        today: LocalDate = LocalDate.now(),
    ): String {
        val raw = text.trim()
        if (raw.isEmpty()) return ""

        val spokenLines = raw
            .lines()
            .mapNotNull { line -> cleanLine(line, today) }

        return spokenLines
            .joinToString(" ")
            .replace(whitespaceRegex, " ")
            .replace(multiPeriodRegex, ".")
            .trim()
    }

    private fun cleanLine(line: String, today: LocalDate): String? {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return null
        if (horizontalRuleRegex.matches(trimmed)) return null
        if (codeFenceRegex.matches(trimmed)) return null

        var out = trimmed
            .replace(headingRegex, "")
            .replace(bulletRegex, "")
            .replace(markdownLinkRegex, "$1")
            .replace("`", "")
            .replace(boldItalicRegex, "")
            .replace(jarvisAcronymRegex, "Jarvis")
            .replace(gpayRegex, "Google Pay")
            .replace(whitespaceRegex, " ")
            .trim()

        if (out.isEmpty()) return null

        out = isoDateTimeRegex.replace(out) { match ->
            formatTimestamp(
                dateStr = match.groupValues[1],
                timeStr = match.groupValues[2],
                today = today,
            ) ?: match.value
        }

        // Add natural pause between list items / separate lines.
        if (!endsWithPauseRegex.containsMatchIn(out)) {
            out += "."
        }
        return out
    }

    private fun formatTimestamp(
        dateStr: String,
        timeStr: String,
        today: LocalDate,
    ): String? = runCatching {
        val dateTime = LocalDateTime.parse("$dateStr $timeStr", isoDateTimeFormatter)
        val datePart = when (val date = dateTime.toLocalDate()) {
            today -> "today"
            today.plusDays(1) -> "tomorrow"
            today.minusDays(1) -> "yesterday"
            else -> {
                val month = date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH)
                "${date.dayOfMonth} $month"
            }
        }
        "$datePart at ${formatTime(dateTime.hour, dateTime.minute)}"
    }.getOrNull()

    private fun formatTime(hour24: Int, minute: Int): String {
        val period = if (hour24 < 12) "AM" else "PM"
        val hour12 = when {
            hour24 == 0 -> 12
            hour24 > 12 -> hour24 - 12
            else -> hour24
        }
        return if (minute == 0) {
            "$hour12 $period"
        } else {
            "$hour12:${minute.toString().padStart(2, '0')} $period"
        }
    }
}

/**
 * Pure voice-ranking helper shared by [AndroidTextToSpeechEngine] and unit tests.
 *
 * Explicitly prefers `en-GB` male voices over synthesis quality differences,
 * and avoids matching `"female"` when checking for `"male"`.
 */
object TtsVoiceRanker {

    private val maleWordRegex = Regex("""\bmale\b""")
    private val knownMaleTokens = listOf("rjs", "gbd", "gbb", "#male", "_male")
    private val knownFemaleTokens = listOf("female", "gba", "gbc", "fis", "#female", "_female")

    fun isFemaleVoiceName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return knownFemaleTokens.any { lower.contains(it) }
    }

    fun isMaleVoiceName(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        if (isFemaleVoiceName(lower)) return false
        return maleWordRegex.containsMatchIn(lower) ||
            knownMaleTokens.any { lower.contains(it) }
    }

    fun score(
        name: String,
        localeTag: String,
        quality: Int,
        isNetworkConnectionRequired: Boolean,
    ): Int {
        var score = 0
        val tag = localeTag.lowercase(Locale.ROOT)

        // Locale priority (large gap so en-GB beats quality differences of ~300).
        score += when {
            tag.startsWith("en-gb") -> 1000
            tag.startsWith("en-in") -> 300
            tag.startsWith("en-us") -> 250
            else -> 100
        }

        // Gender priority (large gap so male beats female/unknown regardless of quality).
        if (isMaleVoiceName(name)) {
            score += 600
        }

        // Slight preference for offline local voices when locale + gender tie.
        if (!isNetworkConnectionRequired) {
            score += 100
        }

        // Voice quality (typically 200..500) acts as tie-breaker below locale & gender.
        score += quality.coerceIn(0, 500)
        return score
    }
}
