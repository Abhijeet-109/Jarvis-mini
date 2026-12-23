package com.jarvis.assistant.core.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

sealed interface ReplySegment {
    data class PlainText(val text: String) : ReplySegment

    data class TaskRow(
        val title: String,
        val scheduleLabel: String,
        val isOverdue: Boolean,
        val rawDateTime: String,
    ) : ReplySegment
}

/**
 * Parses lines shaped like "- title — yyyy-MM-dd HH:mm" (optionally followed by ", sir." or ".")
 * into structured [ReplySegment.TaskRow] items while preserving all other text as [ReplySegment.PlainText].
 */
object TaskLineParser {

    // Tolerates leading bullet (-, *, •), dash separator (—, –, -), and optional trailing ", sir." / punctuation.
    private val TASK_LINE_REGEX = Regex(
        """^\s*[-*•]\s+(.+?)\s+[—–-]\s+(\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2})(?:\s*[,.;]?\s*(?:sir)?)?[.!]?\s*$""",
        RegexOption.IGNORE_CASE,
    )

    private val INPUT_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
    private val TIME_FORMAT = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
    private val DATE_FORMAT = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    fun parse(
        rawReply: String,
        now: LocalDateTime = LocalDateTime.now(),
    ): List<ReplySegment> {
        if (rawReply.isBlank()) return emptyList()

        val lines = rawReply.split('\n')
        val segments = mutableListOf<ReplySegment>()
        val plainBuffer = mutableListOf<String>()

        fun flushPlain() {
            if (plainBuffer.isNotEmpty()) {
                val joined = plainBuffer.joinToString("\n").trim()
                if (joined.isNotEmpty()) {
                    segments.add(ReplySegment.PlainText(joined))
                }
                plainBuffer.clear()
            }
        }

        for (line in lines) {
            val match = TASK_LINE_REGEX.matchEntire(line)
            if (match != null) {
                val title = match.groupValues[1].trim()
                val rawDateTime = match.groupValues[2].trim().replace(Regex("""\s+"""), " ")
                val parsed = runCatching { LocalDateTime.parse(rawDateTime, INPUT_FORMAT) }.getOrNull()
                if (parsed != null && title.isNotEmpty()) {
                    flushPlain()
                    segments.add(
                        ReplySegment.TaskRow(
                            title = title,
                            scheduleLabel = formatScheduleLabel(parsed, now.toLocalDate()),
                            isOverdue = parsed.isBefore(now),
                            rawDateTime = rawDateTime,
                        ),
                    )
                    continue
                }
            }
            plainBuffer.add(line)
        }
        flushPlain()

        return segments
    }

    fun formatScheduleLabel(due: LocalDateTime, today: LocalDate): String {
        val timeText = due.format(TIME_FORMAT).uppercase(Locale.US)
        val dayPrefix = when (due.toLocalDate()) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            else -> due.format(DATE_FORMAT)
        }
        return "$dayPrefix · $timeText"
    }
}
