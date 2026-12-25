package com.jarvis.assistant.voice.tts

import kotlin.math.abs
import kotlin.math.sign
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure-Kotlin loudness normalizer and C¹-continuous soft peak limiter for 16-bit LE PCM.
 * Eliminates the knee discontinuity that caused torn alert audio in v4.0.
 */
object PcmLoudnessNormalizer {
    const val TARGET_RMS = 0.22f
    const val MAX_GAIN = 3.5f
    const val KNEE = 0.75f
    const val LIMITER_CEILING = 0.94f

    /** Continuous soft-knee limiter mapping any real input smoothly into (-ceiling, +ceiling). */
    fun softLimit(x: Float): Float {
        val room = LIMITER_CEILING - KNEE
        val a = abs(x)
        return if (a <= KNEE) {
            x
        } else {
            sign(x) * (KNEE + room * tanh((a - KNEE) / room))
        }.coerceIn(-LIMITER_CEILING, LIMITER_CEILING)
    }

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
            val limited = softLimit(samples[i] * gain)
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
