package com.jarvis.assistant.brain

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

data class ModelManifestEntry(
    val fileName: String,
    val version: String,
    val sha256: String,
    val labelsFile: String,
    val vocabFile: String,
    val type: String, // "classifier" or "planner"
)

/**
 * Reads `files/models/manifest.json` so Phase 3 MiniLM / FunctionGemma models
 * drop in via Settings -> Models -> "Import model" with zero code changes.
 */
class ModelStore(private val modelsDir: File) {
    fun listInstalled(): List<ModelManifestEntry> = runCatching {
        val manifestFile = File(modelsDir, "manifest.json")
        if (!manifestFile.exists()) return emptyList()
        val arr = JSONObject(manifestFile.readText()).optJSONArray("models") ?: return emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    ModelManifestEntry(
                        fileName = o.optString("fileName"),
                        version = o.optString("version"),
                        sha256 = o.optString("sha256"),
                        labelsFile = o.optString("labelsFile"),
                        vocabFile = o.optString("vocabFile"),
                        type = o.optString("type"),
                    ),
                )
            }
        }
    }.getOrDefault(emptyList())
}

/**
 * Lazy-loading IntentResolver backed by a pluggable [ModelRuntime].
 * Safely returns `isReady() == false` when no model is installed.
 */
open class ModelSlotResolver(
    override val id: String,
    private val runtime: ModelRuntime?,
) : IntentResolver {
    private var lastUsedMs: Long = 0L

    override fun isReady(): Boolean = runtime != null

    override suspend fun resolve(u: Utterance): Resolution {
        val r = runtime ?: return Resolution.None
        return withContext(Dispatchers.Default) {
            try {
                if (!r.isLoaded() && !r.load()) {
                    return@withContext Resolution.None
                }
                lastUsedMs = System.currentTimeMillis()
                r.infer(u)
            } catch (_: Throwable) {
                Resolution.None
            }
        }
    }

    fun unloadIfIdle(nowMs: Long = System.currentTimeMillis(), idleMs: Long = 120_000L) {
        if (runtime?.isLoaded() == true && nowMs - lastUsedMs >= idleMs) {
            runtime.unload()
        }
    }
}

class ClassifierResolver(runtime: ModelRuntime? = null) : ModelSlotResolver("classifier", runtime)
class PlannerResolver(runtime: ModelRuntime? = null) : ModelSlotResolver("planner", runtime)

/**
 * Deterministic brain router matching the architecture spec:
 * Rules -> CorrectionMemory -> Classifier -> Planner -> n8n fallback.
 *
 * Confidence thresholds:
 *  - >= 0.85: execute immediately
 *  - 0.55..0.85: ask one yes/no clarifying question
 *  - < 0.55: fall through to next resolver
 * "stop" / "cancel" always wins immediately.
 */
class BrainRouter(
    private val resolvers: List<IntentResolver>,
    private val autoExecuteThreshold: Float = 0.85f,
    private val clarifyThreshold: Float = 0.55f,
) {
    suspend fun route(u: Utterance): Resolution {
        val primaryLower = u.primary.trim().lowercase()
        if (primaryLower == "stop" || primaryLower == "cancel") {
            return Resolution.Match(listOf(ToolCall(tool = "stop", confidence = 1.0f, resolverId = "override")))
        }
        for (resolver in resolvers) {
            if (!resolver.isReady()) continue
            when (val res = resolver.resolve(u)) {
                is Resolution.Match -> {
                    val topConf = res.calls.minOfOrNull { it.confidence } ?: 0f
                    return when {
                        topConf >= autoExecuteThreshold -> res
                        topConf >= clarifyThreshold -> {
                            val label = res.calls.first().tool.replace('_', ' ')
                            Resolution.Clarify("Did you mean $label, sir?", res.calls)
                        }
                        else -> continue
                    }
                }
                is Resolution.Clarify -> return res
                Resolution.None -> continue
            }
        }
        return Resolution.None
    }
}
