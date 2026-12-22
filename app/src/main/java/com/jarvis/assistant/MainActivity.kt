package com.jarvis.assistant

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jarvis.assistant.core.model.JarvisRoute
import com.jarvis.assistant.feature.history.HistoryScreen
import com.jarvis.assistant.feature.home.HomeScreen
import com.jarvis.assistant.feature.home.HomeViewModel
import com.jarvis.assistant.feature.settings.SettingsScreen
import com.jarvis.assistant.ui.theme.JarvisTheme

/**
 * Single launcher Activity hosting the Acoustic Obsidian Compose UI
 * and clean 3-route navigation (Home, History, Settings).
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0xFF0F0F11.toInt()),
            navigationBarStyle = SystemBarStyle.dark(0xFF0F0F11.toInt()),
        )

        val appContainer = (application as JarvisApp).appContainer

        setContent {
            JarvisTheme {
                val viewModel: HomeViewModel = viewModel(
                    factory = HomeViewModel.provideFactory(appContainer),
                )
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                BackHandler(
                    enabled = uiState.currentRoute != JarvisRoute.HOME ||
                        uiState.status != com.jarvis.assistant.core.model.AssistantStatus.INACTIVE,
                ) {
                    viewModel.navigateBack()
                }

                when (uiState.currentRoute) {
                    JarvisRoute.HOME -> HomeScreen(
                        state = uiState,
                        isDebugBuild = viewModel.isDebugBuild,
                        onHistoryClick = { viewModel.navigateTo(JarvisRoute.HISTORY) },
                        onSettingsClick = { viewModel.navigateTo(JarvisRoute.SETTINGS) },
                        onRequestListening = viewModel::onRequestListening,
                        onContinueWithTextOnly = viewModel::onContinueWithTextOnly,
                        onDismissActive = viewModel::onDismissActive,
                        onTextCommandAttempt = viewModel::onTextCommandAttempt,
                        onRetryConnection = viewModel::onRetryConnection,
                        onPreviewStateSelected = viewModel::applyPreviewState,
                        onPreviewAudioLevelChange = viewModel::setPreviewAudioLevel,
                        onTogglePreviewOffline = viewModel::togglePreviewOfflineBanner,
                    )
                    JarvisRoute.HISTORY -> HistoryScreen(
                        state = uiState,
                        onBackClick = { viewModel.navigateBack() },
                        onMicClick = { viewModel.onRequestListening() },
                        onSendAttempt = {
                            viewModel.navigateTo(JarvisRoute.HOME)
                            viewModel.onTextCommandAttempt()
                        },
                    )
                    JarvisRoute.SETTINGS -> SettingsScreen(
                        state = uiState,
                        onBackClick = { viewModel.navigateBack() },
                        onTestConnectionClick = {
                            viewModel.navigateTo(JarvisRoute.HOME)
                            viewModel.onTextCommandAttempt()
                        },
                    )
                }
            }
        }
    }
}
