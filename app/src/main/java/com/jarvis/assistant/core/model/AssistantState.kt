package com.jarvis.assistant.core.model

/**
 * High-level runtime status of Jarvis.
 *
 * Only [INACTIVE] exists in Phase 1. Listening, transcribing, thinking,
 * speaking, and error states will be added alongside the voice pipeline.
 */
enum class AssistantStatus(val displayLabel: String) {
    INACTIVE("Inactive"),
}

/**
 * Immutable snapshot representing Jarvis's current state.
 */
data class AssistantState(
    val status: AssistantStatus = AssistantStatus.INACTIVE,
    val statusMessage: String = "Voice and automation features are not enabled yet.",
)
