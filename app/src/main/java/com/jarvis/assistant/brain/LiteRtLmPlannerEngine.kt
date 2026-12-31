package com.jarvis.assistant.brain

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * On-device Gemma 4 Ep3 Surgical runtime powered directly by Google AI Edge LiteRT-LM.
 *
 * Reads the `.litertlm` bundle from Jarvis's own external files dir first
 * (`/sdcard/Android/data/com.jarvis.assistant/files/models/` — zero storage permissions,
 * completely independent of AI Edge Gallery), falling back to `/sdcard/Download/`.
 *
 * Keeps the [Engine] and [Conversation] alive across turns so the ~1,240-token system
 * prompt KV-cache stays warm (~2.5-5.6 s per turn instead of re-prefilling ~22 s).
 */
class LiteRtLmPlannerEngine(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val mutex = Mutex()
    private var engine: Engine? = null
    private var conversation: Conversation? = null
    private var loadedModelPath: String? = null
    private var turnsInSession: Int = 0

    private val systemPrompt: String by lazy {
        runCatching {
            appContext.assets.open(SYSTEM_PROMPT_ASSET).bufferedReader().use { it.readText().trim() }
        }.getOrDefault("")
    }

    fun resolveModelFile(): File? {
        val candidates = buildList {
            appContext.getExternalFilesDir(null)?.let {
                add(File(it, "models/$MODEL_FILENAME"))
            }
            add(File(appContext.filesDir, "models/$MODEL_FILENAME"))
            add(File("/sdcard/Download/$MODEL_FILENAME"))
        }
        return candidates.firstOrNull { it.exists() && it.canRead() && it.length() > 100_000_000L }
    }

    val isModelPresent: Boolean
        get() = resolveModelFile() != null

    val isLoaded: Boolean
        get() = engine != null && conversation != null

    suspend fun ensureLoaded(): Boolean = withContext(Dispatchers.Default) {
        mutex.withLock {
            ensureLoadedLocked()
        }
    }

    private fun ensureLoadedLocked(): Boolean {
        val modelFile = resolveModelFile() ?: run {
            Log.w(TAG, "Model file not found: $MODEL_FILENAME")
            return false
        }
        if (engine != null && conversation != null && loadedModelPath == modelFile.absolutePath) {
            return true
        }
        closeLocked()
        return runCatching {
            Engine.setNativeMinLogSeverity(LogSeverity.ERROR)
            val cfg = EngineConfig(
                modelPath = modelFile.absolutePath,
                backend = Backend.CPU(),
            )
            val createdEngine = Engine(cfg)
            createdEngine.initialize()
            val convCfg = ConversationConfig(
                systemInstruction = if (systemPrompt.isNotBlank()) Contents.of(systemPrompt) else null,
                samplerConfig = SamplerConfig(
                    topK = 64,
                    topP = 1.0,
                    temperature = 0.0,
                ),
            )
            val createdConv = createdEngine.createConversation(convCfg)
            engine = createdEngine
            conversation = createdConv
            loadedModelPath = modelFile.absolutePath
            turnsInSession = 0
            Log.d(TAG, "LiteRT-LM loaded: ${modelFile.absolutePath}")
            true
        }.onFailure { err ->
            Log.e(TAG, "Failed to load LiteRT-LM model: ${err.message}", err)
            closeLocked()
        }.getOrDefault(false)
    }

    suspend fun infer(userText: String): ParsedModelOutput? = withContext(Dispatchers.Default) {
        val cleaned = userText.trim()
        if (cleaned.isEmpty()) return@withContext null
        mutex.withLock {
            if (!ensureLoadedLocked()) return@withLock null
            val conv = conversation ?: return@withLock null
            try {
                // Reset conversation periodically so KV-cache never overflows 2048 tokens on long sessions.
                if (turnsInSession >= MAX_TURNS_BEFORE_RESET) {
                    runCatching { conv.close() }
                    val eng = engine ?: return@withLock null
                    val convCfg = ConversationConfig(
                        systemInstruction = if (systemPrompt.isNotBlank()) Contents.of(systemPrompt) else null,
                        samplerConfig = SamplerConfig(
                            topK = 64,
                            topP = 1.0,
                            temperature = 0.0,
                        ),
                    )
                    conversation = eng.createConversation(convCfg)
                    turnsInSession = 0
                }
                val activeConv = conversation ?: return@withLock null
                val startMs = System.currentTimeMillis()
                val rawResponse = activeConv.sendMessage(cleaned).toString().trim()
                val elapsedMs = System.currentTimeMillis() - startMs
                turnsInSession++
                Log.d(TAG, "Gemma4 infer (${elapsedMs}ms): '$cleaned' -> '$rawResponse'")
                GemmaOutputParser.parse(rawResponse, cleaned)
            } catch (t: Throwable) {
                Log.e(TAG, "LiteRT-LM infer error: ${t.message}", t)
                closeLocked()
                null
            }
        }
    }

    fun unload() {
        runCatching {
            if (mutex.tryLock()) {
                try {
                    closeLocked()
                } finally {
                    mutex.unlock()
                }
            }
        }
    }

    private fun closeLocked() {
        runCatching { conversation?.close() }
        conversation = null
        runCatching { engine?.close() }
        engine = null
        loadedModelPath = null
        turnsInSession = 0
    }

    companion object {
        private const val TAG = "JarvisLLM"
        const val MODEL_FILENAME = "jarvis_v3_gemma4_ep3_surgical.litertlm"
        private const val SYSTEM_PROMPT_ASSET = "models/system_prompt_v2.txt"
        private const val MAX_TURNS_BEFORE_RESET = 10
    }
}
