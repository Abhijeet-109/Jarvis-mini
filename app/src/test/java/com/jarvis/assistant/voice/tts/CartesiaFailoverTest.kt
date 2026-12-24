package com.jarvis.assistant.voice.tts

import com.jarvis.assistant.data.local.CartesiaConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class CartesiaFailoverTest {

    private val delivery = VoiceDelivery(emotion = "calm", speed = 0.96f)

    @Test
    fun primaryQuotaExhausted_switchesAutomaticallyToBackupKey() {
        val config = CartesiaConfig(primaryApiKey = "key-1", backupApiKey = "key-2")
        val calls = mutableListOf<String>()

        val outcome = CartesiaKeyFailover.synthesizeWithFailover(
            config = config,
            transcript = "Good evening, sir.",
            delivery = delivery,
            volume = 1.35f,
            fetcher = { key, _, _, _, _ ->
                calls.add(key)
                if (key == "key-1") {
                    CartesiaFetchResult.QuotaOrAuthError(402)
                } else {
                    CartesiaFetchResult.Success(byteArrayOf(1, 2, 3, 4))
                }
            },
        )

        assertEquals(listOf("key-1", "key-2"), calls)
        assertEquals(CartesiaKeyFailover.ActiveSource.BACKUP, outcome.source)
        assertNotNull(outcome.pcmBytes)
    }

    @Test
    fun bothKeysExhausted_fallsBackToAndroidOfflineTts() {
        val config = CartesiaConfig(primaryApiKey = "key-1", backupApiKey = "key-2")

        val outcome = CartesiaKeyFailover.synthesizeWithFailover(
            config = config,
            transcript = "At your service, sir.",
            delivery = delivery,
            volume = 1.35f,
            fetcher = { _, _, _, _, _ ->
                CartesiaFetchResult.QuotaOrAuthError(429)
            },
        )

        assertEquals(CartesiaKeyFailover.ActiveSource.FALLBACK_ANDROID, outcome.source)
        assertNull(outcome.pcmBytes)
    }

    @Test
    fun noKeysConfigured_goesStraightToAndroidFallback() {
        val config = CartesiaConfig()
        var called = false

        val outcome = CartesiaKeyFailover.synthesizeWithFailover(
            config = config,
            transcript = "Hello",
            delivery = delivery,
            volume = 1.35f,
            fetcher = { _, _, _, _, _ ->
                called = true
                CartesiaFetchResult.Success(byteArrayOf(1, 2))
            },
        )

        assertEquals(false, called)
        assertEquals(CartesiaKeyFailover.ActiveSource.FALLBACK_ANDROID, outcome.source)
    }
}
