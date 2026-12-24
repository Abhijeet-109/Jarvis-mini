package com.jarvis.assistant.voice.tts

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * On-device neural TTS engine powered by `sherpa-onnx` + Piper `en_GB` male model
 * (e.g. `assets/piper-en-gb/model.onnx` + `tokens.txt` + `espeak-ng-data/`).
 *
 * Used strictly for:
 *  - Private text (contact names, saved addresses, call prompts) — NEVER leaves device.
 *  - Offline dynamic text when neither the bundled Cartesia pack nor reply cache hits.
 *
 * Completely replaces Android's robotic system [android.speech.tts.TextToSpeech].
 */
class SherpaOnnxPiperTtsEngine(
    context: Context,
) : TextToSpeechEngine {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var tts: OfflineTts? = null
    private var activeJob: Job? = null
    private var activeTrack: AudioTrack? = null

    private val modelInstalled: Boolean = runCatching {
        val files = appContext.assets.list(MODEL_DIR).orEmpty()
        files.contains("model.onnx") && files.contains("tokens.txt")
    }.getOrDefault(false)

    private val _isReady = MutableStateFlow(modelInstalled)
    override val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _availableVoices = MutableStateFlow(
        listOf(
            TtsVoiceOption(
                id = "piper_en_gb_alan",
                label = "Piper en-GB Male (On-device)",
                localeTag = "en-GB",
                isHighQuality = true,
                isSelected = true,
            ),
        ),
    )
    override val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

    override val displayName: String
        get() = if (modelInstalled) "Piper en-GB (On-device)" else "Piper model not bundled"

    override fun speak(text: String, onDone: () -> Unit) {
        val cleaned = SpeechTextCleaner.cleanForSpeech(text)
        if (cleaned.isEmpty() || !modelInstalled) {
            if (!modelInstalled) {
                Log.w(TAG, "Piper model not installed at assets/$MODEL_DIR — skipping Android TTS (removed by policy)")
            }
            onDone()
            return
        }
        stop()
        _isSpeaking.value = true
        activeJob = scope.launch {
            try {
                val engine = ensureEngine() ?: return@launch
                val audio = engine.generate(text = cleaned, sid = 0, speed = 0.96f)
                playFloats(audio.samples, audio.sampleRate)
            } catch (t: Throwable) {
                Log.e(TAG, "Piper synthesis failed: ${t.message}")
            } finally {
                _isSpeaking.value = false
                onDone()
            }
        }
    }

    override fun selectVoice(voiceId: String) = Unit

    override fun previewVoice(voiceId: String) {
        speak("Good evening, sir. On-device neural voice is active.") {}
    }

    override fun stop() {
        activeJob?.cancel()
        activeJob = null
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            runCatching { track.release() }
        }
        _isSpeaking.value = false
    }

    override fun shutdown() {
        stop()
        runCatching { tts?.release() }
        tts = null
        scope.cancel()
    }

    private fun ensureEngine(): OfflineTts? {
        tts?.let { return it }
        return runCatching {
            val config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = "$MODEL_DIR/model.onnx",
                        tokens = "$MODEL_DIR/tokens.txt",
                        dataDir = "$MODEL_DIR/espeak-ng-data",
                    ),
                    numThreads = 2,
                    provider = "cpu",
                ),
            )
            OfflineTts(assetManager = appContext.assets, config = config).also {
                tts = it
            }
        }.onFailure { err ->
            Log.e(TAG, "Failed to init Piper OfflineTts: ${err.message}")
        }.getOrNull()
    }

    private fun playFloats(samples: FloatArray, sampleRate: Int) {
        if (samples.isEmpty()) return
        val pcm = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val s = (samples[i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            pcm[i * 2] = (s.toInt() and 0xFF).toByte()
            pcm[i * 2 + 1] = ((s.toInt() shr 8) and 0xFF).toByte()
        }
        val normalized = PcmLoudnessNormalizer.normalizeAndLimit(pcm)
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return
        activeTrack = track
        try {
            track.play()
            track.write(normalized, 0, normalized.size)
        } finally {
            if (activeTrack === track) activeTrack = null
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private companion object {
        const val TAG = "JarvisPiper"
        const val MODEL_DIR = "piper-en-gb"
    }
}
