package com.jarvis.assistant.feature.home

import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.core.model.JarvisRoute
import com.jarvis.assistant.di.AppContainer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeViewModelTest {

    @Test
    fun initialState_isHonestInactive() = runTest {
        val viewModel = HomeViewModel()
        val state = viewModel.uiState.first()

        assertEquals(JarvisRoute.HOME, state.currentRoute)
        assertEquals(AssistantStatus.INACTIVE, state.status)
        assertFalse(state.alwaysListeningEnabled)
        assertFalse(state.microphonePermissionGranted)
        assertFalse(state.backendConfigured)
        assertFalse(state.sttConfigured)
        assertFalse(state.ttsConfigured)
        assertTrue(state.history.isEmpty())
    }

    @Test
    fun factory_wiresDebugFlagFromAppContainer() = runTest {
        val container = AppContainer(isDebugBuild = true)
        val viewModel = HomeViewModel.provideFactory(container)
            .create(HomeViewModel::class.java)

        assertTrue(viewModel.isDebugBuild)
        assertEquals(container.initialAssistantState, viewModel.uiState.first())
    }

    @Test
    fun navigationAndBack_returnsToHome() = runTest {
        val viewModel = HomeViewModel()
        viewModel.navigateTo(JarvisRoute.SETTINGS)
        assertEquals(JarvisRoute.SETTINGS, viewModel.uiState.first().currentRoute)

        assertTrue(viewModel.navigateBack())
        assertEquals(JarvisRoute.HOME, viewModel.uiState.first().currentRoute)
        assertFalse(viewModel.navigateBack())
    }

    @Test
    fun requestListening_transitionsToPermissionRequiredHonestly() = runTest {
        val viewModel = HomeViewModel()
        viewModel.onRequestListening()
        val state = viewModel.uiState.first()

        assertEquals(AssistantStatus.PERMISSION_REQUIRED, state.status)
        assertFalse(state.alwaysListeningEnabled)
    }

    @Test
    fun previewState_isBlockedWhenNotDebugBuild() = runTest {
        val releaseVm = HomeViewModel(isDebugBuild = false)
        releaseVm.applyPreviewState(AssistantStatus.LISTENING)
        assertEquals(AssistantStatus.INACTIVE, releaseVm.uiState.first().status)
    }

    @Test
    fun previewState_switchesAllBlobStatesInDebugBuild() = runTest {
        val debugVm = HomeViewModel(isDebugBuild = true)
        for (status in listOf(
            AssistantStatus.IDLE,
            AssistantStatus.LISTENING,
            AssistantStatus.PROCESSING,
            AssistantStatus.SPEAKING,
            AssistantStatus.PERMISSION_REQUIRED,
            AssistantStatus.INACTIVE,
        )) {
            debugVm.applyPreviewState(status)
            assertEquals(status, debugVm.uiState.first().status)
        }
    }
}
