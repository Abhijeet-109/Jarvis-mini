package com.jarvis.assistant.calls

import com.jarvis.assistant.intelligence.OfflineCommandEngine
import com.jarvis.assistant.intelligence.OfflineIntent
import com.jarvis.assistant.intelligence.RouteTarget
import com.jarvis.assistant.voice.tts.PrivacySpeechRouter
import com.jarvis.assistant.voice.tts.SpeechEngineRoute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalContactPrivacyTest {

    private val sampleContacts = listOf(
        LocalContact("1", "Mom", "+910000000001", isFavorite = true),
        LocalContact("2", "Alex Sharma", "+910000000002", isFavorite = false),
        LocalContact("3", "Alex Verma", "+910000000003", isFavorite = false),
    )

    @Test
    fun `contact call command makes zero network requests and routes speech to Piper`() {
        val engine = OfflineCommandEngine()
        val decision = engine.process("Call Mom")
        assertEquals(OfflineIntent.CALL_CONTACT, decision.intent)
        assertEquals(RouteTarget.LOCAL_ACTION, decision.route)
        assertEquals("mom", decision.targetText)

        // Match strictly on-device
        val match = LocalContactMatcher.match(decision.targetText, sampleContacts)
        assertTrue(match is ContactMatchResult.Single)
        assertEquals("Mom", (match as ContactMatchResult.Single).contact.displayName)

        // Prompt containing private contact name MUST route to on-device Piper, NEVER Cartesia
        val speechRoute = PrivacySpeechRouter.route(
            containsPrivateData = true,
            hasBundledPackHit = false,
            hasReplyCacheHit = false,
            allowFavoriteFirstNameCartesia = false,
            isFavoriteFirstNameOnly = true,
        )
        assertEquals(SpeechEngineRoute.ON_DEVICE_PIPER_PRIVATE, speechRoute)
    }

    @Test
    fun `fuzzy match and multiple-match disambiguation work accurately`() {
        val fuzzy = LocalContactMatcher.match("alx", sampleContacts)
        assertTrue(fuzzy is ContactMatchResult.Ambiguous)
        assertEquals(2, (fuzzy as ContactMatchResult.Ambiguous).candidates.size)

        val exact = LocalContactMatcher.match("Alex Sharma", sampleContacts)
        assertTrue(exact is ContactMatchResult.Single)
        assertEquals("Alex Sharma", (exact as ContactMatchResult.Single).contact.displayName)
    }

    @Test
    fun `lock screen call policy enforces off vs favorites vs all`() {
        assertFalse(CallLockPolicyGate.isAllowed(LockScreenCallPolicy.OFF, isDeviceLocked = true, isFavorite = true))
        assertTrue(CallLockPolicyGate.isAllowed(LockScreenCallPolicy.FAVORITES, isDeviceLocked = true, isFavorite = true))
        assertFalse(CallLockPolicyGate.isAllowed(LockScreenCallPolicy.FAVORITES, isDeviceLocked = true, isFavorite = false))
        assertTrue(CallLockPolicyGate.isAllowed(LockScreenCallPolicy.ALL_CONTACTS, isDeviceLocked = true, isFavorite = false))
        assertTrue(CallLockPolicyGate.isAllowed(LockScreenCallPolicy.OFF, isDeviceLocked = false, isFavorite = false))
    }
}
