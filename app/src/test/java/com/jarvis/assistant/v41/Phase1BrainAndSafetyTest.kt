package com.jarvis.assistant.v41

import com.jarvis.assistant.brain.BrainRouter
import com.jarvis.assistant.brain.ClassifierResolver
import com.jarvis.assistant.brain.ModelRuntime
import com.jarvis.assistant.brain.PolicyDecision
import com.jarvis.assistant.brain.PolicyGate
import com.jarvis.assistant.brain.Resolution
import com.jarvis.assistant.brain.ToolCall
import com.jarvis.assistant.brain.Utterance
import com.jarvis.assistant.calls.FavoriteAlias
import com.jarvis.assistant.calls.FavoritesMatcher
import com.jarvis.assistant.calls.LocalContact
import com.jarvis.assistant.control.LockScreenDriver
import com.jarvis.assistant.control.ScreenUnlockController
import com.jarvis.assistant.control.UnlockOutcome
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase1BrainAndSafetyTest {

    @Test
    fun `policy gate blocks UPI and banking packages and gates temp cleanup on approval`() {
        val gate = PolicyGate(extraBlockedPackages = { setOf("com.example.secretbank") })

        val gpay = gate.evaluate(ToolCall("open_app", mapOf("name" to "GPay")), isDeviceLocked = false, targetPackage = "com.google.android.apps.nbu.paisa.user")
        assertTrue(gpay is PolicyDecision.Deny)

        val custom = gate.evaluate(ToolCall("open_app", mapOf("name" to "SecretBank")), isDeviceLocked = false, targetPackage = "com.example.secretbank")
        assertTrue(custom is PolicyDecision.Deny)

        val cleanUnapproved = gate.evaluate(ToolCall("clear_temp_cache"), isDeviceLocked = false, userApproved = false)
        assertTrue(cleanUnapproved is PolicyDecision.RequireConfirmation)

        val cleanApproved = gate.evaluate(ToolCall("clear_temp_cache"), isDeviceLocked = false, userApproved = true)
        assertEquals(PolicyDecision.Allow, cleanApproved)
    }

    @Test
    fun `fake model runtime plugs into router slot seamlessly`() = runBlocking {
        val fake = object : ModelRuntime {
            override val modelType = "classifier"
            override val version = "0.1-fake"
            private var loaded = false
            override fun isLoaded() = loaded
            override suspend fun load(): Boolean { loaded = true; return true }
            override fun unload() { loaded = false }
            override suspend fun infer(utterance: Utterance): Resolution =
                Resolution.Match(listOf(ToolCall("torch_on", confidence = 0.92f, resolverId = "classifier")))
        }
        val router = BrainRouter(listOf(ClassifierResolver(fake)))
        val res = router.route(Utterance(listOf("illuminate the room"), locked = false))
        assertTrue(res is Resolution.Match)
        assertEquals("torch_on", (res as Resolution.Match).calls.first().tool)
        assertTrue(fake.isLoaded())

        // "stop" always overrides everything immediately.
        val stop = router.route(Utterance(listOf("stop"), locked = false))
        assertEquals("stop", (stop as Resolution.Match).calls.first().tool)
    }

    @Test
    fun `unlock controller stops after 2 failed attempts and dry run never types`() {
        val typed = mutableListOf<Char>()
        val fakeDriver = object : LockScreenDriver {
            var locked = true
            override fun wakeScreen() = Unit
            override fun swipeUpToPinPad() = Unit
            override fun findAvailableDigitKeys() = "0123456789".toSet()
            override fun tapDigit(digit: Char): Boolean { typed.add(digit); return true }
            override fun tapEnterIfPresent() = true
            override fun isDeviceLocked() = locked
            override fun lockScreenNow() = true
        }
        val ctrl = ScreenUnlockController(fakeDriver, maxFailedAttempts = 2)

        val dry = ctrl.dryRun()
        assertEquals(10, dry.foundDigits.size)
        assertTrue(typed.isEmpty())

        assertTrue(ctrl.attemptUnlock("1234") is UnlockOutcome.Failed)
        assertTrue(ctrl.attemptUnlock("1234") is UnlockOutcome.PausedAfterMaxAttempts)
        assertTrue(ctrl.isPaused)
        val countBeforeBlocked = typed.size
        assertTrue(ctrl.attemptUnlock("1234") is UnlockOutcome.PausedAfterMaxAttempts)
        assertEquals(countBeforeBlocked, typed.size)
    }

    @Test
    fun `favorites matcher keeps short names exact, resolves pinned alias, and deduplicates numbers`() {
        val contacts = listOf(
            LocalContact("1", "Tom", "+919876543210", isFavorite = false),
            LocalContact("2", "Mom 1", "+919999911111", isFavorite = false),
            LocalContact("3", "Mom 2", "+919999922222", isFavorite = true),
            LocalContact("4", "Mom 2 Duplicate", "9999922222", isFavorite = false),
        )
        // "mom" must NOT match "Tom"
        val momMatches = FavoritesMatcher.rankMatches("mom", contacts)
        assertFalse(momMatches.any { it.displayName == "Tom" })
        assertEquals(2, momMatches.size) // deduplicated 9999922222!

        // Pinned alias overrides ranking
        val aliases = listOf(FavoriteAlias("mom", "2", "9999911111", "Mom 1"))
        val pinned = FavoritesMatcher.rankMatches("mom", contacts, aliases)
        assertEquals("Mom 1", pinned.first().displayName)

        // Indian English / STT spelling equivalence ("mum" & "my mom" match pinned "mom", still never "Tom")
        val mumMatches = FavoritesMatcher.rankMatches("my mum", contacts, aliases)
        assertEquals("Mom 1", mumMatches.first().displayName)
        assertFalse(FavoritesMatcher.rankMatches("mum", contacts).any { it.displayName == "Tom" })
    }

    @Test
    fun `speech cleaner normalizes dotted JARVIS acronym and GPay`() {
        val cleaned = com.jarvis.assistant.voice.tts.SpeechTextCleaner.cleanForSpeech("GPay is blocked in your J.A.R.V.I.S Settings, sir.")
        assertEquals("Google Pay is blocked in your Jarvis Settings, sir.", cleaned)
    }
}
