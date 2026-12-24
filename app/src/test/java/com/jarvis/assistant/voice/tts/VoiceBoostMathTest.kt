package com.jarvis.assistant.voice.tts

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceBoostMathTest {

    @Test
    fun `cartesiaVolume maps 0 to 1_0 and 1 to 1_5`() {
        assertEquals(1.0f, VoiceBoostMath.cartesiaVolume(0f), 0.0001f)
        assertEquals(1.25f, VoiceBoostMath.cartesiaVolume(0.5f), 0.0001f)
        assertEquals(1.5f, VoiceBoostMath.cartesiaVolume(1.0f), 0.0001f)
    }

    @Test
    fun `cartesiaVolume clamps out of range inputs`() {
        assertEquals(1.0f, VoiceBoostMath.cartesiaVolume(-0.4f), 0.0001f)
        assertEquals(1.5f, VoiceBoostMath.cartesiaVolume(2.0f), 0.0001f)
    }

    @Test
    fun `loudnessGainMb maps 0 to 0 and 1 to 900`() {
        assertEquals(0, VoiceBoostMath.loudnessGainMb(0f))
        assertEquals(450, VoiceBoostMath.loudnessGainMb(0.5f))
        assertEquals(900, VoiceBoostMath.loudnessGainMb(1.0f))
    }

    @Test
    fun `loudnessGainMb clamps out of range inputs`() {
        assertEquals(0, VoiceBoostMath.loudnessGainMb(-1f))
        assertEquals(900, VoiceBoostMath.loudnessGainMb(3f))
    }

    @Test
    fun `default boost stays inside safe range`() {
        val vol = VoiceBoostMath.cartesiaVolume(VoiceBoostMath.DEFAULT_BOOST)
        val mb = VoiceBoostMath.loudnessGainMb(VoiceBoostMath.DEFAULT_BOOST)
        assertEquals(1.325f, vol, 0.001f)
        assertEquals(585, mb)
    }
}
