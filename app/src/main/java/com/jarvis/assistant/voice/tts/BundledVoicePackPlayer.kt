package com.jarvis.assistant.voice.tts

import android.content.Context
import org.json.JSONObject
import java.util.Locale

/**
 * Loads pre-generated Cartesia (Benedict) PCM clips from `assets/voice_pack/`
 * and joins exact phrases, numbers (0-100), times, days, and months cleanly
 * with zero audible gaps via [VoicePackClipJoiner].
 */
class BundledVoicePackPlayer(context: Context) {
    private val assets = context.applicationContext.assets
    private val assetFiles: Set<String> by lazy {
        runCatching { assets.list(PACK_DIR)?.toSet().orEmpty() }.getOrDefault(emptySet())
    }
    private val textToKey: Map<String, String> by lazy { loadManifest() }
    // Pre-cached in memory so repeated Cartesia clips start immediately with zero disk I/O stalls.
    private val pcmCache = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    val availableClipCount: Int
        get() = textToKey.size

    fun hasClip(key: String): Boolean = "$key.pcm" in assetFiles

    fun loadClip(key: String): ByteArray? {
        pcmCache[key]?.let { return it }
        if (!hasClip(key)) return null
        val loaded = runCatching { assets.open("$PACK_DIR/$key.pcm").use { it.readBytes() } }.getOrNull()
        if (loaded != null && loaded.isNotEmpty()) {
            pcmCache[key] = loaded
        }
        return loaded
    }

    /**
     * Resolves an exact fixed phrase OR stitches a known template (volume/battery)
     * from bundled Cartesia clips. Returns null when dynamic text needs live Cartesia or Piper.
     */
    fun resolvePcmForText(rawText: String): ByteArray? {
        if (textToKey.isEmpty()) return null
        val cleaned = rawText.trim().lowercase(Locale.ROOT)
        textToKey[cleaned]?.let { key ->
            loadClip(key)?.let { return it }
        }

        // Stitch "Volume set to 70 percent, sir." / "Raised volume to 50 percent, sir."
        Regex("""^(volume set to|raised volume to|lowered volume to)\s+(\d{1,3})\s+percent,?\s*sir\.?$""")
            .matchEntire(cleaned)?.let { m ->
                val prefixKey = when (m.groupValues[1]) {
                    "raised volume to" -> "vol_raised_prefix"
                    "lowered volume to" -> "vol_lowered_prefix"
                    else -> "vol_set_prefix"
                }
                val num = m.groupValues[2].toIntOrNull()
                if (num != null && num in 0..100) {
                    val p = loadClip(prefixKey)
                    val n = loadClip("num_$num")
                    val s = loadClip("percent_sir")
                    if (p != null && n != null && s != null) {
                        return VoicePackClipJoiner.joinWithCrossfade(listOf(p, n, s))
                    }
                }
            }

        // Stitch "Battery is at 84 percent, sir." / "Battery is at 84 percent and charging, sir."
        Regex("""^battery is at\s+(\d{1,3})\s+percent(\s+and charging)?,?\s*sir\.?$""")
            .matchEntire(cleaned)?.let { m ->
                val num = m.groupValues[1].toIntOrNull()
                val charging = m.groupValues[2].isNotBlank()
                if (num != null && num in 0..100) {
                    val parts = buildList {
                        loadClip("battery_prefix")?.let(::add)
                        loadClip("num_$num")?.let(::add)
                        if (charging) {
                            loadClip("and_charging")?.let(::add)
                            loadClip("sir_suffix")?.let(::add)
                        } else {
                            loadClip("percent_sir")?.let(::add)
                        }
                    }
                    if (parts.size >= 3) {
                        return VoicePackClipJoiner.joinWithCrossfade(parts)
                    }
                }
            }

        return null
    }

    private fun loadManifest(): Map<String, String> = runCatching {
        val raw = assets.open("$PACK_DIR/manifest.json").bufferedReader().use { it.readText() }
        val json = JSONObject(raw)
        val map = mutableMapOf<String, String>()
        val keys = json.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val text = json.optString(k).trim().lowercase(Locale.ROOT)
            if (text.isNotBlank() && hasClip(k)) {
                map[text] = k
            }
        }
        map
    }.getOrDefault(emptyMap())

    private companion object {
        const val PACK_DIR = "voice_pack"
    }
}
