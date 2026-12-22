package com.jarvis.assistant.di

import com.jarvis.assistant.core.model.AssistantState

/**
 * Manual dependency container for the app.
 *
 * Keeps dependency wiring simple without annotation processors.
 * Voice engines, configuration storage, and the backend client will be
 * registered here in Phases 3–5.
 */
class AppContainer(
    val isDebugBuild: Boolean = false,
) {
    /** Honest initial state: Jarvis starts inactive with no fake mic/backend activity. */
    val initialAssistantState: AssistantState = AssistantState()
}
