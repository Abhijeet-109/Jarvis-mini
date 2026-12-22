package com.jarvis.assistant.feature.home

import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.di.AppContainer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeViewModelTest {

    @Test
    fun initialState_isInactive() = runTest {
        val viewModel = HomeViewModel()
        val state = viewModel.uiState.first()

        assertEquals(AssistantStatus.INACTIVE, state.status)
        assertEquals("Inactive", state.status.displayLabel)
    }

    @Test
    fun factory_createsViewModelFromAppContainer() = runTest {
        val container = AppContainer()
        val viewModel = HomeViewModel.provideFactory(container)
            .create(HomeViewModel::class.java)

        assertEquals(container.initialAssistantState, viewModel.uiState.first())
    }
}
