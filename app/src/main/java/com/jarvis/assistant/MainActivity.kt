package com.jarvis.assistant

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.core.model.JarvisRoute
import com.jarvis.assistant.feature.history.HistoryScreen
import com.jarvis.assistant.feature.home.HomeScreen
import com.jarvis.assistant.feature.home.HomeViewModel
import com.jarvis.assistant.feature.settings.SettingsScreen
import com.jarvis.assistant.ui.theme.JarvisTheme

/**
 * Single launcher Activity hosting the Acoustic Obsidian Compose UI,
 * 3-route navigation, runtime RECORD_AUDIO permission, and Phase 5 Settings.
 */
class MainActivity : ComponentActivity() {

    private lateinit var viewModel: HomeViewModel

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            viewModel.onPermissionResult(granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0xFF0F0F11.toInt()),
            navigationBarStyle = SystemBarStyle.dark(0xFF0F0F11.toInt()),
        )

        val appContainer = (application as JarvisApp).appContainer
        viewModel = ViewModelProvider(
            this,
            HomeViewModel.provideFactory(appContainer),
        )[HomeViewModel::class.java]
        viewModel.syncMicrophonePermission(hasMicPermission())

        setContent {
            JarvisTheme {
                val uiState by viewModel.uiState.collectAsStateWithLifecycle()

                BackHandler(
                    enabled = uiState.currentRoute != JarvisRoute.HOME ||
                        uiState.status == AssistantStatus.WAKE_DETECTED ||
                        uiState.status == AssistantStatus.LISTENING ||
                        uiState.status == AssistantStatus.PROCESSING ||
                        uiState.status == AssistantStatus.SPEAKING ||
                        uiState.isPreviewMode,
                ) {
                    viewModel.navigateBack()
                }

                when (uiState.currentRoute) {
                    JarvisRoute.HOME -> HomeScreen(
                        state = uiState,
                        isDebugBuild = viewModel.isDebugBuild,
                        onHistoryClick = { viewModel.navigateTo(JarvisRoute.HISTORY) },
                        onSettingsClick = { viewModel.navigateTo(JarvisRoute.SETTINGS) },
                        onRequestListening = {
                            if (viewModel.onRequestListening()) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onEnableWakeWord = {
                            if (!hasMicPermission()) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            } else {
                                viewModel.setWakeWordEnabled(true)
                            }
                        },
                        onStopListening = viewModel::onStopListening,
                        onContinueWithTextOnly = viewModel::onContinueWithTextOnly,
                        onDismissActive = viewModel::onDismissActive,
                        onOpenAppPermissions = ::openAppPermissionSettings,
                        onTextCommandSubmitted = viewModel::onTextCommandSubmitted,
                        onDismissNotice = viewModel::onDismissNotice,
                        onPreviewStateSelected = viewModel::applyPreviewState,
                        onPreviewAudioLevelChange = viewModel::setPreviewAudioLevel,
                        onTogglePreviewOffline = viewModel::togglePreviewOfflineBanner,
                    )
                    JarvisRoute.HISTORY -> HistoryScreen(
                        state = uiState,
                        onBackClick = { viewModel.navigateBack() },
                        onMicClick = {
                            if (viewModel.onRequestListening()) {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onSendCommand = viewModel::onTextCommandSubmitted,
                    )
                    JarvisRoute.SETTINGS -> SettingsScreen(
                        state = uiState,
                        onBackClick = { viewModel.navigateBack() },
                        onPermissionRowClick = {
                            if (hasMicPermission()) {
                                openAppPermissionSettings()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        },
                        onSttRowClick = ::openVoiceInputSettings,
                        onSelectTtsVoice = viewModel::selectTtsVoice,
                        onPreviewTtsVoice = viewModel::previewTtsVoice,
                        onWakeSensitivityChanged = viewModel::updateWakeSensitivity,
                        onSaveBackendConfig = viewModel::saveBackendConfig,
                        onTestConnectionClick = viewModel::onTestConnectionClick,
                        onDismissNotice = viewModel::onDismissNotice,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::viewModel.isInitialized) {
            viewModel.onAppForegrounded(hasMicPermission())
        }
    }

    override fun onStop() {
        if (::viewModel.isInitialized) {
            viewModel.onAppBackgrounded()
        }
        super.onStop()
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun openAppPermissionSettings() {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", packageName, null)
        }
        startActivity(intent)
    }

    private fun openVoiceInputSettings() {
        val voiceIntent = Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
        try {
            startActivity(voiceIntent)
        } catch (_: ActivityNotFoundException) {
            try {
                startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
            } catch (_: ActivityNotFoundException) {
                viewModel.onVoiceInputSettingsUnavailable()
            }
        }
    }
}
