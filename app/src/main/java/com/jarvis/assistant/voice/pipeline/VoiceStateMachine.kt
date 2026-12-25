package com.jarvis.assistant.voice.pipeline

/**
 * Pure Kotlin states for the Jarvis voice pipeline.
 *
 * Strict mutual exclusion invariant:
 * - Wake-word detection runs ONLY in [IDLE_WAKE_LISTENING].
 * - [android.speech.SpeechRecognizer] runs ONLY in [LISTENING] and [FOLLOW_UP_LISTENING].
 * - [android.speech.tts.TextToSpeech] runs ONLY in [WAKE_DETECTED] (for brief ack) and [SPEAKING].
 * - Entering any state other than [IDLE_WAKE_LISTENING] always stops wake-word detection.
 */
enum class VoicePipelineState {
    INACTIVE,
    PERMISSION_REQUIRED,
    IDLE_WAKE_LISTENING,
    WAKE_DETECTED,
    LISTENING,
    PROCESSING,
    SPEAKING,
    FOLLOW_UP_LISTENING,
}

/**
 * Recognizes brief natural phrases that end a multi-turn conversation window
 * so Jarvis returns quietly to wake-word standby without calling the backend.
 */
object ConversationEndDetector {
    private val exitPhrases = setOf(
        "stop",
        "cancel",
        "done",
        "bye",
        "goodbye",
        "thanks",
        "thank you",
        "never mind",
        "nevermind",
        "that's all",
        "thats all",
        "that is all",
        "that'll be all",
        "that will be all",
        "nothing",
        "nothing else",
        "no thanks",
        "no thank you",
        "all good",
        "i'm good",
        "im good",
        "i'm done",
        "im done",
        "go to sleep",
        "sleep",
        "dismiss",
        "stand by",
        "standby",
    )

    private val leadingFillers = setOf(
        "ok", "okay", "alright", "all right", "well", "yeah", "yes", "no",
        "cool", "great", "fine", "thanks", "thank you", "jarvis", "hey jarvis",
    )
    private val trailingFillers = setOf(
        "jarvis", "thanks", "thank you", "sir", "for now", "please", "bye", "goodbye",
    )

    fun isExitPhrase(utterance: String): Boolean {
        var normalized = utterance
            .lowercase()
            .replace(Regex("""[^\w\s']"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (normalized.isEmpty()) return false
        if (normalized in exitPhrases) return true

        // Strip natural conversational lead-ins/outros (e.g. "ok that's all", "alright thanks jarvis").
        var changed = true
        while (changed && normalized.isNotEmpty()) {
            changed = false
            for (prefix in leadingFillers) {
                if (normalized.startsWith("$prefix ")) {
                    val rest = normalized.removePrefix("$prefix ").trim()
                    if (rest.isNotEmpty()) {
                        normalized = rest
                        changed = true
                        if (normalized in exitPhrases) return true
                    }
                }
            }
            for (suffix in trailingFillers) {
                if (normalized.endsWith(" $suffix")) {
                    val rest = normalized.removeSuffix(" $suffix").trim()
                    if (rest.isNotEmpty()) {
                        normalized = rest
                        changed = true
                        if (normalized in exitPhrases) return true
                    }
                }
            }
        }
        return normalized in exitPhrases
    }
}

sealed interface VoiceEvent {
    data class PermissionChanged(val granted: Boolean) : VoiceEvent
    data object EnableWakeWord : VoiceEvent
    data object DisableWakeWord : VoiceEvent
    data class WakeDetected(
        val keyword: String,
        val continuedSpeech: Boolean = false,
    ) : VoiceEvent
    data object ManualTapToSpeak : VoiceEvent
    data object StopListening : VoiceEvent
    data object WakeAckFinished : VoiceEvent
    data class TextCommandSubmitted(val text: String) : VoiceEvent
    data class SpeechFinal(val text: String) : VoiceEvent
    data class SpeechError(val message: String, val isTimeoutOrNoMatch: Boolean = false) : VoiceEvent
    data class BackendReply(val reply: String, val title: String, val tag: String) : VoiceEvent
    data class BackendError(val message: String, val offline: Boolean, val statusLabel: String) : VoiceEvent
    data object TtsFinished : VoiceEvent
    data object FollowUpTimeout : VoiceEvent
    data object Cancel : VoiceEvent
    data object PauseForBackground : VoiceEvent
}

sealed interface VoiceEffect {
    data object StartWakeWord : VoiceEffect
    data object StopWakeWord : VoiceEffect
    data class PlayChime(val shortMode: Boolean) : VoiceEffect
    data class SpeakWakeAck(val text: String = DEFAULT_WAKE_ACK) : VoiceEffect
    data class StartStt(val isFollowUp: Boolean) : VoiceEffect
    data object StopStt : VoiceEffect
    data object CancelStt : VoiceEffect
    data class SendToBackend(val text: String) : VoiceEffect
    data class SpeakReply(val text: String) : VoiceEffect
    data object StopTts : VoiceEffect
    data class StartFollowUpTimer(val durationMs: Long = FOLLOW_UP_WINDOW_MS) : VoiceEffect
    data object CancelFollowUpTimer : VoiceEffect
    data class EmitNotice(val message: String) : VoiceEffect
    data class RecordReply(
        val query: String,
        val reply: String,
        val title: String,
        val tag: String,
    ) : VoiceEffect

    companion object {
        const val DEFAULT_WAKE_ACK = "At your service, sir."
        const val FOLLOW_UP_WINDOW_MS = 12_000L
    }
}

data class VoiceTransition(
    val nextState: VoicePipelineState,
    val effects: List<VoiceEffect>,
)

/**
 * Deterministic finite state machine for the Jarvis multi-turn voice pipeline.
 */
class VoiceStateMachine(
    private val wakeAckProvider: () -> String = { WakeGreetingProvider.nextGreeting() },
) {

    fun reduce(
        current: VoicePipelineState,
        event: VoiceEvent,
        hasPermission: Boolean,
        wakeWordEnabled: Boolean,
        lastQuery: String = "",
    ): VoiceTransition {
        val restingState = restingState(hasPermission, wakeWordEnabled)

        return when (event) {
            is VoiceEvent.PermissionChanged -> {
                if (!event.granted) {
                    if (current == VoicePipelineState.INACTIVE || current == VoicePipelineState.PERMISSION_REQUIRED) {
                        VoiceTransition(VoicePipelineState.PERMISSION_REQUIRED, emptyList())
                    } else {
                        stopAllAndGo(VoicePipelineState.PERMISSION_REQUIRED)
                    }
                } else {
                    when (current) {
                        VoicePipelineState.PERMISSION_REQUIRED -> {
                            val next = restingState(hasPermission = true, wakeWordEnabled = wakeWordEnabled)
                            val effects = if (next == VoicePipelineState.IDLE_WAKE_LISTENING) {
                                listOf(VoiceEffect.StartWakeWord)
                            } else {
                                emptyList()
                            }
                            VoiceTransition(next, effects)
                        }
                        else -> VoiceTransition(current, emptyList())
                    }
                }
            }

            VoiceEvent.EnableWakeWord -> {
                if (!hasPermission) {
                    return stopAllAndGo(VoicePipelineState.PERMISSION_REQUIRED)
                }
                when (current) {
                    VoicePipelineState.INACTIVE,
                    VoicePipelineState.PERMISSION_REQUIRED,
                    -> VoiceTransition(
                        VoicePipelineState.IDLE_WAKE_LISTENING,
                        listOf(
                            VoiceEffect.CancelStt,
                            VoiceEffect.StopTts,
                            VoiceEffect.CancelFollowUpTimer,
                            VoiceEffect.StartWakeWord,
                        ),
                    )
                    else -> VoiceTransition(current, emptyList())
                }
            }

            VoiceEvent.DisableWakeWord -> {
                stopAllAndGo(VoicePipelineState.INACTIVE)
            }

            is VoiceEvent.WakeDetected -> {
                // Self-trigger guard: ignore wake events unless actively idle in wake-word mode.
                if (current != VoicePipelineState.IDLE_WAKE_LISTENING || !hasPermission) {
                    return VoiceTransition(current, emptyList())
                }
                if (event.continuedSpeech) {
                    // One-breath "Jarvis, <command>": release KWS immediately, short chime, straight to STT.
                    VoiceTransition(
                        VoicePipelineState.LISTENING,
                        listOf(
                            VoiceEffect.StopWakeWord,
                            VoiceEffect.CancelFollowUpTimer,
                            VoiceEffect.PlayChime(shortMode = true),
                            VoiceEffect.StartStt(isFollowUp = false),
                        ),
                    )
                } else {
                    // Standard wake flow: release KWS -> chime + cached butler greeting -> STT.
                    // One-breath "Jarvis, <command>" (continuedSpeech=true) still jumps straight to STT.
                    VoiceTransition(
                        VoicePipelineState.WAKE_DETECTED,
                        listOf(
                            VoiceEffect.StopWakeWord,
                            VoiceEffect.CancelFollowUpTimer,
                            VoiceEffect.PlayChime(shortMode = false),
                            VoiceEffect.SpeakWakeAck(wakeAckProvider()),
                        ),
                    )
                }
            }

            VoiceEvent.WakeAckFinished -> {
                if (current != VoicePipelineState.WAKE_DETECTED) {
                    return VoiceTransition(current, emptyList())
                }
                VoiceTransition(
                    VoicePipelineState.LISTENING,
                    listOf(
                        VoiceEffect.StopWakeWord,
                        VoiceEffect.StartStt(isFollowUp = false),
                    ),
                )
            }

            VoiceEvent.ManualTapToSpeak -> {
                if (!hasPermission) {
                    return stopAllAndGo(VoicePipelineState.PERMISSION_REQUIRED)
                }
                VoiceTransition(
                    VoicePipelineState.LISTENING,
                    listOf(
                        VoiceEffect.StopWakeWord,
                        VoiceEffect.StopTts,
                        VoiceEffect.CancelFollowUpTimer,
                        VoiceEffect.CancelStt,
                        VoiceEffect.StartStt(isFollowUp = false),
                    ),
                )
            }

            VoiceEvent.StopListening -> {
                if (current == VoicePipelineState.LISTENING || current == VoicePipelineState.FOLLOW_UP_LISTENING) {
                    VoiceTransition(current, listOf(VoiceEffect.StopStt))
                } else {
                    VoiceTransition(current, emptyList())
                }
            }

            is VoiceEvent.TextCommandSubmitted -> {
                val cleaned = event.text.trim()
                if (cleaned.isEmpty()) return VoiceTransition(current, emptyList())
                VoiceTransition(
                    VoicePipelineState.PROCESSING,
                    listOf(
                        VoiceEffect.StopWakeWord,
                        VoiceEffect.CancelStt,
                        VoiceEffect.StopTts,
                        VoiceEffect.CancelFollowUpTimer,
                        VoiceEffect.SendToBackend(cleaned),
                    ),
                )
            }

            is VoiceEvent.SpeechFinal -> {
                if (current != VoicePipelineState.LISTENING && current != VoicePipelineState.FOLLOW_UP_LISTENING) {
                    return VoiceTransition(current, emptyList())
                }
                val cleaned = event.text.trim()
                if (cleaned.isEmpty()) {
                    return returnToRest(restingState)
                }
                if (current == VoicePipelineState.FOLLOW_UP_LISTENING &&
                    ConversationEndDetector.isExitPhrase(cleaned)
                ) {
                    return returnToRest(restingState)
                }
                VoiceTransition(
                    VoicePipelineState.PROCESSING,
                    listOf(
                        VoiceEffect.StopWakeWord,
                        VoiceEffect.CancelFollowUpTimer,
                        VoiceEffect.SendToBackend(cleaned),
                    ),
                )
            }

            is VoiceEvent.SpeechError -> {
                if (current != VoicePipelineState.LISTENING && current != VoicePipelineState.FOLLOW_UP_LISTENING) {
                    return VoiceTransition(current, emptyList())
                }
                val effects = buildList {
                    add(VoiceEffect.CancelFollowUpTimer)
                    add(VoiceEffect.CancelStt)
                    val suppressNotice = current == VoicePipelineState.FOLLOW_UP_LISTENING && event.isTimeoutOrNoMatch
                    if (!suppressNotice && event.message.isNotBlank()) {
                        add(VoiceEffect.EmitNotice(event.message))
                    }
                    if (restingState == VoicePipelineState.IDLE_WAKE_LISTENING) {
                        add(VoiceEffect.StartWakeWord)
                    }
                }
                VoiceTransition(restingState, effects)
            }

            is VoiceEvent.BackendReply -> {
                if (current != VoicePipelineState.PROCESSING) {
                    return VoiceTransition(current, emptyList())
                }
                VoiceTransition(
                    VoicePipelineState.SPEAKING,
                    listOf(
                        VoiceEffect.StopWakeWord,
                        VoiceEffect.CancelStt,
                        VoiceEffect.CancelFollowUpTimer,
                        VoiceEffect.RecordReply(
                            query = lastQuery,
                            reply = event.reply,
                            title = event.title,
                            tag = event.tag,
                        ),
                        VoiceEffect.SpeakReply(event.reply),
                    ),
                )
            }

            is VoiceEvent.BackendError -> {
                if (current != VoicePipelineState.PROCESSING) {
                    return VoiceTransition(current, emptyList())
                }
                val effects = buildList {
                    add(VoiceEffect.CancelFollowUpTimer)
                    if (event.message.isNotBlank()) {
                        add(VoiceEffect.EmitNotice(event.message))
                    }
                    if (restingState == VoicePipelineState.IDLE_WAKE_LISTENING) {
                        add(VoiceEffect.StartWakeWord)
                    }
                }
                VoiceTransition(restingState, effects)
            }

            VoiceEvent.TtsFinished -> {
                if (current != VoicePipelineState.SPEAKING) {
                    return VoiceTransition(current, emptyList())
                }
                if (hasPermission && wakeWordEnabled) {
                    // 12-second continuous conversation follow-up window without repeating "Jarvis".
                    VoiceTransition(
                        VoicePipelineState.FOLLOW_UP_LISTENING,
                        listOf(
                            VoiceEffect.StopWakeWord,
                            VoiceEffect.StartFollowUpTimer(VoiceEffect.FOLLOW_UP_WINDOW_MS),
                            VoiceEffect.StartStt(isFollowUp = true),
                        ),
                    )
                } else {
                    returnToRest(restingState)
                }
            }

            VoiceEvent.FollowUpTimeout -> {
                if (current != VoicePipelineState.FOLLOW_UP_LISTENING) {
                    return VoiceTransition(current, emptyList())
                }
                returnToRest(restingState)
            }

            VoiceEvent.Cancel -> {
                returnToRest(restingState)
            }

            VoiceEvent.PauseForBackground -> {
                stopAllAndGo(VoicePipelineState.INACTIVE)
            }
        }
    }

    private fun restingState(hasPermission: Boolean, wakeWordEnabled: Boolean): VoicePipelineState =
        when {
            !hasPermission -> VoicePipelineState.PERMISSION_REQUIRED
            wakeWordEnabled -> VoicePipelineState.IDLE_WAKE_LISTENING
            else -> VoicePipelineState.INACTIVE
        }

    private fun returnToRest(restingState: VoicePipelineState): VoiceTransition {
        val effects = buildList {
            add(VoiceEffect.CancelFollowUpTimer)
            add(VoiceEffect.CancelStt)
            add(VoiceEffect.StopTts)
            if (restingState == VoicePipelineState.IDLE_WAKE_LISTENING) {
                add(VoiceEffect.StartWakeWord)
            } else {
                add(VoiceEffect.StopWakeWord)
            }
        }
        return VoiceTransition(restingState, effects)
    }

    private fun stopAllAndGo(target: VoicePipelineState): VoiceTransition = VoiceTransition(
        target,
        listOf(
            VoiceEffect.CancelFollowUpTimer,
            VoiceEffect.StopWakeWord,
            VoiceEffect.CancelStt,
            VoiceEffect.StopTts,
        ),
    )
}
