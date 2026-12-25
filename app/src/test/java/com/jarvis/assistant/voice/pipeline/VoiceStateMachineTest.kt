package com.jarvis.assistant.voice.pipeline

import com.jarvis.assistant.voice.wakeword.WakeSensitivityConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceStateMachineTest {

    private val sm = VoiceStateMachine()

    @Test
    fun standardWakeFlow_releasesMicBeforeAckThenSttThenFollowUpThenWake() {
        // 1. Enable wake word
        val t1 = sm.reduce(
            current = VoicePipelineState.INACTIVE,
            event = VoiceEvent.EnableWakeWord,
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.IDLE_WAKE_LISTENING, t1.nextState)
        assertTrue(t1.effects.contains(VoiceEffect.StartWakeWord))

        // 2. Wake detected (pause after "Jarvis") -> chime + cached butler greeting -> STT
        val t2 = sm.reduce(
            current = t1.nextState,
            event = VoiceEvent.WakeDetected("JARVIS", continuedSpeech = false),
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.WAKE_DETECTED, t2.nextState)
        assertTrue(t2.effects.contains(VoiceEffect.StopWakeWord))
        assertTrue(t2.effects.contains(VoiceEffect.PlayChime(shortMode = false)))
        assertTrue(t2.effects.any { it is VoiceEffect.SpeakWakeAck })
        assertFalse(t2.effects.any { it is VoiceEffect.StartStt })
        assertFalse(t2.effects.contains(VoiceEffect.StartWakeWord))

        // 3. Ack finishes -> start STT (wake word still stopped)
        val t3 = sm.reduce(
            current = t2.nextState,
            event = VoiceEvent.WakeAckFinished,
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.LISTENING, t3.nextState)
        assertTrue(t3.effects.contains(VoiceEffect.StopWakeWord))
        assertTrue(t3.effects.contains(VoiceEffect.StartStt(isFollowUp = false)))

        // 4. Final speech -> backend call
        val t4 = sm.reduce(
            current = t3.nextState,
            event = VoiceEvent.SpeechFinal("What are my tasks?"),
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.PROCESSING, t4.nextState)
        assertTrue(t4.effects.contains(VoiceEffect.StopWakeWord))
        assertTrue(t4.effects.contains(VoiceEffect.SendToBackend("What are my tasks?")))

        // 5. Backend reply -> speak reply
        val t5 = sm.reduce(
            current = t4.nextState,
            event = VoiceEvent.BackendReply("You have two tasks, sir.", "Mini Jarvis", "n8n · live"),
            hasPermission = true,
            wakeWordEnabled = true,
            lastQuery = "What are my tasks?",
        )
        assertEquals(VoicePipelineState.SPEAKING, t5.nextState)
        assertTrue(t5.effects.contains(VoiceEffect.StopWakeWord))
        assertTrue(t5.effects.contains(VoiceEffect.CancelStt))
        assertTrue(t5.effects.contains(VoiceEffect.SpeakReply("You have two tasks, sir.")))

        // 6. TTS finishes -> 12s continuous conversation window without wake word
        val t6 = sm.reduce(
            current = t5.nextState,
            event = VoiceEvent.TtsFinished,
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.FOLLOW_UP_LISTENING, t6.nextState)
        assertTrue(t6.effects.contains(VoiceEffect.StopWakeWord))
        assertTrue(t6.effects.contains(VoiceEffect.StartFollowUpTimer(12_000L)))
        assertTrue(t6.effects.contains(VoiceEffect.StartStt(isFollowUp = true)))

        // 7. Follow-up timeout -> back to wake detection
        val t7 = sm.reduce(
            current = t6.nextState,
            event = VoiceEvent.FollowUpTimeout,
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.IDLE_WAKE_LISTENING, t7.nextState)
        assertTrue(t7.effects.contains(VoiceEffect.CancelStt))
        assertTrue(t7.effects.contains(VoiceEffect.StartWakeWord))
    }

    @Test
    fun oneBreathWakeCommand_skipsAckAndStartsSttImmediately() {
        val t = sm.reduce(
            current = VoicePipelineState.IDLE_WAKE_LISTENING,
            event = VoiceEvent.WakeDetected("JARVIS", continuedSpeech = true),
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.LISTENING, t.nextState)
        assertTrue(t.effects.contains(VoiceEffect.StopWakeWord))
        assertTrue(t.effects.contains(VoiceEffect.PlayChime(shortMode = true)))
        assertTrue(t.effects.contains(VoiceEffect.StartStt(isFollowUp = false)))
        assertFalse(t.effects.any { it is VoiceEffect.SpeakWakeAck })
    }

    @Test
    fun selfTriggerGuard_ignoresWakeWordWhileSpeakingOrListeningOrProcessing() {
        val blockedStates = listOf(
            VoicePipelineState.WAKE_DETECTED,
            VoicePipelineState.LISTENING,
            VoicePipelineState.PROCESSING,
            VoicePipelineState.SPEAKING,
            VoicePipelineState.FOLLOW_UP_LISTENING,
            VoicePipelineState.INACTIVE,
            VoicePipelineState.PERMISSION_REQUIRED,
        )
        for (state in blockedStates) {
            val t = sm.reduce(
                current = state,
                event = VoiceEvent.WakeDetected("JARVIS", continuedSpeech = false),
                hasPermission = true,
                wakeWordEnabled = true,
            )
            assertEquals("Wake must be ignored in $state", state, t.nextState)
            assertTrue("No effects should fire in $state", t.effects.isEmpty())
        }
    }

    @Test
    fun followUpSilentTimeoutError_suppressesBannerAndReturnsToWake() {
        val t = sm.reduce(
            current = VoicePipelineState.FOLLOW_UP_LISTENING,
            event = VoiceEvent.SpeechError("No speech detected.", isTimeoutOrNoMatch = true),
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.IDLE_WAKE_LISTENING, t.nextState)
        assertFalse(t.effects.any { it is VoiceEffect.EmitNotice })
        assertTrue(t.effects.contains(VoiceEffect.StartWakeWord))
    }

    @Test
    fun manualTapToSpeak_worksAsFallbackFromIdleAndInterruptsSpeaking() {
        val fromIdle = sm.reduce(
            current = VoicePipelineState.IDLE_WAKE_LISTENING,
            event = VoiceEvent.ManualTapToSpeak,
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.LISTENING, fromIdle.nextState)
        assertTrue(fromIdle.effects.contains(VoiceEffect.StopWakeWord))
        assertTrue(fromIdle.effects.contains(VoiceEffect.StartStt(isFollowUp = false)))

        val fromSpeaking = sm.reduce(
            current = VoicePipelineState.SPEAKING,
            event = VoiceEvent.ManualTapToSpeak,
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.LISTENING, fromSpeaking.nextState)
        assertTrue(fromSpeaking.effects.contains(VoiceEffect.StopTts))
        assertTrue(fromSpeaking.effects.contains(VoiceEffect.StartStt(isFollowUp = false)))
    }

    @Test
    fun permissionDenied_stopsEverythingAndMovesToPermissionRequired() {
        val t = sm.reduce(
            current = VoicePipelineState.IDLE_WAKE_LISTENING,
            event = VoiceEvent.PermissionChanged(granted = false),
            hasPermission = false,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.PERMISSION_REQUIRED, t.nextState)
        assertTrue(t.effects.contains(VoiceEffect.StopWakeWord))
        assertTrue(t.effects.contains(VoiceEffect.CancelStt))
        assertTrue(t.effects.contains(VoiceEffect.StopTts))
    }

    @Test
    fun pauseForBackground_stopsAllEnginesAndMovesToInactive() {
        val t = sm.reduce(
            current = VoicePipelineState.IDLE_WAKE_LISTENING,
            event = VoiceEvent.PauseForBackground,
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.INACTIVE, t.nextState)
        assertTrue(t.effects.contains(VoiceEffect.StopWakeWord))
        assertTrue(t.effects.contains(VoiceEffect.CancelStt))
        assertTrue(t.effects.contains(VoiceEffect.StopTts))
    }

    @Test
    fun followUpExitPhrase_returnsQuietlyToWakeStandbyWithoutBackendCall() {
        val t = sm.reduce(
            current = VoicePipelineState.FOLLOW_UP_LISTENING,
            event = VoiceEvent.SpeechFinal("Thanks, that's all"),
            hasPermission = true,
            wakeWordEnabled = true,
        )
        // Natural exit phrases (including leading fillers like "ok that's all")
        assertTrue(ConversationEndDetector.isExitPhrase("thanks"))
        assertTrue(ConversationEndDetector.isExitPhrase("That's all."))
        assertTrue(ConversationEndDetector.isExitPhrase("ok that's all"))
        assertTrue(ConversationEndDetector.isExitPhrase("Okay thats all Jarvis"))
        assertTrue(ConversationEndDetector.isExitPhrase("alright thanks that's all"))
        assertTrue(ConversationEndDetector.isExitPhrase("go to sleep"))
        assertFalse(ConversationEndDetector.isExitPhrase("what are my tasks"))

        // Exact phrase transitions back without sending to backend
        val stop = sm.reduce(
            current = VoicePipelineState.FOLLOW_UP_LISTENING,
            event = VoiceEvent.SpeechFinal("Ok that's all"),
            hasPermission = true,
            wakeWordEnabled = true,
        )
        assertEquals(VoicePipelineState.IDLE_WAKE_LISTENING, stop.nextState)
        assertFalse(stop.effects.any { it is VoiceEffect.SendToBackend })
        assertTrue(stop.effects.contains(VoiceEffect.StartWakeWord))
        assertEquals(VoicePipelineState.IDLE_WAKE_LISTENING, t.nextState)
    }

    @Test
    fun sensitivityMapping_strictVsSensitiveOrdersCorrectly() {
        val strict = WakeSensitivityConfig.fromSlider(0f)
        val balanced = WakeSensitivityConfig.fromSlider(0.5f)
        val sensitive = WakeSensitivityConfig.fromSlider(1f)

        assertTrue(strict.keywordsThreshold > balanced.keywordsThreshold)
        assertTrue(balanced.keywordsThreshold > sensitive.keywordsThreshold)
        assertTrue(strict.keywordsScore < balanced.keywordsScore)
        assertTrue(balanced.keywordsScore < sensitive.keywordsScore)
    }
}
