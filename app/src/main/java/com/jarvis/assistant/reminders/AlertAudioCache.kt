package com.jarvis.assistant.reminders

import android.content.Context
import android.util.Log
import com.jarvis.assistant.data.local.CartesiaConfigStore
import com.jarvis.assistant.voice.tts.CartesiaHttpFetcher
import com.jarvis.assistant.voice.tts.CartesiaKeyFailover
import com.jarvis.assistant.voice.tts.DefaultCartesiaHttpFetcher
import com.jarvis.assistant.voice.tts.EmotionTuner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File

/**
 * Local disk cache of pre-synthesized reminder audio (raw 24 kHz pcm_s16le).
 *
 * Pre-generates BOTH stages ("Reminder sir, please <title>." and
 * "Second reminder sir, please <title>.") when an alert is created or edited,
 * so firing performs ZERO network calls and hits < 300 ms chime-to-speech gap.
 */
class AlertAudioCache(
    context: Context,
    private val cartesiaConfigStore: CartesiaConfigStore,
    private val fetcher: CartesiaHttpFetcher = DefaultCartesiaHttpFetcher(),
) {
    private val cacheDir = File(context.applicationContext.filesDir, "alert_audio").apply { mkdirs() }
    private val versionFile = File(cacheDir, ".cache_version")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        val currentVer = runCatching { versionFile.readText().trim().toInt() }.getOrDefault(0)
        if (currentVer < CACHE_VERSION) {
            cacheDir.listFiles()?.forEach { if (it.extension == "pcm") runCatching { it.delete() } }
            runCatching { versionFile.writeText(CACHE_VERSION.toString()) }
            Log.d(TAG, "Cleared old alert audio cache (upgraded $currentVer -> $CACHE_VERSION)")
        }
    }

    fun fileFor(alertId: String, stage: Int): File {
        val safe = alertId.replace(Regex("""[^A-Za-z0-9_-]"""), "_").take(48)
        return File(cacheDir, "${safe}_s$stage.pcm")
    }

    fun getCachedPcm(alertId: String, stage: Int): ByteArray? {
        val f = fileFor(alertId, stage)
        if (f.exists() && f.length() >= 64L) {
            return runCatching { f.readBytes() }.getOrNull()
        }
        return null
    }

    fun hasCachedAudio(alertId: String, stage: Int): Boolean {
        val f = fileFor(alertId, stage)
        return f.exists() && f.length() >= 64L
    }

    fun preCacheBothStages(alertId: String, title: String) {
        val cfg = cartesiaConfigStore.load()
        if (!cfg.hasAnyKey) return
        scope.launch {
            preCacheStage(alertId, 1, "Reminder sir, please $title.", cfg)
            preCacheStage(alertId, 2, "Second reminder sir, please $title.", cfg)
        }
    }

    private fun preCacheStage(
        alertId: String,
        stage: Int,
        spokenText: String,
        cfg: com.jarvis.assistant.data.local.CartesiaConfig,
    ) {
        val delivery = EmotionTuner.tuneFor(spokenText)
        val outcome = CartesiaKeyFailover.synthesizeWithFailover(
            config = cfg,
            transcript = spokenText,
            delivery = delivery,
            fetcher = fetcher,
        )
        val bytes = outcome.pcmBytes
        if (bytes != null && bytes.size >= 64) {
            val normalized = com.jarvis.assistant.voice.tts.PcmLoudnessNormalizer.normalizeAndLimit(bytes)
            runCatching {
                fileFor(alertId, stage).writeBytes(normalized)
                Log.d(TAG, "Cached normalized alert audio alert=$alertId stage=$stage (${normalized.size} bytes)")
            }.onFailure { err ->
                Log.w(TAG, "Failed writing cached alert audio: ${err.message}")
            }
        }
    }

    fun deleteForAlert(alertId: String) {
        runCatching { fileFor(alertId, 1).delete() }
        runCatching { fileFor(alertId, 2).delete() }
    }

    fun pruneUnused(activeIds: Set<String>) {
        val allowedNames = activeIds.flatMap { id ->
            listOf(fileFor(id, 1).name, fileFor(id, 2).name)
        }.toSet()
        cacheDir.listFiles()?.forEach { f ->
            if (f.name !in allowedNames) {
                runCatching { f.delete() }
            }
        }
    }

    private companion object {
        const val TAG = "JarvisAlertCache"
        const val CACHE_VERSION = 2
    }
}
