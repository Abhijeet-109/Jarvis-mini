package com.jarvis.assistant.voice.tts

import kotlin.math.abs

/**
 * Cleanly trims leading/trailing silence and joins raw 16-bit LE PCM clips
 * with a short linear crossfade so stitched phrases (numbers, times, volumes)
 * have zero audible clicks or awkward gaps.
 */
object VoicePackClipJoiner {
    private const val SILENCE_THRESHOLD = 280
    private const val KEEP_PAD_SAMPLES = 120 // ~5 ms @ 24 kHz
    private const val CROSSFADE_SAMPLES = 144 // ~6 ms @ 24 kHz

    fun trimSilence(pcmBytes: ByteArray): ByteArray {
        val count = pcmBytes.size / 2
        if (count <= KEEP_PAD_SAMPLES * 2) return pcmBytes

        var start = 0
        while (start < count && abs(sampleAt(pcmBytes, start)) < SILENCE_THRESHOLD) {
            start++
        }
        var end = count - 1
        while (end > start && abs(sampleAt(pcmBytes, end)) < SILENCE_THRESHOLD) {
            end--
        }
        start = (start - KEEP_PAD_SAMPLES).coerceAtLeast(0)
        end = (end + KEEP_PAD_SAMPLES).coerceAtMost(count - 1)
        if (end <= start) return pcmBytes
        return pcmBytes.copyOfRange(start * 2, (end + 1) * 2)
    }

    fun joinWithCrossfade(clips: List<ByteArray>): ByteArray {
        val trimmed = clips.filter { it.size >= 4 }.map(::trimSilence)
        if (trimmed.isEmpty()) return ByteArray(0)
        if (trimmed.size == 1) return trimmed.first()

        var acc = trimmed.first()
        for (idx in 1 until trimmed.size) {
            acc = mergeTwo(acc, trimmed[idx])
        }
        return acc
    }

    private fun mergeTwo(first: ByteArray, second: ByteArray): ByteArray {
        val n1 = first.size / 2
        val n2 = second.size / 2
        val fade = minOf(CROSSFADE_SAMPLES, n1, n2)
        val totalSamples = n1 + n2 - fade
        val out = ByteArray(totalSamples * 2)

        // Copy first part before crossfade
        first.copyInto(out, 0, 0, (n1 - fade) * 2)

        // Crossfade overlap region
        for (i in 0 until fade) {
            val t = i.toFloat() / fade.coerceAtLeast(1)
            val s1 = sampleAt(first, n1 - fade + i)
            val s2 = sampleAt(second, i)
            val mixed = (s1 * (1f - t) + s2 * t).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            writeSample(out, n1 - fade + i, mixed)
        }

        // Copy remainder of second clip
        second.copyInto(out, n1 * 2, fade * 2, n2 * 2)
        return out
    }

    private fun sampleAt(buf: ByteArray, index: Int): Int {
        val lo = buf[index * 2].toInt() and 0xFF
        val hi = buf[index * 2 + 1].toInt()
        return ((hi shl 8) or lo).toShort().toInt()
    }

    private fun writeSample(buf: ByteArray, index: Int, value: Int) {
        buf[index * 2] = (value and 0xFF).toByte()
        buf[index * 2 + 1] = ((value shr 8) and 0xFF).toByte()
    }
}
