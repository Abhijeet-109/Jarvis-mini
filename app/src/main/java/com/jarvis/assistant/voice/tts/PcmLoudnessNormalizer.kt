package com.jarvis.assistant.voice.tts

import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure-Kotlin loudness normalizer and soft peak limiter for 16-bit little-endian PCM.
 * Keeps alert and voice-pack audio consistently loud without digital clipping.
 */
object PcmLoudnessNormalizer {
    private const val TARGET_RMS = 0.22f
    private const val MAX_GAIN = 3.5f
    private const val LIMITER_CEILING = 0.94f

    fun normalizeAndLimit(pcmBytes: ByteArray, targetRms: Float = TARGET_RMS): ByteArray {
        if (pcmBytes.size < 4) return pcmBytes
        val sampleCount = pcmBytes.size / 2
        val samples = FloatArray(sampleCount)

        var sumSq = 0.0
        for (i in 0 until sampleCount) {
            val lo = pcmBytes[i * 2].toInt() and 0xFF
            val hi = pcmBytes[i * 2 + 1].toInt()
            val s = ((hi shl 8) or lo).toShort() / 32768f
            samples[i] = s
            sumSq += s * s
        }

        val rms = sqrt(sumSq / sampleCount).toFloat()
        if (rms < 1e-4f) return pcmBytes

        val gain = (targetRms / rms).coerceIn(0.5f, MAX_GAIN)
        val out = ByteArray(sampleCount * 2)
        for (i in 0 until sampleCount) {
            val amplified = samples[i] * gain
            // Soft tanh limiter above 0.75 keeps peaks natural and strictly prevents clipping.
            val limited = if (abs(amplified) > 0.75f) {
                LIMITER_CEILING * tanh(amplified / LIMITER_CEILING)
            } else {
                amplified
            }.coerceIn(-LIMITER_CEILING, LIMITER_CEILING)

            val pcmShort = (limited * 32767f).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            out[i * 2] = (pcmShort.toInt() and 0xFF).toByte()
            out[i * 2 + 1] = ((pcmShort.toInt() shr 8) and 0xFF).toByte()
        }
        return out
    }

    fun peakNormalized(pcmBytes: ByteArray): Float {
        var peak = 0f
        var i = 0
        while (i + 1 < pcmBytes.size) {
            val lo = pcmBytes[i].toInt() and 0xFF
            val hi = pcmBytes[i + 1].toInt()
            val s = abs(((hi shl 8) or lo).toShort() / 32768f)
            if (s > peak) peak = s
            i += 2
        }
        return peak
    }
}
