package com.jarvis.assistant.reminders

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class AlertTone(val label: String) {
    HARMONIC_BELL("Harmonic Bell"),
    SOFT_CHIME("Soft Chime"),
    PULSE_CHORD("Pulse Chord"),
}

/**
 * Refined, modern chimes synthesized in memory via [AudioTrack].
 * Designed to sound calm, executive, and unmistakable — not a harsh classic alarm.
 */
object TaskReminderChimePlayer {

    suspend fun play(
        urgent: Boolean,
        tone: AlertTone = AlertTone.HARMONIC_BELL,
    ) = withContext(Dispatchers.IO) {
        val sampleRate = 24_000
        val notes = when (tone) {
            AlertTone.HARMONIC_BELL -> if (urgent) {
                listOf(587.33 to 180, 739.99 to 180, 880.00 to 240, 1174.66 to 380)
            } else {
                listOf(440.00 to 180, 659.25 to 300)
            }
            AlertTone.SOFT_CHIME -> if (urgent) {
                listOf(523.25 to 220, 659.25 to 240, 783.99 to 360)
            } else {
                listOf(523.25 to 200, 659.25 to 260)
            }
            AlertTone.PULSE_CHORD -> if (urgent) {
                listOf(440.00 to 140, 554.37 to 140, 659.25 to 140, 880.00 to 360)
            } else {
                listOf(440.00 to 140, 659.25 to 220)
            }
        }

        val chunks = mutableListOf<ShortArray>()
        notes.forEachIndexed { idx, (freq, ms) ->
            chunks.add(generateBellTone(sampleRate, freq, ms, gain = if (urgent) 0.20 else 0.16))
            if (idx < notes.lastIndex) {
                chunks.add(ShortArray((sampleRate * 0.05).toInt()))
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
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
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
            Thread.sleep((pcm.size * 1000L / sampleRate) + 25L)
        } catch (_: Throwable) {
            // Non-critical chime; never crash receiver or ticker.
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
        val fadeSamples = (sampleRate * 0.010).toInt().coerceAtLeast(1)
        for (i in 0 until total) {
            val t = i.toDouble() / sampleRate
            val fadeIn = if (i < fadeSamples) i.toDouble() / fadeSamples else 1.0
            val fadeOut = if (i >= total - fadeSamples) {
                (total - 1 - i).coerceAtLeast(0).toDouble() / fadeSamples
            } else {
                1.0
            }
            val decay = exp(-t * 6.0)
            val wave = sin(2.0 * PI * freqHz * t) * 0.78 +
                sin(2.0 * PI * (freqHz * 2.0) * t) * 0.16 +
                sin(2.0 * PI * (freqHz * 3.0) * t) * 0.06
            val sample = wave * gain * fadeIn * fadeOut * decay
            out[i] = (sample * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return out
    }
}
