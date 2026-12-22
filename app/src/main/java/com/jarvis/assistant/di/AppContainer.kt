package com.jarvis.assistant.di

import com.jarvis.assistant.core.model.AssistantState

/**
 * Manual dependency container for the app.
 *
 * Keeps dependency wiring simple in Phase 1 without annotation processors.
 * Voice engines, configuration storage, and the backend client will be
 * registered here in later phases.
 */
class AppContainer {
    /** Initial state provided to screens when the app starts. */
    val initialAssistantState: AssistantState = AssistantState()
}
