package com.jarvis.assistant.voice.tts

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.audiofx.LoudnessEnhancer
import android.util.Log
import com.jarvis.assistant.data.local.CartesiaConfig
import com.jarvis.assistant.data.local.CartesiaConfigStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.sqrt

sealed interface CartesiaFetchResult {
    data class Success(val pcmBytes: ByteArray) : CartesiaFetchResult
    data class QuotaOrAuthError(val code: Int) : CartesiaFetchResult
    data class TransientError(val message: String) : CartesiaFetchResult
}

/**
 * Pure HTTP client abstraction for Cartesia TTS bytes endpoint, enabling unit-tested failover.
 */
fun interface CartesiaHttpFetcher {
    fun fetchPcm(
        apiKey: String,
        config: CartesiaConfig,
        transcript: String,
        delivery: VoiceDelivery,
        volume: Float,
    ): CartesiaFetchResult
}

class DefaultCartesiaHttpFetcher : CartesiaHttpFetcher {
    override fun fetchPcm(
        apiKey: String,
        config: CartesiaConfig,
        transcript: String,
        delivery: VoiceDelivery,
        volume: Float,
    ): CartesiaFetchResult {
        var conn: HttpURLConnection? = null
        return try {
            val payload = JSONObject()
                .put("model_id", config.modelId)
                .put("transcript", transcript)
                .put("language", "en")
                .put("voice", JSONObject().put("mode", "id").put("id", config.voiceId))
                .put(
                    "output_format",
                    JSONObject()
                        .put("container", "raw")
                        .put("encoding", "pcm_s16le")
                        .put("sample_rate", CartesiaTextToSpeechEngine.SAMPLE_RATE),
                )
                .put(
                    "generation_config",
                    JSONObject()
                        .put("emotion", delivery.emotion)
                        .put("speed", delivery.speed.toDouble())
                        .put("volume", volume.toDouble()),
                )
                .toString()

            conn = (URL(ENDPOINT_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $apiKey")
                setRequestProperty("X-API-Key", apiKey)
                setRequestProperty("Cartesia-Version", config.apiVersion)
                setRequestProperty("Content-Type", "application/json")
            }

            conn.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            when {
                code in 200..299 -> {
                    val out = ByteArrayOutputStream()
                    conn.inputStream.use { input ->
                        val buf = ByteArray(4096)
                        while (true) {
                            val n = input.read(buf)
                            if (n <= 0) break
                            out.write(buf, 0, n)
                        }
                    }
                    val bytes = out.toByteArray()
                    if (bytes.isEmpty()) {
                        CartesiaFetchResult.TransientError("Cartesia returned empty audio.")
                    } else {
                        CartesiaFetchResult.Success(bytes)
                    }
                }
                code == 401 || code == 402 || code == 403 || code == 429 -> {
                    CartesiaFetchResult.QuotaOrAuthError(code)
                }
                else -> CartesiaFetchResult.TransientError("Cartesia HTTP $code")
            }
        } catch (e: Exception) {
            CartesiaFetchResult.TransientError(e.message ?: "Cartesia network error")
        } finally {
            conn?.disconnect()
        }
    }

    companion object {
        const val ENDPOINT_URL = "https://api.cartesia.ai/tts/bytes"
    }
}

/**
 * Pure key-failover selector so primary -> backup -> Android TTS fallback is unit-testable.
 */
object CartesiaKeyFailover {
    enum class ActiveSource(val label: String) {
        PRIMARY("Cartesia · Primary"),
        BACKUP("Cartesia · Backup"),
        FALLBACK_ANDROID("Android offline"),
    }

    data class AttemptOutcome(
        val pcmBytes: ByteArray?,
        val source: ActiveSource,
    )

    fun synthesizeWithFailover(
        config: CartesiaConfig,
        transcript: String,
        delivery: VoiceDelivery,
        fetcher: CartesiaHttpFetcher,
        volume: Float = 1.35f,
    ): AttemptOutcome {
        val keys = buildList {
            if (config.primaryApiKey.isNotBlank()) add(ActiveSource.PRIMARY to config.primaryApiKey.trim())
            if (config.backupApiKey.isNotBlank()) add(ActiveSource.BACKUP to config.backupApiKey.trim())
        }
        for ((source, key) in keys) {
            when (val res = fetcher.fetchPcm(key, config, transcript, delivery, volume)) {
                is CartesiaFetchResult.Success -> return AttemptOutcome(res.pcmBytes, source)
                is CartesiaFetchResult.QuotaOrAuthError -> continue
                is CartesiaFetchResult.TransientError -> {
                    // Retry transient network blips once on the same key before switching voices/fallback.
                    runCatching { Thread.sleep(300L) }
                    val retry = fetcher.fetchPcm(key, config, transcript, delivery, volume)
                    if (retry is CartesiaFetchResult.Success) {
                        return AttemptOutcome(retry.pcmBytes, source)
                    }
                    continue
                }
            }
        }
        return AttemptOutcome(null, ActiveSource.FALLBACK_ANDROID)
    }
}

/**
 * Hybrid TTS engine using Cartesia Sonic (natural calm British butler voice with
 * primary -> backup API-key failover) and seamless fallback to Android's offline TTS.
 *
 * Emits real-time PCM audio amplitude via [liveAmplitude] while playing so the
 * 3D particle sphere responds to actual speech energy.
 */
class CartesiaTextToSpeechEngine(
    private val fallback: TextToSpeechEngine,
    private val configStore: CartesiaConfigStore,
    private val boostPrefs: VoiceBoostPreferences? = null,
    private val voicePack: BundledVoicePackPlayer? = null,
    private val replyCache: PersistentReplyCache? = null,
    private val fetcher: CartesiaHttpFetcher = DefaultCartesiaHttpFetcher(),
) : TextToSpeechEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var activeJob: Job? = null
    @Volatile
    private var activeTrack: AudioTrack? = null
    @Volatile
    private var activeEnhancer: LoudnessEnhancer? = null
    private val utteranceGen = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var currentBoost: Float = boostPrefs?.loadBoost() ?: VoiceBoostMath.DEFAULT_BOOST

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _liveAmplitude = MutableStateFlow(0f)
    val liveAmplitude: StateFlow<Float> = _liveAmplitude.asStateFlow()

    private val _activeSourceLabel = MutableStateFlow(initialSourceLabel())
    val activeSourceLabel: StateFlow<String> = _activeSourceLabel.asStateFlow()

    override val isReady: StateFlow<Boolean> = MutableStateFlow(true).also { readyFlow ->
        scope.launch {
            fallback.isReady.collect { fbReady ->
                readyFlow.value = fbReady || configStore.load().hasAnyKey
            }
        }
    }.asStateFlow()

    override val availableVoices: StateFlow<List<TtsVoiceOption>>
        get() = fallback.availableVoices

    override val displayName: String
        get() {
            val cfg = configStore.load()
            if (!cfg.hasAnyKey) return fallback.displayName
            val presetName = CartesiaConfig.PRESETS
                .firstOrNull { it.voiceId.equals(cfg.voiceId, ignoreCase = true) }
                ?.name ?: "Custom"
            return "Cartesia · $presetName"
        }

    fun reloadConfig() {
        _activeSourceLabel.value = initialSourceLabel()
    }

    fun updateVoiceBoost(boost: Float) {
        val clamped = boost.coerceIn(0f, 1f)
        currentBoost = clamped
        boostPrefs?.saveBoost(clamped)
        runCatching {
            activeEnhancer?.setTargetGain(VoiceBoostMath.loudnessGainMb(clamped))
        }
    }

    fun getVoiceBoost(): Float = currentBoost

    /**
     * Plays pre-cached raw PCM bytes immediately with ZERO network call.
     * When [useAlarmStream] is true, routes through [AudioAttributes.USAGE_ALARM] with
     * loudness normalization + soft peak limiter so alert speech matches chime loudness.
     */
    fun playCachedPcm(
        pcmBytes: ByteArray,
        useAlarmStream: Boolean = false,
        onFirstAudioWritten: (() -> Unit)? = null,
        onDone: () -> Unit,
    ) {
        stop()
        val myGen = utteranceGen.incrementAndGet()
        _isSpeaking.value = true
        activeJob = scope.launch {
            val prepared = if (useAlarmStream) {
                PcmLoudnessNormalizer.normalizeAndLimit(pcmBytes)
            } else {
                pcmBytes
            }
            playPcmWithAmplitude(
                pcmBytes = prepared,
                onFirstAudioWritten = onFirstAudioWritten,
                useAlarmStream = useAlarmStream,
                alreadyNormalized = useAlarmStream,
            )
            if (utteranceGen.get() == myGen) {
                _liveAmplitude.value = 0f
                _isSpeaking.value = false
                onDone()
            }
        }
    }

    override fun speak(text: String, onDone: () -> Unit) {
        val cleaned = SpeechTextCleaner.cleanForSpeech(text)
        if (cleaned.isEmpty()) {
            onDone()
            return
        }

        stop()
        val myGen = utteranceGen.incrementAndGet()

        // 1. Bundled Cartesia voice pack (instant, offline, zero credit spend)
        val packPcm = voicePack?.resolvePcmForText(cleaned)
        if (packPcm != null) {
            _activeSourceLabel.value = "Benedict · Pack"
            _isSpeaking.value = true
            activeJob = scope.launch {
                playPcmWithAmplitude(packPcm, onFirstAudioWritten = null, alreadyNormalized = true)
                if (utteranceGen.get() == myGen) {
                    _liveAmplitude.value = 0f
                    _isSpeaking.value = false
                    onDone()
                }
            }
            return
        }

        // 2. Saved live Cartesia reply cache (instant, offline, zero credit spend)
        val cachedReplyPcm = replyCache?.get(cleaned)
        if (cachedReplyPcm != null) {
            _activeSourceLabel.value = "Benedict · Cached"
            _isSpeaking.value = true
            activeJob = scope.launch {
                playPcmWithAmplitude(cachedReplyPcm, onFirstAudioWritten = null, alreadyNormalized = true)
                if (utteranceGen.get() == myGen) {
                    _liveAmplitude.value = 0f
                    _isSpeaking.value = false
                    onDone()
                }
            }
            return
        }

        val cfg = configStore.load()
        if (!cfg.hasAnyKey) {
            _activeSourceLabel.value = fallback.displayName
            fallback.speak(text, onDone)
            return
        }

        val delivery = EmotionTuner.tuneFor(text)
        val cartesiaVol = VoiceBoostMath.cartesiaVolume(currentBoost)
        _isSpeaking.value = true

        activeJob = scope.launch {
            val outcome = CartesiaKeyFailover.synthesizeWithFailover(
                config = cfg,
                transcript = cleaned,
                delivery = delivery,
                fetcher = fetcher,
                volume = cartesiaVol,
            )
            if (utteranceGen.get() != myGen) return@launch
            _activeSourceLabel.value = outcome.source.label

            if (outcome.pcmBytes == null) {
                Log.w(TAG, "Cartesia unavailable/exhausted; falling back to on-device Piper (no Android TTS)")
                _liveAmplitude.value = 0f
                _isSpeaking.value = false
                fallback.speak(text, onDone)
                return@launch
            }

            // Save every live Cartesia reply for future offline/instant reuse.
            replyCache?.put(cleaned, outcome.pcmBytes)
            playPcmWithAmplitude(outcome.pcmBytes, onFirstAudioWritten = null)
            if (utteranceGen.get() == myGen) {
                _liveAmplitude.value = 0f
                _isSpeaking.value = false
                onDone()
            }
        }
    }

    fun previewCartesia(onStatus: (String) -> Unit) {
        val cfg = configStore.load()
        val phrase = "Good evening, sir. All systems are operating within normal parameters."
        if (!cfg.hasAnyKey) {
            onStatus("No Cartesia key set — playing Android fallback voice.")
            fallback.speak(phrase) {}
            return
        }
        onStatus("Synthesizing preview...")
        speak(phrase) {
            onStatus("Played via ${_activeSourceLabel.value}")
        }
    }

    override fun selectVoice(voiceId: String) = fallback.selectVoice(voiceId)

    override fun previewVoice(voiceId: String) = fallback.previewVoice(voiceId)

    override fun stop() {
        utteranceGen.incrementAndGet()
        activeJob?.cancel()
        activeJob = null
        val enh = activeEnhancer
        activeEnhancer = null
        runCatching { enh?.enabled = false }
        runCatching { enh?.release() }
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            runCatching { track.release() }
        }
        _liveAmplitude.value = 0f
        _isSpeaking.value = false
        fallback.stop()
    }

    override fun shutdown() {
        stop()
        scope.cancel()
        fallback.shutdown()
    }

    private fun playPcmWithAmplitude(
        pcmBytes: ByteArray,
        onFirstAudioWritten: (() -> Unit)?,
        useAlarmStream: Boolean = false,
        alreadyNormalized: Boolean = false,
    ) {
        val minBuf = AudioTrack.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(CHUNK_BYTES * 2)

        val usage = if (useAlarmStream) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_ASSISTANT
        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(usage)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(minBuf)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull() ?: return

        activeTrack = track
        if (useAlarmStream) {
            val volScale = VoiceBoostMath.alertVolumeScale(boostPrefs?.loadAlertVolume() ?: VoiceBoostMath.DEFAULT_ALERT_VOLUME)
            runCatching { track.setVolume(volScale) }
        }
        // Do NOT stack LoudnessEnhancer onto already-normalized PCM (prevents distortion/tearing).
        val gainMb = when {
            alreadyNormalized -> 0
            useAlarmStream -> 0
            else -> VoiceBoostMath.loudnessGainMb(currentBoost)
        }
        val enhancer = if (gainMb > 0) {
            runCatching {
                LoudnessEnhancer(track.audioSessionId).apply {
                    setTargetGain(gainMb)
                    enabled = true
                }
            }.getOrNull()
        } else {
            null
        }
        activeEnhancer = enhancer

        try {
            track.play()
            var offset = 0
            var notifiedFirst = false
            while (offset < pcmBytes.size && activeTrack === track) {
                val len = minOf(CHUNK_BYTES, pcmBytes.size - offset)
                val written = track.write(pcmBytes, offset, len)
                if (written <= 0) break
                if (!notifiedFirst) {
                    notifiedFirst = true
                    onFirstAudioWritten?.invoke()
                }

                // Compute real RMS amplitude from pcm_s16le samples for the 3D particle sphere.
                var sumSq = 0.0
                val sampleCount = written / 2
                var i = offset
                while (i + 1 < offset + written) {
                    val lo = pcmBytes[i].toInt() and 0xFF
                    val hi = pcmBytes[i + 1].toInt()
                    val sample = ((hi shl 8) or lo).toShort() / 32768.0
                    sumSq += sample * sample
                    i += 2
                }
                if (sampleCount > 0) {
                    val rms = sqrt(sumSq / sampleCount).toFloat()
                    _liveAmplitude.value = (rms * 3.8f).coerceIn(0f, 1f)
                }
                offset += written
            }
            // Wait for AudioTrack playback head to drain completely before releasing (prevents tail clipping).
            val totalFrames = (pcmBytes.size / 2).toLong()
            val drainDeadlineMs = System.currentTimeMillis() + 2_000L
            while (activeTrack === track && System.currentTimeMillis() < drainDeadlineMs) {
                val head = runCatching { track.playbackHeadPosition.toLong() and 0xFFFFFFFFL }.getOrDefault(totalFrames)
                if (head >= totalFrames) break
                Thread.sleep(20L)
            }
        } catch (_: Throwable) {
            // Cancelled or interrupted cleanly.
        } finally {
            if (activeEnhancer === enhancer) activeEnhancer = null
            runCatching { enhancer?.enabled = false }
            runCatching { enhancer?.release() }
            if (activeTrack === track) activeTrack = null
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun initialSourceLabel(): String = when {
        configStore.load().hasPrimaryKey -> CartesiaKeyFailover.ActiveSource.PRIMARY.label
        configStore.load().hasBackupKey -> CartesiaKeyFailover.ActiveSource.BACKUP.label
        else -> CartesiaKeyFailover.ActiveSource.FALLBACK_ANDROID.label
    }

    companion object {
        private const val TAG = "JarvisCartesia"
        const val SAMPLE_RATE = 24_000
        // ~40 ms chunk size (24000 * 0.04 * 2 bytes) for crisp real-time particle reactivity.
        private const val CHUNK_BYTES = 1_920
    }
}
