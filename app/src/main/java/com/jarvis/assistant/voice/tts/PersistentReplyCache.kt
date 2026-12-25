package com.jarvis.assistant.voice.tts

import android.content.Context
import java.io.File
import java.security.MessageDigest
import java.util.Locale

/**
 * Persistent disk cache saving every live Cartesia reply (24 kHz pcm_s16le)
 * so repeated phrases play instantaneously offline with zero extra credit spend.
 */
class PersistentReplyCache(context: Context) {
    private val cacheDir = File(context.applicationContext.filesDir, "reply_cache").apply { mkdirs() }
    private val versionFile = File(cacheDir, ".cache_version")

    init {
        val currentVer = runCatching { versionFile.readText().trim().toInt() }.getOrDefault(0)
        if (currentVer < CACHE_VERSION) {
            cacheDir.listFiles()?.forEach { if (it.extension == "pcm") runCatching { it.delete() } }
            runCatching { versionFile.writeText(CACHE_VERSION.toString()) }
        }
    }

    fun get(normalizedText: String): ByteArray? {
        val file = fileFor(normalizedText)
        if (!file.exists() || file.length() < 64L) return null
        return runCatching { file.readBytes() }.getOrNull()
    }

    fun put(normalizedText: String, pcmBytes: ByteArray) {
        if (pcmBytes.size < 64) return
        val file = fileFor(normalizedText)
        runCatching {
            file.writeBytes(PcmLoudnessNormalizer.normalizeAndLimit(pcmBytes))
        }
        pruneIfNeeded()
    }

    fun cachedCount(): Int = cacheDir.listFiles()?.count { it.extension == "pcm" } ?: 0

    private fun fileFor(text: String): File {
        val key = sha256(text.trim().lowercase(Locale.ROOT)).take(24)
        return File(cacheDir, "$key.pcm")
    }

    private fun pruneIfNeeded(maxFiles: Int = 250) {
        val files = cacheDir.listFiles()?.filter { it.extension == "pcm" } ?: return
        if (files.size <= maxFiles) return
        files.sortedBy { it.lastModified() }
            .take(files.size - maxFiles)
            .forEach { runCatching { it.delete() } }
    }

    private fun sha256(input: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private companion object {
        const val CACHE_VERSION = 2
    }
}
