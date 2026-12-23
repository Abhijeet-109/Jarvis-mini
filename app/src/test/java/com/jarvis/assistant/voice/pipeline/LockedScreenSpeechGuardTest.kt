package com.jarvis.assistant.voice.pipeline

import org.junit.Assert.assertEquals
import org.junit.Test

class LockedScreenSpeechGuardTest {

    @Test
    fun lockedAndDisabled_speaksGenericSummary() {
        val result = LockedScreenSpeechGuard.speechTextForLockState(
            fullReply = "Your bank balance is 50000 and dentist is at 4 PM.",
            isDeviceLocked = true,
            allowDetailsWhenLocked = false,
        )
        assertEquals(LockedScreenSpeechGuard.LOCKED_SUMMARY, result)
    }

    @Test
    fun lockedAndEnabled_speaksFullReply() {
        val full = "Your dentist appointment is tomorrow at 4 PM."
        val result = LockedScreenSpeechGuard.speechTextForLockState(
            fullReply = full,
            isDeviceLocked = true,
            allowDetailsWhenLocked = true,
        )
        assertEquals(full, result)
    }

    @Test
    fun unlocked_alwaysSpeaksFullReply() {
        val full = "Pending task: pay electricity bill."
        val result = LockedScreenSpeechGuard.speechTextForLockState(
            fullReply = full,
            isDeviceLocked = false,
            allowDetailsWhenLocked = false,
        )
        assertEquals(full, result)
    }
}
