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
 * Cleans markdown/timestamps for speech only (leaving on-screen text intact),
 * prefers en-GB male voices over quality differences, and persists user selection.
 */
class AndroidTextToSpeechEngine(
    context: Context,
) : TextToSpeechEngine {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var initFailed = false
    private var installedEnglishVoices: List<Voice> = emptyList()
    private var selectedVoiceId: String? = null
    private var selectedVoiceLabel: String? = null
    private var pendingOnDone: (() -> Unit)? = null

    private val _isReady = MutableStateFlow(false)
    override val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    override val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<TtsVoiceOption>>(emptyList())
    override val availableVoices: StateFlow<List<TtsVoiceOption>> = _availableVoices.asStateFlow()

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
                        installedEnglishVoices = loadEnglishVoices(engine)
                        val savedId = prefs.getString(KEY_SELECTED_VOICE, null)
                        val savedVoice = installedEnglishVoices.firstOrNull { it.name == savedId }
                        val chosen = savedVoice ?: pickBestEnglishVoice(installedEnglishVoices)

                        if (chosen != null) {
                            engine.voice = chosen
                            selectedVoiceId = chosen.name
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

                        publishVoiceOptions()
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

    private fun loadEnglishVoices(engine: TextToSpeech): List<Voice> {
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        return voices
            .filter { voice ->
                voice.locale.language.equals("en", ignoreCase = true) &&
                    (voice.features?.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) != true)
            }
            .sortedByDescending { voice ->
                TtsVoiceRanker.score(
                    name = voice.name,
                    localeTag = voice.locale.toLanguageTag(),
                    quality = voice.quality,
                    isNetworkConnectionRequired = voice.isNetworkConnectionRequired,
                )
            }
    }

    private fun pickBestEnglishVoice(voices: List<Voice>): Voice? = voices.firstOrNull()

    private fun publishVoiceOptions() {
        _availableVoices.value = installedEnglishVoices.map { voice ->
            TtsVoiceOption(
                id = voice.name,
                label = formatPickerLabel(voice),
                localeTag = voice.locale.toLanguageTag(),
                isHighQuality = voice.quality >= Voice.QUALITY_HIGH,
                isSelected = voice.name == selectedVoiceId,
            )
        }
    }

    private fun formatVoiceLabel(voice: Voice): String {
        val locale = voice.locale.toLanguageTag()
        val quality = if (voice.quality >= Voice.QUALITY_HIGH) "HQ" else "STD"
        return "Android $locale ($quality)"
    }

    private fun formatPickerLabel(voice: Voice): String {
        val locale = voice.locale.toLanguageTag()
        val genderHint = when {
            TtsVoiceRanker.isMaleVoiceName(voice.name) -> "Male"
            TtsVoiceRanker.isFemaleVoiceName(voice.name) -> "Female"
            else -> "Voice"
        }
        val mode = if (voice.isNetworkConnectionRequired) "Online" else "Offline"
        val shortName = voice.name
            .substringAfterLast("-x-", voice.name)
            .substringBefore("-local")
            .substringBefore("-network")
        return "$locale · $genderHint ($shortName) · $mode"
    }

    override fun speak(text: String, onDone: () -> Unit) {
        val spoken = SpeechTextCleaner.cleanForSpeech(text)
        if (spoken.isEmpty()) {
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

            // Re-apply selected voice in case a preview temporarily switched it.
            installedEnglishVoices.firstOrNull { it.name == selectedVoiceId }?.let {
                engine.voice = it
            }

            pendingOnDone = onDone
            val utteranceId = UUID.randomUUID().toString()
            val result = engine.speak(spoken, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (result != TextToSpeech.SUCCESS) {
                pendingOnDone = null
                _isSpeaking.value = false
                onDone()
            } else {
                _isSpeaking.value = true
            }
        }
    }

    override fun selectVoice(voiceId: String) {
        mainHandler.post {
            val engine = tts ?: return@post
            val voice = installedEnglishVoices.firstOrNull { it.name == voiceId } ?: return@post
            engine.voice = voice
            selectedVoiceId = voice.name
            selectedVoiceLabel = formatVoiceLabel(voice)
            prefs.edit().putString(KEY_SELECTED_VOICE, voice.name).apply()
            publishVoiceOptions()
        }
    }

    override fun previewVoice(voiceId: String) {
        mainHandler.post {
            val engine = tts ?: return@post
            if (!_isReady.value) return@post
            val voice = installedEnglishVoices.firstOrNull { it.name == voiceId } ?: return@post
            engine.voice = voice
            pendingOnDone = null
            val utteranceId = UUID.randomUUID().toString()
            engine.speak(PREVIEW_PHRASE, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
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

    private companion object {
        const val PREFS_NAME = "jarvis_tts_prefs"
        const val KEY_SELECTED_VOICE = "selected_voice_id"
        const val PREVIEW_PHRASE = "Good evening, sir. All systems are ready."
    }
}
