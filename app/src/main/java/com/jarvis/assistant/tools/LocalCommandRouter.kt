package com.jarvis.assistant.tools

import java.util.Locale

/**
 * Strongly typed local device actions executed directly on Android without calling n8n.
 */
sealed interface PhoneToolCommand {
    data class Torch(val enabled: Boolean) : PhoneToolCommand
    data object VolumeUp : PhoneToolCommand
    data object VolumeDown : PhoneToolCommand
    data class VolumeSetPercent(val percent: Int) : PhoneToolCommand
    data class VolumeAdjustBy(val deltaPercent: Int) : PhoneToolCommand
    data object VolumeMute : PhoneToolCommand
    data class OpenApp(val appName: String) : PhoneToolCommand
    data object BatteryLevel : PhoneToolCommand
    data object MediaPlayPause : PhoneToolCommand
    data object MediaNext : PhoneToolCommand
    data object MediaPrevious : PhoneToolCommand
}

/**
 * Strict, high-precision local command router that runs BEFORE n8n.
 *
 * Safety rule: only unmistakable direct commands match locally. Anything containing
 * task/reminder/scheduling/question framing (e.g., "remind me to turn on the torch")
 * returns `null` so it flows cleanly to n8n.
 */
object LocalCommandRouter {

    private val bypassPrefixes = listOf(
        "remind me",
        "reminder",
        "schedule",
        "add a task",
        "add task",
        "create task",
        "create a task",
        "create event",
        "log ",
        "how do i",
        "how to",
        "what is",
        "what's ",
        "why ",
        "when ",
        "if ",
        "tell me about",
        "don't ",
        "do not ",
        "later ",
        "tomorrow ",
    )

    private val volumeSetRegex = Regex(
        """^(?:set|turn|put|raise|lower|increase|decrease|bring|take)?\s*(?:the\s+)?(?:volume|sound)\s*(?:up|down)?\s*(?:to|at)?\s*(\d{1,3})\s*(?:%|percent)?$""",
    )
    private val volumeAdjustByRegex = Regex(
        """^(?:turn|raise|lower|increase|decrease|bump|push|volume|sound)?\s*(?:the\s+)?(?:volume|sound)?\s*(up|down|louder|quieter)\s+by\s+(\d{1,3})\s*(?:%|percent)?$""",
    )
    private val openAppRegex = Regex(
        """^(?:open|launch|start)\s+(?:the\s+)?(.+?)(?:\s+app)?$""",
    )
    private val nonAppOpenTargets = setOf(
        "task", "tasks", "reminder", "reminders", "expense", "expenses",
        "calendar", "schedule", "event", "events", "email", "emails", "note", "notes",
        "list", "pending tasks", "my tasks", "my day", "my schedule",
    )

    fun route(rawUtterance: String): PhoneToolCommand? {
        var text = rawUtterance
            .lowercase(Locale.ROOT)
            .replace(Regex("""[^\w\s%]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (text.isEmpty()) return null

        // Strip polite leading wake/filler words.
        for (prefix in listOf("jarvis ", "hey jarvis ", "ok jarvis ", "please ", "can you ", "could you ")) {
            if (text.startsWith(prefix)) {
                text = text.removePrefix(prefix).trim()
            }
        }
        // Strip trailing "please" / "jarvis" / "sir".
        for (suffix in listOf(" please", " jarvis", " sir", " for me")) {
            if (text.endsWith(suffix)) {
                text = text.removeSuffix(suffix).trim()
            }
        }
        if (text.isEmpty()) return null

        // 0. Never intercept reminders, scheduling, or tasks.
        if (text.contains("remind") ||
            text.contains("tomorrow") ||
            text.contains("task") ||
            text.contains("schedule")
        ) {
            return null
        }

        // Exact battery queries ("what is my battery") must match even though they start with "what is".
        if (text in setOf(
                "battery", "battery level", "check battery", "check my battery",
                "how much battery", "what is my battery", "whats my battery",
                "what s my battery", "battery percentage", "battery status",
                "how much battery is left", "how much battery do i have", "how much charge",
            )
        ) {
            return PhoneToolCommand.BatteryLevel
        }

        // Never intercept other questions, scheduling, or negated sentences.
        if (bypassPrefixes.any { text.startsWith(it) }) {
            return null
        }

        // 1. Torch / Flashlight
        if (text in setOf(
                "turn on torch", "turn on the torch", "torch on", "enable torch",
                "turn on flashlight", "turn on the flashlight", "flashlight on", "enable flashlight",
                "switch on torch", "switch on the torch", "switch on flashlight", "switch on the flashlight",
                "light on", "turn on light", "turn on the light",
            )
        ) {
            return PhoneToolCommand.Torch(enabled = true)
        }
        if (text in setOf(
                "turn off torch", "turn off the torch", "torch off", "disable torch",
                "turn off flashlight", "turn off the flashlight", "flashlight off", "disable flashlight",
                "switch off torch", "switch off the torch", "switch off flashlight", "switch off the flashlight",
                "light off", "turn off light", "turn off the light",
            )
        ) {
            return PhoneToolCommand.Torch(enabled = false)
        }

        // 2. Volume
        if (text in setOf(
                "volume up", "increase volume", "increase the volume", "turn up volume",
                "turn up the volume", "raise volume", "raise the volume", "louder",
                "turn the volume up", "sound up",
            )
        ) {
            return PhoneToolCommand.VolumeUp
        }
        if (text in setOf(
                "volume down", "decrease volume", "decrease the volume", "turn down volume",
                "turn down the volume", "lower volume", "lower the volume", "quieter",
                "turn the volume down", "sound down",
            )
        ) {
            return PhoneToolCommand.VolumeDown
        }
        if (text in setOf("mute", "mute volume", "mute the volume", "mute sound", "silence", "mute media")) {
            return PhoneToolCommand.VolumeMute
        }
        volumeAdjustByRegex.matchEntire(text)?.let { match ->
            val dir = match.groupValues[1]
            val delta = match.groupValues[2].toIntOrNull()
            if (delta != null && delta in 1..100) {
                val signed = if (dir == "down" || dir == "quieter") -delta else delta
                return PhoneToolCommand.VolumeAdjustBy(signed)
            }
        }
        volumeSetRegex.matchEntire(text)?.let { match ->
            val pct = match.groupValues[1].toIntOrNull()
            if (pct != null && pct in 0..100) {
                return PhoneToolCommand.VolumeSetPercent(pct)
            }
        }

        // 3. Battery level
        if (text in setOf(
                "battery", "battery level", "check battery", "check my battery",
                "how much battery", "what is my battery", "whats my battery",
                "battery percentage", "battery status", "how much battery is left",
                "how much battery do i have", "how much charge",
            )
        ) {
            return PhoneToolCommand.BatteryLevel
        }

        // 4. Media controls
        if (text in setOf(
                "play", "pause", "play pause", "pause music", "play music",
                "resume music", "resume", "pause media", "play media", "stop music",
            )
        ) {
            return PhoneToolCommand.MediaPlayPause
        }
        if (text in setOf(
                "next", "next song", "next track", "skip", "skip song", "skip track", "skip this song",
            )
        ) {
            return PhoneToolCommand.MediaNext
        }
        if (text in setOf(
                "previous", "previous song", "previous track", "last song", "go back track",
            )
        ) {
            return PhoneToolCommand.MediaPrevious
        }

        // 5. Open installed app by spoken name (strictly avoid hijacking generic nouns / tasks).
        openAppRegex.matchEntire(text)?.let { match ->
            val target = match.groupValues[1].trim()
            if (target.length in 2..32 &&
                target !in nonAppOpenTargets &&
                target.split(' ').size <= 3
            ) {
                return PhoneToolCommand.OpenApp(target)
            }
        }

        return null
    }
}
