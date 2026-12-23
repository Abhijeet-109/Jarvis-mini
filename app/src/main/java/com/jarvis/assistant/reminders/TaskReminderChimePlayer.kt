package com.jarvis.assistant.reminders

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Refined, modern 3-note harmonic bell chime synthesized in memory via [AudioTrack].
 * Designed to sound calm, executive, and unmistakable — not a harsh classic alarm.
 */
object TaskReminderChimePlayer {

    suspend fun play(urgent: Boolean) = withContext(Dispatchers.IO) {
        val sampleRate = 24_000
        val notes = if (urgent) {
            // Crisp 1.4-second ascending chime (D5 -> F#5 -> A5 -> D6).
            listOf(587.33 to 180, 739.99 to 180, 880.00 to 240, 1174.66 to 420)
        } else {
            // Soft heads-up two-note bell (A4 -> E5).
            listOf(440.00 to 180, 659.25 to 300)
        }

        val chunks = mutableListOf<ShortArray>()
        notes.forEachIndexed { idx, (freq, ms) ->
            chunks.add(generateBellTone(sampleRate, freq, ms, gain = if (urgent) 0.34 else 0.24))
            if (idx < notes.lastIndex) {
                chunks.add(ShortArray((sampleRate * 0.055).toInt()))
            }
        }
        val totalSize = chunks.sumOf { it.size }
        val pcm = ShortArray(totalSize)
        var pos = 0
        for (c in chunks) {
            c.copyInto(pcm, pos)
            pos += c.size
        }

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(pcm.size * 2)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
        }.getOrNull() ?: return@withContext

        try {
            track.write(pcm, 0, pcm.size)
            track.play()
            Thread.sleep((pcm.size * 1000L / sampleRate) + 40L)
        } catch (_: Throwable) {
            // Non-critical chime; never crash receiver.
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun generateBellTone(
        sampleRate: Int,
        freqHz: Double,
        durationMs: Int,
        gain: Double,
    ): ShortArray {
        val total = (sampleRate * durationMs) / 1000
        val out = ShortArray(total)
        val attackSamples = (sampleRate * 0.008).toInt().coerceAtLeast(1)
        for (i in 0 until total) {
            val t = i.toDouble() / sampleRate
            val attack = if (i < attackSamples) i.toDouble() / attackSamples else 1.0
            val decay = exp(-t * 6.2)
            // Subtle warm overtone for a sleek acoustic bell texture.
            val wave = sin(2.0 * PI * freqHz * t) * 0.78 +
                sin(2.0 * PI * (freqHz * 2.0) * t) * 0.16 +
                sin(2.0 * PI * (freqHz * 3.0) * t) * 0.06
            val sample = wave * gain * attack * decay
            out[i] = (sample * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }
}
