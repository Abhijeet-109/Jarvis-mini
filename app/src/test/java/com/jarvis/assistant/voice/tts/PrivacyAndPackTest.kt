package com.jarvis.assistant.voice.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoicePackClipJoinerTest {

    @Test
    fun `joins two clips with trimmed silence and no clipping`() {
        val silence = ByteArray(1000) // zeros
        val toneA = ByteArray(800)
        val toneB = ByteArray(800)
        for (i in 0 until 400) {
            toneA[i * 2] = 0x00
            toneA[i * 2 + 1] = 0x20
            toneB[i * 2] = 0x00
            toneB[i * 2 + 1] = 0x30
        }
        val clipA = silence + toneA + silence
        val clipB = silence + toneB + silence
        val joined = VoicePackClipJoiner.joinWithCrossfade(listOf(clipA, clipB))
        assertTrue("Expected silence trimmed (${joined.size} < ${clipA.size + clipB.size})", joined.size < clipA.size + clipB.size)
        assertTrue("Expected non-empty joined clip", joined.size > toneA.size)
    }
}

class PrivacySpeechRouterTest {

    @Test
    fun `private data always routes to on-device Piper by default`() {
        val route = PrivacySpeechRouter.route(
            containsPrivateData = true,
            hasBundledPackHit = true,
            hasReplyCacheHit = true,
            allowFavoriteFirstNameCartesia = false,
            isFavoriteFirstNameOnly = true,
        )
        assertEquals(SpeechEngineRoute.ON_DEVICE_PIPER_PRIVATE, route)
    }

    @Test
    fun `opt-in favourite first name only allows Cartesia when explicitly enabled`() {
        val allowed = PrivacySpeechRouter.route(
            containsPrivateData = true,
            hasBundledPackHit = false,
            hasReplyCacheHit = false,
            allowFavoriteFirstNameCartesia = true,
            isFavoriteFirstNameOnly = true,
        )
        val blockedWithNumber = PrivacySpeechRouter.route(
            containsPrivateData = true,
            hasBundledPackHit = false,
            hasReplyCacheHit = false,
            allowFavoriteFirstNameCartesia = true,
            isFavoriteFirstNameOnly = false,
        )
        assertEquals(SpeechEngineRoute.LIVE_CARTESIA, allowed)
        assertEquals(SpeechEngineRoute.ON_DEVICE_PIPER_PRIVATE, blockedWithNumber)
    }

    @Test
    fun `non-private lines follow bundled pack then reply cache then live Cartesia`() {
        assertEquals(
            SpeechEngineRoute.BUNDLED_VOICE_PACK,
            PrivacySpeechRouter.route(false, hasBundledPackHit = true, hasReplyCacheHit = true),
        )
        assertEquals(
            SpeechEngineRoute.CACHED_LIVE_REPLY,
            PrivacySpeechRouter.route(false, hasBundledPackHit = false, hasReplyCacheHit = true),
        )
        assertEquals(
            SpeechEngineRoute.LIVE_CARTESIA,
            PrivacySpeechRouter.route(false, hasBundledPackHit = false, hasReplyCacheHit = false),
        )
    }
}
