package com.jarvis.assistant.voice.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.sin

/**
 * Generates a subtle, warm two-note wake chime in memory via [AudioTrack].
 * Zero external audio assets required.
 */
class JarvisChimePlayer {

    suspend fun playWakeChime(shortMode: Boolean = false) = withContext(Dispatchers.IO) {
        val sampleRate = 24_000
        val pcm = if (shortMode) {
            generateTone(sampleRate, freqHz = 659.25, durationMs = 75, gain = 0.22)
        } else {
            val first = generateTone(sampleRate, freqHz = 523.25, durationMs = 70, gain = 0.20)
            val gap = ShortArray((sampleRate * 0.025).toInt())
            val second = generateTone(sampleRate, freqHz = 659.25, durationMs = 95, gain = 0.22)
            first + gap + second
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
            val sleepMs = (pcm.size * 1000L / sampleRate) + 25L
            Thread.sleep(sleepMs)
        } catch (_: Throwable) {
            // Non-critical earcon; never break the voice pipeline.
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun generateTone(
        sampleRate: Int,
        freqHz: Double,
        durationMs: Int,
        gain: Double,
    ): ShortArray {
        val total = (sampleRate * durationMs) / 1000
        val out = ShortArray(total)
        val fadeSamples = (sampleRate * 0.012).toInt().coerceAtLeast(1)
        for (i in 0 until total) {
            val env = when {
                i < fadeSamples -> i.toDouble() / fadeSamples
                i > total - fadeSamples -> (total - i).toDouble() / fadeSamples
                else -> 1.0
            }
            val sample = sin(2.0 * PI * freqHz * i / sampleRate) * gain * env
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(
                Short.MIN_VALUE.toInt(),
                Short.MAX_VALUE.toInt(),
            ).toShort()
        }
        return out
    }
}
