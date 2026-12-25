package com.jarvis.assistant.voice.tts

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class PcmLoudnessNormalizerTest {

    @Test
    fun `quiet audio is boosted without exceeding limiter ceiling`() {
        val sampleCount = 1_000
        val quiet = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val s = (if (i % 2 == 0) 2000 else -2000).toShort()
            quiet[i * 2] = (s.toInt() and 0xFF).toByte()
            quiet[i * 2 + 1] = ((s.toInt() shr 8) and 0xFF).toByte()
        }
        val beforePeak = PcmLoudnessNormalizer.peakNormalized(quiet)
        val out = PcmLoudnessNormalizer.normalizeAndLimit(quiet)
        val afterPeak = PcmLoudnessNormalizer.peakNormalized(out)
        assertTrue("Expected boost ($afterPeak > $beforePeak)", afterPeak > beforePeak)
        assertTrue("Expected no clipping ($afterPeak <= 0.96)", afterPeak <= 0.96f)
    }

    @Test
    fun `loud peaks are soft-limited below full scale`() {
        val sampleCount = 500
        val loud = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val s = (if (i % 2 == 0) 32000 else -32000).toShort()
            loud[i * 2] = (s.toInt() and 0xFF).toByte()
            loud[i * 2 + 1] = ((s.toInt() shr 8) and 0xFF).toByte()
        }
        val out = PcmLoudnessNormalizer.normalizeAndLimit(loud)
        val afterPeak = PcmLoudnessNormalizer.peakNormalized(out)
        assertTrue("Expected soft limiting ($afterPeak <= 0.95)", afterPeak <= 0.95f)
        assertTrue("Expected audible level ($afterPeak > 0.4)", abs(afterPeak) > 0.4f)
    }

    @Test
    fun `soft limiter is strictly continuous across -3 to +3 sweep with zero jumps`() {
        val step = 0.001f
        var x = -3.0f
        var prevY = PcmLoudnessNormalizer.softLimit(x)
        while (x <= 3.0f) {
            x += step
            val y = PcmLoudnessNormalizer.softLimit(x)
            val jump = abs(y - prevY)
            // Derivative of C¹ tanh knee is <= 1.0 everywhere, so |dy| <= step + tiny float margin.
            assertTrue("Discontinuity at x=$x: jump=$jump > ${step * 1.15f}", jump <= step * 1.15f)
            prevY = y
        }
    }
}
