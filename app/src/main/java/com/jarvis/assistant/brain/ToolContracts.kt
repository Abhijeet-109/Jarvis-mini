package com.jarvis.assistant.brain

/**
 * Stable v4.1.0 contracts so future Phase 3 ML models (MiniLM classifier, FunctionGemma planner)
 * plug straight into the router without changing executors, policy checks, or UI.
 */
data class Utterance(
    val hypotheses: List<String>,
    val locked: Boolean,
    val timeMs: Long = System.currentTimeMillis(),
) {
    val primary: String get() = hypotheses.firstOrNull().orEmpty()
}

data class ToolCall(
    val tool: String,
    val args: Map<String, Any?> = emptyMap(),
    val confidence: Float = 1.0f,
    val resolverId: String = "rules",
)

sealed interface Resolution {
    data class Match(val calls: List<ToolCall>) : Resolution
    data class Clarify(val question: String, val options: List<ToolCall> = emptyList()) : Resolution
    data object None : Resolution
}

sealed interface ToolResult {
    data class Success(val spoken: String) : ToolResult
    data class Failure(val reason: String, val spoken: String) : ToolResult
}

interface IntentResolver {
    val id: String
    fun isReady(): Boolean
    suspend fun resolve(u: Utterance): Resolution
}

interface ToolExecutor {
    val tool: String
    suspend fun execute(call: ToolCall): ToolResult
    suspend fun verify(call: ToolCall): Boolean = true
}

/**
 * Drop-in model slot interface implemented in Phase 3 by ONNX Runtime (MiniLM)
 * and LiteRT-LM (FunctionGemma 270M), or in unit tests by `FakeModelRuntime`.
 */
interface ModelRuntime {
    val modelType: String // "classifier" or "planner"
    val version: String
    fun isLoaded(): Boolean
    suspend fun load(): Boolean
    fun unload()
    suspend fun infer(utterance: Utterance): Resolution
}
