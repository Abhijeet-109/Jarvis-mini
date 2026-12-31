package com.jarvis.assistant.voice.stt

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale

/**
 * Phase 3 baseline STT engine backed by Android's built-in [SpeechRecognizer].
 *
 * Prefers the on-device recognizer on Android 12+ (API 31+) when available,
 * falling back cleanly to the device's default recognition service.
 * All SpeechRecognizer calls are marshaled onto the main thread as required by Android.
 */
class AndroidSpeechToTextEngine(
    context: Context,
) : SpeechToTextEngine {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var activeCallback: ((SpeechToTextEvent) -> Unit)? = null
    private var lastPartialText: String = ""

    // Use the system's standard SpeechRecognizer first (same high-accuracy Google speech engine
    // used by Google/Indic voice typing) instead of forcing the tiny offline on-device pack.
    // Falls back to on-device recognizer only if the standard service is unavailable.
    private val hasStandardRecognizer: Boolean =
        SpeechRecognizer.isRecognitionAvailable(appContext)
    private val hasOnDevice: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
    private var useOnDeviceFallback: Boolean = !hasStandardRecognizer && hasOnDevice
    private var forceStandardRecognizer: Boolean = hasStandardRecognizer

    override val isAvailable: Boolean
        get() = hasStandardRecognizer || hasOnDevice

    override val displayName: String
        get() = when {
            hasStandardRecognizer && !useOnDeviceFallback -> "Google Speech (fast)"
            hasOnDevice -> "Android on-device"
            else -> "Unavailable"
        }

    var languageTag: String = Locale.getDefault().toLanguageTag()
    var commandSilenceTimeoutMs: Long = DEFAULT_COMMAND_SILENCE_MS
    var dictationMode: Boolean = false

    override fun startListening(onEvent: (SpeechToTextEvent) -> Unit) {
        mainHandler.post {
            if (!isAvailable) {
                onEvent(SpeechToTextEvent.Error("No speech recognition engine found on this device."))
                return@post
            }

            activeCallback = onEvent
            lastPartialText = ""

            val engine = ensureRecognizer()
            engine.setRecognitionListener(listener)

            val silenceMs = if (dictationMode) 1_800L else commandSilenceTimeoutMs.coerceIn(600L, 3_000L)
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                )
                val tag = languageTag.ifBlank { DEFAULT_LANGUAGE_TAG }
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, useOnDeviceFallback)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, MAX_HYPOTHESES)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, silenceMs + 250L)
            }

            runCatching {
                engine.startListening(intent)
            }.onFailure { err ->
                activeCallback?.invoke(
                    SpeechToTextEvent.Error(err.message ?: "Unable to start microphone listening."),
                )
                activeCallback = null
            }
        }
    }

    override fun stopListening() {
        mainHandler.post {
            runCatching { recognizer?.stopListening() }
        }
    }

    override fun cancel() {
        mainHandler.post {
            activeCallback = null
            lastPartialText = ""
            runCatching { recognizer?.cancel() }
        }
    }

    override fun destroy() {
        mainHandler.post {
            activeCallback = null
            lastPartialText = ""
            runCatching { recognizer?.destroy() }
            recognizer = null
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer {
        recognizer?.let { return it }
        val created = if (useOnDeviceFallback && hasOnDevice && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
        } else {
            SpeechRecognizer.createSpeechRecognizer(appContext)
        }
        recognizer = created
        return created
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            activeCallback?.invoke(SpeechToTextEvent.Ready)
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            // Android typically emits roughly -2 dB (quiet) to +10 dB (loud speech).
            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
            activeCallback?.invoke(SpeechToTextEvent.RmsChanged(normalized))
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() = Unit

        override fun onError(error: Int) {
            val cb = activeCallback ?: return

            // Auto-recover from Error 12/13 (ERROR_LANGUAGE_NOT_SUPPORTED / ERROR_LANGUAGE_UNAVAILABLE)
            // by switching from on-device pack to standard device SpeechRecognizer seamlessly.
            if ((error == 12 || error == 13) && !forceStandardRecognizer && SpeechRecognizer.isRecognitionAvailable(appContext)) {
                forceStandardRecognizer = true
                languageTag = Locale.getDefault().toLanguageTag()
                runCatching { recognizer?.destroy() }
                recognizer = null
                startListening(cb)
                return
            }

            activeCallback = null

            // If Android emitted a final-like partial before ERROR_NO_MATCH, avoid losing it.
            val fallback = lastPartialText.trim()
            lastPartialText = ""
            if (error == SpeechRecognizer.ERROR_NO_MATCH && fallback.isNotEmpty()) {
                cb(SpeechToTextEvent.FinalResult(fallback))
                return
            }

            val message = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                SpeechRecognizer.ERROR_CLIENT -> "Speech recognizer was interrupted."
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                -> "Speech service needs connectivity or an offline language pack."
                SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap to try again."
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy. Try again in a moment."
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                12 -> "Selected speech language is not supported on this device."
                13 -> "Speech language pack unavailable — switched to default."
                else -> "Speech recognition error ($error)."
            }
            cb(SpeechToTextEvent.Error(message))
        }

        override fun onResults(results: Bundle?) {
            val cb = activeCallback ?: return
            activeCallback = null
            val spoken = results
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
                .ifEmpty { lastPartialText.trim() }
            lastPartialText = ""

            if (spoken.isNotEmpty()) {
                cb(SpeechToTextEvent.FinalResult(spoken))
            } else {
                cb(SpeechToTextEvent.Error("Didn't catch that. Tap to try again."))
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                ?.trim()
                .orEmpty()
            if (partial.isNotEmpty()) {
                lastPartialText = partial
                activeCallback?.invoke(SpeechToTextEvent.PartialResult(partial))
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    companion object {
        const val DEFAULT_LANGUAGE_TAG = "en-IN"
        const val DEFAULT_COMMAND_SILENCE_MS = 1_250L
        const val MAX_HYPOTHESES = 5
    }
}
