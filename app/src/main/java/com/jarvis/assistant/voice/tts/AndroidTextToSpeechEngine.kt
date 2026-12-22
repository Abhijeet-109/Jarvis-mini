package com.jarvis.assistant.voice.tts

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

/**
 * Phase 3 baseline TTS engine backed by Android's built-in [TextToSpeech].
 *
 * Automatically selects the highest-quality calm English voice available on the
 * device (preferring British English en-GB for a refined Jarvis tone, then en-IN / en-US)
 * with gentler rate and pitch so it sounds less robotic than the default voice.
 */
class AndroidTextToSpeechEngine(
    context: Context,
) : TextToSpeechEngine {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var initFailed = false
    private var selectedVoiceLabel: String? = null
    private var pendingOnDone: (() -> Unit)? = null

    private val _isReady = MutableStateFlow(false)
    override val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    override val displayName: String
        get() = when {
            initFailed -> "Unavailable"
            _isReady.value -> selectedVoiceLabel ?: "Android built-in"
            else -> "Initializing"
        }

    init {
        tts = TextToSpeech(appContext) { status ->
            mainHandler.post {
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts
                    if (engine != null) {
                        val chosen = pickBestEnglishVoice(engine)
                        if (chosen != null) {
                            engine.voice = chosen
                            selectedVoiceLabel = formatVoiceLabel(chosen)
                        } else {
                            val langResult = engine.setLanguage(Locale.UK)
                            if (langResult == TextToSpeech.LANG_MISSING_DATA ||
                                langResult == TextToSpeech.LANG_NOT_SUPPORTED
                            ) {
                                engine.setLanguage(Locale.getDefault())
                            }
                            selectedVoiceLabel = "Android built-in"
                        }
                        // Slightly slower, deeper delivery sounds calmer and less synthetic.
                        engine.setSpeechRate(0.94f)
                        engine.setPitch(0.92f)
                        engine.setOnUtteranceProgressListener(progressListener)
                        _isReady.value = true
                    }
                } else {
                    initFailed = true
                    _isReady.value = false
                }
            }
        }
    }

    private fun pickBestEnglishVoice(engine: TextToSpeech): Voice? {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        if (voices.isEmpty()) return null

        val english = voices.filter { voice ->
            voice.locale.language.equals("en", ignoreCase = true) &&
                (voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true)
        }
        if (english.isEmpty()) return null

        return english.maxByOrNull { voice ->
            var score = 0
            // Prefer highest synthesis quality first.
            score += voice.quality * 10
            // Prefer local neural voices when available so replies work offline.
            if (!voice.isNetworkConnectionRequired) score += 250
            // Prefer refined British English, then Indian/US English.
            val tag = voice.locale.toLanguageTag().lowercase(Locale.ROOT)
            score += when {
                tag.startsWith("en-gb") -> 120
                tag.startsWith("en-in") -> 80
                tag.startsWith("en-us") -> 70
                else -> 40
            }
            // Google TTS commonly marks male-timbre voices in name hints (rjs/gbb/gbd/etc.).
            val lower = voice.name.lowercase(Locale.ROOT)
            if (lower.contains("male") || lower.contains("rjs") || lower.contains("gbd") || lower.contains("gbb")) {
                score += 60
            }
            score
        }
    }

    private fun formatVoiceLabel(voice: Voice): String {
        val locale = voice.locale.toLanguageTag()
        val quality = if (voice.quality >= Voice.QUALITY_HIGH) "HQ" else "STD"
        return "Android $locale ($quality)"
    }

    override fun speak(text: String, onDone: () -> Unit) {
        val clean = text.trim()
        if (clean.isEmpty()) {
            onDone()
            return
        }

        mainHandler.post {
            val engine = tts
            if (engine == null || !_isReady.value) {
                _isSpeaking.value = false
                onDone()
                return@post
            }

            pendingOnDone = onDone
            val utteranceId = UUID.randomUUID().toString()
            val result = engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (result != TextToSpeech.SUCCESS) {
                pendingOnDone = null
                _isSpeaking.value = false
                onDone()
            } else {
                _isSpeaking.value = true
            }
        }
    }

    override fun stop() {
        mainHandler.post {
            pendingOnDone = null
            _isSpeaking.value = false
            runCatching { tts?.stop() }
        }
    }

    override fun shutdown() {
        mainHandler.post {
            pendingOnDone = null
            _isSpeaking.value = false
            _isReady.value = false
            runCatching {
                tts?.stop()
                tts?.shutdown()
            }
            tts = null
        }
    }

    private val progressListener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            mainHandler.post { _isSpeaking.value = true }
        }

        override fun onDone(utteranceId: String?) {
            mainHandler.post {
                _isSpeaking.value = false
                val done = pendingOnDone
                pendingOnDone = null
                done?.invoke()
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) {
            onDone(utteranceId)
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            onDone(utteranceId)
        }
    }
}
