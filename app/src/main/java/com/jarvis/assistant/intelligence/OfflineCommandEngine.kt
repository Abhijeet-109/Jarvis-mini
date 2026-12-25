package com.jarvis.assistant.intelligence

import com.jarvis.assistant.tools.LocalCommandRouter
import com.jarvis.assistant.tools.PhoneToolCommand
import java.util.Locale
import kotlin.math.sqrt

enum class OfflineIntent {
    TORCH_ON,
    TORCH_OFF,
    VOLUME_UP,
    VOLUME_DOWN,
    VOLUME_SET,
    VOLUME_ADJUST_BY,
    VOLUME_MUTE,
    BATTERY,
    MEDIA_PLAY_PAUSE,
    MEDIA_NEXT,
    MEDIA_PREV,
    OPEN_APP,
    CALL_CONTACT,
    SET_ALARM,
    SET_TIMER,
    NAVIGATE,
    FIND_PHONE,
    UNDO,
    MORNING_BRIEFING,
    SEND_TO_N8N,
    UNCERTAIN,
}

data class RoutingDecision(
    val intent: OfflineIntent,
    val confidence: Float,
    val commands: List<PhoneToolCommand> = emptyList(),
    val targetText: String = "",
    val route: RouteTarget,
    val clarifyQuestion: String? = null,
    val latencyMs: Long = 0L,
)

enum class RouteTarget {
    LOCAL_ACTION,
    ASK_CLARIFICATION,
    N8N_BACKEND,
}

data class ReversibleAction(
    val description: String,
    val undoCommand: PhoneToolCommand,
)

/**
 * J.A.R.V.I.S v4 Phase 3 Offline Intelligence Engine.
 *
 * Pipeline: normalize -> split chains -> task/negation hard gate -> rule slots
 * -> context resolution -> prototype vector similarity (cosine) -> confidence gate.
 *
 * Rules strictly own: on/off, up/down, numbers, percentages, and negation.
 * Uncertain calls are NEVER guessed.
 */
class OfflineCommandEngine(
    private val aliasResolver: (String) -> String? = { null },
) {
    private var lastSubject: LastSubject? = null
    private var lastVolumePercent: Int = 50
    private var lastContactCalled: String? = null
    private var undoStack: ArrayDeque<ReversibleAction> = ArrayDeque()

    enum class LastSubject { TORCH, VOLUME, CONTACT }

    fun recordExecuted(command: PhoneToolCommand, previousVolumePercent: Int? = null) {
        when (command) {
            is PhoneToolCommand.Torch -> {
                lastSubject = LastSubject.TORCH
                pushUndo(ReversibleAction("torch", PhoneToolCommand.Torch(!command.enabled)))
            }
            is PhoneToolCommand.VolumeSetPercent -> {
                lastSubject = LastSubject.VOLUME
                previousVolumePercent?.let {
                    pushUndo(ReversibleAction("volume", PhoneToolCommand.VolumeSetPercent(it)))
                }
                lastVolumePercent = command.percent
            }
            is PhoneToolCommand.VolumeAdjustBy -> {
                lastSubject = LastSubject.VOLUME
                pushUndo(ReversibleAction("volume", PhoneToolCommand.VolumeAdjustBy(-command.deltaPercent)))
            }
            PhoneToolCommand.VolumeUp -> {
                lastSubject = LastSubject.VOLUME
                pushUndo(ReversibleAction("volume", PhoneToolCommand.VolumeDown))
            }
            PhoneToolCommand.VolumeDown -> {
                lastSubject = LastSubject.VOLUME
                pushUndo(ReversibleAction("volume", PhoneToolCommand.VolumeUp))
            }
            PhoneToolCommand.VolumeMute -> {
                lastSubject = LastSubject.VOLUME
                pushUndo(ReversibleAction("mute", PhoneToolCommand.VolumeSetPercent(lastVolumePercent.coerceIn(10, 100))))
            }
            else -> Unit
        }
    }

    fun recordContactCall(name: String) {
        lastSubject = LastSubject.CONTACT
        lastContactCalled = name
    }

    private fun pushUndo(action: ReversibleAction) {
        if (undoStack.size >= 5) undoStack.removeFirst()
        undoStack.addLast(action)
    }

    fun process(rawUtterance: String): RoutingDecision {
        val t0 = System.nanoTime()
        val norm = normalize(rawUtterance)
        if (norm.isEmpty()) {
            return done(OfflineIntent.UNCERTAIN, 0f, RouteTarget.ASK_CLARIFICATION, t0, clarify = "Say that again, sir?")
        }

        // 1. Hard task/reminder/question/negation gate -> ALWAYS n8n (never execute a call or device toggle).
        if (isHardNegativeForLocal(norm)) {
            return done(OfflineIntent.SEND_TO_N8N, 1.0f, RouteTarget.N8N_BACKEND, t0, target = rawUtterance.trim())
        }

        // 2. Undo reversible action.
        if (norm in setOf("undo", "undo that", "revert that", "put it back", "change it back")) {
            val prev = undoStack.removeLastOrNull()
            return if (prev != null) {
                done(OfflineIntent.UNDO, 1.0f, RouteTarget.LOCAL_ACTION, t0, cmds = listOf(prev.undoCommand), target = prev.description)
            } else {
                done(OfflineIntent.UNCERTAIN, 0.9f, RouteTarget.ASK_CLARIFICATION, t0, clarify = "Nothing to undo, sir.")
            }
        }

        // 3. Morning briefing shortcut.
        if (norm in setOf("morning briefing", "give me my briefing", "daily briefing", "my briefing", "brief me")) {
            return done(OfflineIntent.MORNING_BRIEFING, 1.0f, RouteTarget.N8N_BACKEND, t0, target = "Give me a concise morning briefing with today's tasks, events, and weather.")
        }

        // 4. Context follow-ups ("make it 50", "turn it off", "call him again").
        resolveContext(norm)?.let { ctx ->
            return ctx.copy(latencyMs = elapsedMs(t0))
        }

        // 5. Command chains ("torch on and volume 40").
        if (norm.contains(" and ") || norm.contains(" then ")) {
            val parts = norm.split(Regex("""\s+(?:and|then)\s+"""))
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            if (parts.size in 2..3) {
                val resolved = parts.mapNotNull { LocalCommandRouter.route(it) }
                if (resolved.size == parts.size) {
                    return done(OfflineIntent.OPEN_APP, 0.98f, RouteTarget.LOCAL_ACTION, t0, cmds = resolved, target = norm)
                }
            }
        }

        // 6. Direct high-precision rule router (torch, volume, battery, media, open app).
        LocalCommandRouter.route(norm)?.let { cmd ->
            val intent = when (cmd) {
                is PhoneToolCommand.Torch -> if (cmd.enabled) OfflineIntent.TORCH_ON else OfflineIntent.TORCH_OFF
                PhoneToolCommand.VolumeUp -> OfflineIntent.VOLUME_UP
                PhoneToolCommand.VolumeDown -> OfflineIntent.VOLUME_DOWN
                is PhoneToolCommand.VolumeSetPercent -> OfflineIntent.VOLUME_SET
                is PhoneToolCommand.VolumeAdjustBy -> OfflineIntent.VOLUME_ADJUST_BY
                PhoneToolCommand.VolumeMute -> OfflineIntent.VOLUME_MUTE
                PhoneToolCommand.BatteryLevel -> OfflineIntent.BATTERY
                PhoneToolCommand.MediaPlayPause -> OfflineIntent.MEDIA_PLAY_PAUSE
                PhoneToolCommand.MediaNext -> OfflineIntent.MEDIA_NEXT
                PhoneToolCommand.MediaPrevious -> OfflineIntent.MEDIA_PREV
                is PhoneToolCommand.OpenApp -> OfflineIntent.OPEN_APP
            }
            return done(intent, 1.0f, RouteTarget.LOCAL_ACTION, t0, cmds = listOf(cmd))
        }

        // 7. Find my phone (must run BEFORE call/ring regex so "ring my phone" never dials).
        if (norm == "find my phone" || norm == "where is my phone" || norm == "ring my phone") {
            return done(OfflineIntent.FIND_PHONE, 0.98f, RouteTarget.LOCAL_ACTION, t0, target = norm)
        }

        // 8. Call contact rule (never guesses a missing name; strips possessives like "my mom").
        Regex("""^(?:call|phone|ring|dial)\s+(?:my\s+|the\s+|our\s+)?(.+)$""").matchEntire(norm)?.let { m ->
            val rawTarget = m.groupValues[1].trim()
            val resolvedName = aliasResolver(rawTarget) ?: rawTarget
            return if (resolvedName.length in 2..40) {
                done(OfflineIntent.CALL_CONTACT, 0.96f, RouteTarget.LOCAL_ACTION, t0, target = resolvedName)
            } else {
                done(OfflineIntent.UNCERTAIN, 0.4f, RouteTarget.ASK_CLARIFICATION, t0, clarify = "Who would you like me to call, sir?")
            }
        }

        // 9. Alarm / timer / navigation rules.
        if (norm.startsWith("set alarm") || norm.startsWith("set an alarm") || norm.startsWith("wake me at")) {
            return done(OfflineIntent.SET_ALARM, 0.95f, RouteTarget.LOCAL_ACTION, t0, target = norm)
        }
        if (norm.startsWith("set timer") || norm.startsWith("set a timer") || norm.startsWith("start a timer") || norm.startsWith("timer for")) {
            return done(OfflineIntent.SET_TIMER, 0.95f, RouteTarget.LOCAL_ACTION, t0, target = norm)
        }
        Regex("""^(?:navigate to|directions to|take me to|maps search|search maps for)\s+(.+)$""")
            .matchEntire(norm)?.let { m ->
                return done(OfflineIntent.NAVIGATE, 0.94f, RouteTarget.LOCAL_ACTION, t0, target = m.groupValues[1].trim())
            }
        if (norm == "take me home" || norm == "navigate home" || norm == "directions home") {
            return done(OfflineIntent.NAVIGATE, 0.98f, RouteTarget.LOCAL_ACTION, t0, target = "home")
        }

        // 9. Character n-gram cosine similarity classifier over precomputed intent prototypes.
        val (bestIntent, bestScore) = PrototypeClassifier.classify(norm)
        if (bestScore >= CONFIDENCE_THRESHOLD && bestIntent != OfflineIntent.CALL_CONTACT) {
            return when (bestIntent) {
                OfflineIntent.BATTERY -> done(bestIntent, bestScore, RouteTarget.LOCAL_ACTION, t0, cmds = listOf(PhoneToolCommand.BatteryLevel))
                OfflineIntent.FIND_PHONE -> done(bestIntent, bestScore, RouteTarget.LOCAL_ACTION, t0, target = norm)
                else -> done(OfflineIntent.SEND_TO_N8N, bestScore, RouteTarget.N8N_BACKEND, t0, target = rawUtterance.trim())
            }
        }

        // 10. Default: safely send natural language / knowledge / tasks to n8n.
        return done(OfflineIntent.SEND_TO_N8N, bestScore, RouteTarget.N8N_BACKEND, t0, target = rawUtterance.trim())
    }

    private fun resolveContext(norm: String): RoutingDecision? {
        // "make it 50" / "set it to 50"
        Regex("""^(?:make|set)\s+it\s+(?:to\s+)?(\d{1,3})\s*(?:%|percent)?$""").matchEntire(norm)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull()
            if (pct != null && pct in 0..100) {
                return RoutingDecision(
                    intent = OfflineIntent.VOLUME_SET,
                    confidence = 0.95f,
                    commands = listOf(PhoneToolCommand.VolumeSetPercent(pct)),
                    route = RouteTarget.LOCAL_ACTION,
                )
            }
        }
        // "turn it off" / "turn it on"
        if (norm == "turn it off" && lastSubject == LastSubject.TORCH) {
            return RoutingDecision(OfflineIntent.TORCH_OFF, 0.95f, listOf(PhoneToolCommand.Torch(false)), route = RouteTarget.LOCAL_ACTION)
        }
        if (norm == "turn it on" && lastSubject == LastSubject.TORCH) {
            return RoutingDecision(OfflineIntent.TORCH_ON, 0.95f, listOf(PhoneToolCommand.Torch(true)), route = RouteTarget.LOCAL_ACTION)
        }
        // "call him again" / "call her again" / "redial"
        if (norm in setOf("call him again", "call her again", "call them again", "redial")) {
            val last = lastContactCalled
            return if (last != null) {
                RoutingDecision(OfflineIntent.CALL_CONTACT, 0.95f, targetText = last, route = RouteTarget.LOCAL_ACTION)
            } else {
                RoutingDecision(OfflineIntent.UNCERTAIN, 0.4f, route = RouteTarget.ASK_CLARIFICATION, clarifyQuestion = "Who should I call again, sir?")
            }
        }
        return null
    }

    private fun isHardNegativeForLocal(norm: String): Boolean {
        if (norm.contains("remind") ||
            norm.contains("add task") ||
            norm.contains("add a task") ||
            norm.contains("create task") ||
            norm.contains("schedule") ||
            norm.contains("tomorrow") ||
            norm.contains("don't ") ||
            norm.contains("do not ") ||
            norm.contains("should i ") ||
            norm.contains("how do i ") ||
            norm.contains("why ") ||
            norm.contains("spent") ||
            norm.contains("expense") ||
            norm.contains("weather") ||
            norm.contains("calendar")
        ) {
            return true
        }
        return false
    }

    private fun normalize(raw: String): String {
        var text = raw.lowercase(Locale.ROOT)
            .replace(Regex("""[^\w\s%']"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        for (prefix in listOf("jarvis ", "hey jarvis ", "ok jarvis ", "please ", "can you ", "could you ")) {
            if (text.startsWith(prefix)) text = text.removePrefix(prefix).trim()
        }
        for (suffix in listOf(" please", " jarvis", " sir", " for me")) {
            if (text.endsWith(suffix)) text = text.removeSuffix(suffix).trim()
        }
        return text
    }

    private fun elapsedMs(startNs: Long): Long = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(0L)

    private fun done(
        intent: OfflineIntent,
        confidence: Float,
        route: RouteTarget,
        startNs: Long,
        cmds: List<PhoneToolCommand> = emptyList(),
        target: String = "",
        clarify: String? = null,
    ) = RoutingDecision(
        intent = intent,
        confidence = confidence,
        commands = cmds,
        targetText = target,
        route = route,
        clarifyQuestion = clarify,
        latencyMs = elapsedMs(startNs),
    )

    companion object {
        const val CONFIDENCE_THRESHOLD = 0.72f
    }
}

/**
 * Lightweight, zero-dependency character-trigram cosine similarity classifier
 * (zero ONNX Runtime conflict with sherpa-onnx static-link AAR).
 */
object PrototypeClassifier {
    private val prototypes: List<Pair<OfflineIntent, List<String>>> = listOf(
        OfflineIntent.BATTERY to listOf("battery level", "charge left", "power remaining", "phone battery"),
        OfflineIntent.FIND_PHONE to listOf("find my phone", "locate phone", "where is phone", "ring phone"),
        OfflineIntent.SEND_TO_N8N to listOf("what is weather", "how much spent", "pending tasks", "who is prime minister"),
    )

    private val vectors: List<Pair<OfflineIntent, Map<String, Float>>> by lazy {
        prototypes.flatMap { (intent, phrases) ->
            phrases.map { intent to toVector(it) }
        }
    }

    fun classify(text: String): Pair<OfflineIntent, Float> {
        val v = toVector(text)
        var bestIntent = OfflineIntent.SEND_TO_N8N
        var bestScore = 0f
        for ((intent, proto) in vectors) {
            val sim = cosine(v, proto)
            if (sim > bestScore) {
                bestScore = sim
                bestIntent = intent
            }
        }
        return bestIntent to bestScore
    }

    private fun toVector(text: String): Map<String, Float> {
        val padded = " $text "
        val counts = mutableMapOf<String, Float>()
        for (i in 0..(padded.length - 3)) {
            val tri = padded.substring(i, i + 3)
            counts[tri] = (counts[tri] ?: 0f) + 1f
        }
        val norm = sqrt(counts.values.sumOf { (it * it).toDouble() }).toFloat().coerceAtLeast(1e-6f)
        return counts.mapValues { it.value / norm }
    }

    private fun cosine(a: Map<String, Float>, b: Map<String, Float>): Float {
        var dot = 0f
        for ((k, va) in a) {
            val vb = b[k] ?: continue
            dot += va * vb
        }
        return dot
    }
}
