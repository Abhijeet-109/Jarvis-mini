package com.jarvis.assistant.voice.wakeword

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.KeywordSpotter
import com.k2fsa.sherpa.onnx.KeywordSpotterConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineStream
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * Offline keyword spotter powered by the official sherpa-onnx Android AAR
 * and the standard 3.3M int8 GigaSpeech Zipformer KWS model (~5.5 MB).
 *
 * Strict microphone contract: [stop] joins the audio reader thread and
 * releases [AudioRecord] synchronously before returning, guaranteeing the mic
 * is free before TTS or [android.speech.SpeechRecognizer] runs.
 */
class SherpaOnnxWakeWordEngine(
    context: Context,
) : WakeWordEngine {

    private val appContext = context.applicationContext
    private val stateLock = Any()
    private val runningFlag = AtomicBoolean(false)

    private var spotter: KeywordSpotter? = null
    private var activeSensitivity: Float = WakeSensitivityConfig.DEFAULT_SENSITIVITY
    private var workerThread: Thread? = null
    private var audioRecord: AudioRecord? = null
    private var restartCount: Int = 0

    private val tokenizer: WakePhraseTokenizer by lazy {
        runCatching {
            appContext.assets.open("$MODEL_DIR/bpe_vocab.tsv").bufferedReader().use {
                WakePhraseTokenizer.fromTsv(it.readText())
            }
        }.getOrElse {
            WakePhraseTokenizer(emptyMap())
        }
    }

    override val displayName: String = "sherpa-onnx offline"

    override val isAvailable: Boolean = runCatching {
        appContext.assets.list(MODEL_DIR)?.contains("tokens.txt") == true
    }.getOrDefault(false)

    override val isRunning: Boolean
        get() = runningFlag.get()

    override fun validatePhrase(phrase: String): WakePhraseResult =
        tokenizer.encodePhrase(phrase)

    @SuppressLint("MissingPermission")
    override fun start(
        sensitivity: Float,
        keywordsSpec: String,
        onEvent: (WakeWordEvent) -> Unit,
    ) {
        stop()

        if (!isAvailable) {
            Log.w(TAG, "Cannot start: KWS model assets missing")
            onEvent(WakeWordEvent.Error("Wake-word model files are missing."))
            return
        }

        val clamped = sensitivity.coerceIn(0f, 1f)
        val tuning = WakeSensitivityConfig.fromSlider(clamped)
        val activeSpec = keywordsSpec.ifBlank { WakePhraseTokenizer.DEFAULT_ENCODED_SPEC }
        runningFlag.set(true)

        val thread = Thread({
            var stream: OnlineStream? = null
            var recorder: AudioRecord? = null
            try {
                Log.d(
                    TAG,
                    "Starting KWS #%d sens=%.2f score=%.2f thr=%.2f spec=%s".format(
                        ++restartCount,
                        tuning.sensitivity,
                        tuning.keywordsScore,
                        tuning.keywordsThreshold,
                        activeSpec,
                    ),
                )
                val engine = ensureSpotter(clamped)
                stream = engine.createStream(activeSpec)

                val minBuffer = AudioRecord.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                if (minBuffer <= 0) {
                    onEvent(WakeWordEvent.Error("Microphone audio format is not supported."))
                    return@Thread
                }

                val bufferBytes = maxOf(minBuffer, CHUNK_SAMPLES * 2 * 4)
                val activeRecorder = createAudioRecord(bufferBytes)
                if (activeRecorder == null || activeRecorder.state != AudioRecord.STATE_INITIALIZED) {
                    Log.w(TAG, "AudioRecord failed to initialize")
                    onEvent(WakeWordEvent.Error("Could not open microphone for wake-word detection."))
                    return@Thread
                }

                recorder = activeRecorder
                synchronized(stateLock) {
                    audioRecord = activeRecorder
                }
                activeRecorder.startRecording()
                Log.d(TAG, "KWS AudioRecord active")

                val shortBuffer = ShortArray(CHUNK_SAMPLES)
                val floatBuffer = FloatArray(CHUNK_SAMPLES)
                var lastLevelEmitNs = 0L
                var lastHeartbeatNs = System.nanoTime()
                var maxRmsSinceBeat = 0f
                var chunksSinceBeat = 0

                while (runningFlag.get()) {
                    val read = activeRecorder.read(shortBuffer, 0, shortBuffer.size)
                    if (read < 0) {
                        if (runningFlag.get()) {
                            Log.w(TAG, "AudioRecord read error: $read")
                            onEvent(WakeWordEvent.Error("Microphone read failed ($read)."))
                        }
                        break
                    }
                    if (read == 0) continue

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val s = shortBuffer[i] / 32768.0f
                        floatBuffer[i] = s
                        sumSq += s * s
                    }
                    val rms = sqrt(sumSq / read).toFloat()
                    if (rms > maxRmsSinceBeat) maxRmsSinceBeat = rms
                    chunksSinceBeat++

                    val nowNs = System.nanoTime()
                    if (nowNs - lastHeartbeatNs > HEARTBEAT_INTERVAL_NS) {
                        Log.d(
                            TAG,
                            "KWS heartbeat chunks=%d maxRms=%.4f sens=%.2f restart=%d".format(
                                chunksSinceBeat,
                                maxRmsSinceBeat,
                                tuning.sensitivity,
                                restartCount,
                            ),
                        )
                        lastHeartbeatNs = nowNs
                        maxRmsSinceBeat = 0f
                        chunksSinceBeat = 0
                    }
                    if (nowNs - lastLevelEmitNs > LEVEL_EMIT_INTERVAL_NS) {
                        lastLevelEmitNs = nowNs
                        onEvent(WakeWordEvent.AudioLevel((rms * 6f).coerceIn(0f, 1f)))
                    }

                    val chunk = if (read == floatBuffer.size) floatBuffer else floatBuffer.copyOf(read)
                    stream.acceptWaveform(chunk, SAMPLE_RATE)

                    while (runningFlag.get() && engine.isReady(stream)) {
                        engine.decode(stream)
                        val result = engine.getResult(stream)
                        if (result.keyword.isNotBlank()) {
                            val detectedKeyword = result.keyword.trim()
                            Log.d(TAG, "Wake keyword detected: $detectedKeyword (rms=%.3f)".format(rms))
                            engine.reset(stream)

                            val continued = sampleContinuedSpeech(activeRecorder, shortBuffer)
                            Log.d(TAG, "One-breath continuedSpeech=$continued; releasing mic")

                            runningFlag.set(false)
                            releaseRecorder(activeRecorder)
                            recorder = null
                            synchronized(stateLock) {
                                audioRecord = null
                            }

                            onEvent(
                                WakeWordEvent.Detected(
                                    keyword = detectedKeyword,
                                    continuedSpeech = continued,
                                ),
                            )
                            return@Thread
                        }
                    }
                }
            } catch (t: Throwable) {
                if (runningFlag.get()) {
                    Log.e(TAG, "KWS loop failed", t)
                    onEvent(WakeWordEvent.Error(t.message ?: "Wake-word engine failed."))
                }
            } finally {
                runningFlag.set(false)
                releaseRecorder(recorder)
                synchronized(stateLock) {
                    if (audioRecord === recorder) {
                        audioRecord = null
                    }
                }
                runCatching { stream?.release() }
                Log.d(TAG, "KWS thread stopped & mic released")
            }
        }, "jarvis-kws-thread")

        synchronized(stateLock) {
            workerThread = thread
        }
        thread.start()
    }

    override fun stop() {
        val wasRunning = runningFlag.getAndSet(false)
        val threadToJoin: Thread?
        val recorderToStop: AudioRecord?
        synchronized(stateLock) {
            threadToJoin = workerThread
            workerThread = null
            recorderToStop = audioRecord
        }
        runCatching { recorderToStop?.stop() }
        if (threadToJoin != null && threadToJoin !== Thread.currentThread()) {
            runCatching { threadToJoin.join(1_500L) }
        }
        releaseRecorder(recorderToStop)
        synchronized(stateLock) {
            if (audioRecord === recorderToStop) {
                audioRecord = null
            }
        }
        if (wasRunning) {
            Log.d(TAG, "KWS stop() completed")
        }
    }

    override fun updateSensitivity(sensitivity: Float) {
        val clamped = sensitivity.coerceIn(0f, 1f)
        // Stop & join worker thread before releasing native spotter (prevents ONNX use-after-free).
        stop()
        synchronized(stateLock) {
            activeSensitivity = clamped
            runCatching { spotter?.release() }
            spotter = null
        }
        Log.d(TAG, "Sensitivity invalidated spotter; new=%.2f".format(clamped))
    }

    override fun release() {
        stop()
        synchronized(stateLock) {
            runCatching { spotter?.release() }
            spotter = null
        }
    }

    private fun ensureSpotter(sensitivity: Float): KeywordSpotter {
        synchronized(stateLock) {
            val existing = spotter
            if (existing != null && kotlin.math.abs(sensitivity - activeSensitivity) < 0.005f) {
                return existing
            }
            runCatching { existing?.release() }
            val tuning = WakeSensitivityConfig.fromSlider(sensitivity)
            val config = KeywordSpotterConfig(
                featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = "$MODEL_DIR/encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                        decoder = "$MODEL_DIR/decoder-epoch-12-avg-2-chunk-16-left-64.onnx",
                        joiner = "$MODEL_DIR/joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx",
                    ),
                    tokens = "$MODEL_DIR/tokens.txt",
                    numThreads = 2,
                    provider = "cpu",
                    modelType = "zipformer2",
                ),
                maxActivePaths = 4,
                keywordsFile = "$MODEL_DIR/keywords.txt",
                keywordsScore = tuning.keywordsScore,
                keywordsThreshold = tuning.keywordsThreshold,
                numTrailingBlanks = 2,
            )
            val created = KeywordSpotter(
                assetManager = appContext.assets,
                config = config,
            )
            spotter = created
            activeSensitivity = sensitivity
            return created
        }
    }

    private fun sampleContinuedSpeech(recorder: AudioRecord, buf: ShortArray): Boolean {
        var voicedChunks = 0
        repeat(CONTINUED_SPEECH_CHUNKS) {
            if (!runningFlag.get()) return false
            val read = runCatching { recorder.read(buf, 0, buf.size) }.getOrDefault(0)
            if (read <= 0) return false
            var sumSq = 0.0
            for (i in 0 until read) {
                val s = buf[i] / 32768.0f
                sumSq += s * s
            }
            val rms = sqrt(sumSq / read).toFloat()
            if (rms >= CONTINUED_SPEECH_RMS_THRESHOLD) {
                voicedChunks++
            }
        }
        return voicedChunks >= 2
    }

    @SuppressLint("MissingPermission")
    private fun createAudioRecord(bufferBytes: Int): AudioRecord? {
        val sources = intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
        )
        for (source in sources) {
            val candidate = runCatching {
                AudioRecord(
                    source,
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    bufferBytes,
                )
            }.getOrNull()
            if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                return candidate
            }
            runCatching { candidate?.release() }
        }
        return null
    }

    private fun releaseRecorder(recorder: AudioRecord?) {
        if (recorder == null) return
        runCatching {
            if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                recorder.stop()
            }
        }
        runCatching { recorder.release() }
    }

    private companion object {
        const val TAG = "JarvisKWS"
        const val MODEL_DIR = "sherpa-kws"
        const val SAMPLE_RATE = 16_000
        const val CHUNK_SAMPLES = 1_280
        const val LEVEL_EMIT_INTERVAL_NS = 70_000_000L
        const val HEARTBEAT_INTERVAL_NS = 5_000_000_000L
        const val CONTINUED_SPEECH_CHUNKS = 2
        const val CONTINUED_SPEECH_RMS_THRESHOLD = 0.030f
    }
}
