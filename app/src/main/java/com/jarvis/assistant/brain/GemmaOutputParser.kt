package com.jarvis.assistant.brain

import java.util.Locale

data class ParsedModelOutput(
    val actions: List<ToolCall>,
    val reply: String,
    val rawLine: String,
) {
    val isIgnore: Boolean get() = actions.size == 1 && actions.first().tool == "ignore"
    val isChat: Boolean get() = actions.size == 1 && actions.first().tool == "chat"
    val isAsk: Boolean get() = actions.size == 1 && actions.first().tool == "ask"
}

/**
 * Deterministic parser + post-processor for Gemma 4 `actions | reply` outputs.
 *
 * Handles:
 * - Both `|` and fallback ` - ` separators observed on Realme 7 device logs
 * - Bare action/mode lines (`chat`, `find_phone`, `set_brightness(100)`)
 * - 6 verified normalization rules recovering real-world accuracy with zero GPU cost:
 *   1) `record_screen(start)` -> `record_screen(on)`
 *   2) `record_screen(stop)` -> `record_screen(off)`
 *   3) `jarvis_protocol(X)` -> `run_protocol(X)` (`lock` -> `lockdown`)
 *   4) `call_contact(..., false, ...)` + `"on speaker"`/`"speakerphone"` in cmd/reply -> `true`
 *   5) `call_contact(..., ...)` (< 3 args) + `"whatsapp"` in cmd/reply -> append `whatsapp`
 *   6) `alarm_action(set, h:mm AM/PM)` -> 24-hour `HH:MM`
 */
object GemmaOutputParser {
    private val time12hRegex = Regex("""^(\d{1,2}):(\d{2})\s*(am|pm)$""", RegexOption.IGNORE_CASE)
    private val callActionRegex = Regex("""^([a-z][a-z0-9_]*)\((.*)\)$""", RegexOption.IGNORE_CASE)
    private val protocolAliases = mapOf(
        "lock" to "lockdown",
        "goodnight" to "good_night",
        "goodmorning" to "good_morning",
        "batterypanic" to "battery_panic",
        "devmode" to "dev_mode",
        "houseparty" to "house_party",
    )

    fun parse(rawModelText: String, userCommand: String = ""): ParsedModelOutput {
        val cleaned = rawModelText
            .replace(Regex("""<think>.*?</think>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE)), "")
            .trim()
        val firstLine = cleaned.lineSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }
            .orEmpty()
        if (firstLine.isEmpty()) {
            return ParsedModelOutput(emptyList(), "", "")
        }

        val (rawActionsPart, rawReply) = splitActionAndReply(firstLine)
        val reply = rawReply.trim().trimStart('|').trim()
        val rawCalls = rawActionsPart
            .split(";")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { parseSingleCall(it, userCommand, reply) }

        return ParsedModelOutput(
            actions = rawCalls,
            reply = if (rawCalls.size == 1 && rawCalls.first().tool == "ignore") "" else reply,
            rawLine = firstLine,
        )
    }

    private fun splitActionAndReply(line: String): Pair<String, String> {
        val pipeIdx = line.indexOf('|')
        if (pipeIdx >= 0) {
            return line.substring(0, pipeIdx).trim() to line.substring(pipeIdx + 1).trim()
        }
        // Real-device catch: Gemma occasionally emits " - " instead of " | " on long sessions.
        val dashIdx = line.indexOf(" - ")
        if (dashIdx > 0) {
            return line.substring(0, dashIdx).trim() to line.substring(dashIdx + 3).trim()
        }
        return line.trim() to ""
    }

    private fun parseSingleCall(rawExpr: String, userCommand: String, reply: String): ToolCall {
        val match = callActionRegex.matchEntire(rawExpr)
        var toolName = (match?.groupValues?.get(1) ?: rawExpr).trim().lowercase(Locale.ROOT)
        val rawArgs = match?.groupValues?.get(2)?.trim().orEmpty()
        val argsList = if (rawArgs.isEmpty()) {
            mutableListOf()
        } else {
            rawArgs.split(",").map { it.trim() }.toMutableList()
        }

        // Rule 3: jarvis_protocol(X) -> run_protocol(X) + alias mapping (e.g., lock -> lockdown)
        if (toolName == "jarvis_protocol") {
            toolName = "run_protocol"
        }
        if (toolName == "run_protocol" && argsList.isNotEmpty()) {
            val key = argsList[0].lowercase(Locale.ROOT)
            argsList[0] = protocolAliases[key] ?: key
        }

        // Rules 1 & 2: record_screen(start/stop) -> record_screen(on/off)
        if (toolName == "record_screen" && argsList.isNotEmpty()) {
            argsList[0] = when (argsList[0].lowercase(Locale.ROOT)) {
                "start" -> "on"
                "stop" -> "off"
                else -> argsList[0].lowercase(Locale.ROOT)
            }
        }

        val combinedCtx = "$userCommand $reply".lowercase(Locale.ROOT)

        // Rule 4 & 5: call_contact speaker & WhatsApp keyword sync
        if (toolName == "call_contact" && argsList.isNotEmpty()) {
            val wantsSpeaker = "on speaker" in combinedCtx || "speakerphone" in combinedCtx
            val wantsWhatsapp = "whatsapp" in combinedCtx
            if (argsList.size >= 2 && wantsSpeaker && argsList[1].equals("false", ignoreCase = true)) {
                argsList[1] = "true"
            } else if (argsList.size == 1 && wantsSpeaker) {
                argsList.add("true")
            }
            if (argsList.size < 3 && wantsWhatsapp) {
                if (argsList.size == 1) argsList.add("false")
                argsList.add("whatsapp")
            }
        }

        // Rule 6: alarm_action(set, 3:15 PM) -> alarm_action(set, 15:15)
        if (toolName == "alarm_action" && argsList.size >= 2) {
            argsList[1] = normalize12hTo24h(argsList[1])
        }

        val argMap = buildArgMap(toolName, argsList)
        return ToolCall(
            tool = toolName,
            args = argMap,
            confidence = 1.0f,
            resolverId = "gemma4_ep3_surgical",
        )
    }

    private fun normalize12hTo24h(value: String): String {
        val m = time12hRegex.matchEntire(value.trim()) ?: return value
        var hour = m.groupValues[1].toIntOrNull() ?: return value
        val minute = m.groupValues[2].toIntOrNull() ?: return value
        val ampm = m.groupValues[3].lowercase(Locale.ROOT)
        if (hour !in 1..12 || minute !in 0..59) return value
        hour = when {
            ampm == "am" && hour == 12 -> 0
            ampm == "pm" && hour != 12 -> hour + 12
            else -> hour
        }
        return "%02d:%02d".format(Locale.ROOT, hour, minute)
    }

    private fun buildArgMap(tool: String, args: List<String>): Map<String, Any?> {
        if (args.isEmpty()) return emptyMap()
        return when (tool) {
            "open_app", "close_app" -> mapOf("name" to args[0])
            "call_contact" -> buildMap {
                put("name", args[0])
                args.getOrNull(1)?.let { put("speaker", it.equals("true", ignoreCase = true)) }
                args.getOrNull(2)?.let { put("channel", it.lowercase(Locale.ROOT)) }
            }
            "record_screen", "torch", "set_dnd", "set_speaker", "set_auto_brightness" -> mapOf("state" to args[0])
            "run_protocol" -> mapOf("protocol" to args[0])
            "alarm_action", "timer_action" -> buildMap {
                put("action", args[0])
                args.getOrNull(1)?.let { put("value", it) }
            }
            else -> buildMap {
                args.forEachIndexed { idx, v -> put("arg$idx", v) }
            }
        }
    }
}
