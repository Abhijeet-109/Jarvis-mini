package com.jarvis.assistant

import android.Manifest
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.WindowManager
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
import com.jarvis.assistant.feature.alerts.AlertsScreen
import com.jarvis.assistant.feature.history.HistoryScreen
import com.jarvis.assistant.feature.home.HomeScreen
import com.jarvis.assistant.feature.home.HomeViewModel
import com.jarvis.assistant.feature.settings.SettingsScreen
import com.jarvis.assistant.service.JarvisListeningService
import com.jarvis.assistant.service.JarvisNotificationHelper
import com.jarvis.assistant.ui.theme.JarvisTheme
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.HapticFeedbackConstants

/**
 * Single launcher Activity hosting the Acoustic Obsidian Compose UI,
 * 3-route navigation, runtime RECORD_AUDIO permission, and Phase 5 Settings.
 */
class MainActivity : ComponentActivity() {

    private lateinit var viewModel: HomeViewModel

    private val micPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            viewModel.onPermissionResult(granted)
            if (granted && viewModel.uiState.value.alwaysListeningEnabled) {
                startAlwaysListeningServiceIfPermitted()
            }
        }

    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // Start service even if notification denied on older behavior, though Android 13+ may hide it.
            if (hasMicPermission() && viewModel.uiState.value.alwaysListeningEnabled) {
                JarvisListeningService.start(this)
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Security: NEVER allow MainActivity (Settings, PINs, History) to show over the lock screen.
        // Only UnlockWakeActivity (zero UI, auto-finishing) turns on the screen during voice unlock.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(0xFF0F0F11.toInt()),
            navigationBarStyle = SystemBarStyle.dark(0xFF0F0F11.toInt()),
        )

        val appContainer = (application as JarvisApp).appContainer
        appContainer.voiceCoordinator.bindDeviceCallbacks(
            haptic = {
                window.decorView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            },
            requestOverlay = {
                if (!Settings.canDrawOverlays(this)) {
                    runCatching {
                        startActivity(
                            Intent(
                                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:$packageName"),
                            ),
                        )
                    }
                }
            },
            vibrate = { performReminderVibration() },
        )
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
                        onAlertsClick = { viewModel.navigateTo(JarvisRoute.ALERTS) },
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
                        onClearHistory = viewModel::clearHistory,
                    )
                    JarvisRoute.ALERTS -> AlertsScreen(
                        state = uiState,
                        onBackClick = { viewModel.navigateBack() },
                        onAddAlert = viewModel::addManualAlert,
                        onUpdateAlert = viewModel::updateAlert,
                        onToggleAlert = viewModel::toggleAlert,
                        onDeleteAlert = viewModel::deleteAlert,
                        onPreviewTone = viewModel::previewAlertTone,
                        onSaveDefaults = viewModel::saveAlertDefaults,
                    )
                    JarvisRoute.SETTINGS -> SettingsScreen(
                        state = uiState,
                        onBackClick = { viewModel.navigateBack() },
                        onOpenAlertsScreen = { viewModel.navigateTo(JarvisRoute.ALERTS) },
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
                        onSaveCartesiaConfig = viewModel::saveCartesiaConfig,
                        onPreviewCartesiaVoice = viewModel::previewCartesiaVoice,
                        onVoiceBoostChanged = viewModel::updateVoiceBoost,
                        onWakeSensitivityChanged = viewModel::updateWakeSensitivity,
                        onValidateWakePhrase = viewModel::validateWakePhrase,
                        onSaveWakePhrase = viewModel::saveWakePhrase,
                        onTestWakePhrase = viewModel::startPhraseTest,
                        onClearWakePhraseTest = viewModel::clearPhraseTestStatus,
                        onAlwaysListeningToggled = ::onAlwaysListeningToggled,
                        onBatteryOptimizationClick = ::openBatteryOptimizationSettings,
                        onReadDetailsWhenLockedToggled = viewModel::setReadDetailsWhenLocked,
                        onSaveBackendConfig = viewModel::saveBackendConfig,
                        onTestConnectionClick = viewModel::onTestConnectionClick,
                        onVersionLongPress = viewModel::unlockDevPreview,
                        onDismissNotice = viewModel::onDismissNotice,
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (::viewModel.isInitialized) {
            val km = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager
            if (km?.isKeyguardLocked == true && viewModel.uiState.value.currentRoute != JarvisRoute.HOME) {
                // Never leave sensitive Settings/PIN/Favorites screens exposed on lock transition.
                viewModel.navigateTo(JarvisRoute.HOME)
            }
            val granted = hasMicPermission()
            viewModel.onAppForegrounded(granted)
            // Resume foreground service ONLY from the visible Activity (Android 14+ rules).
            val resumeExtra = intent?.getBooleanExtra(JarvisNotificationHelper.EXTRA_RESUME_LISTENING, false) == true
            if (resumeExtra) {
                intent?.removeExtra(JarvisNotificationHelper.EXTRA_RESUME_LISTENING)
                if (granted) {
                    viewModel.setAlwaysListeningPreference(true)
                    startAlwaysListeningServiceIfPermitted()
                }
            }
        }
    }

    private fun onAlwaysListeningToggled(enabled: Boolean) {
        viewModel.setAlwaysListeningPreference(enabled)
        if (enabled) {
            if (!hasMicPermission()) {
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                return
            }
            startAlwaysListeningServiceIfPermitted()
        } else {
            JarvisListeningService.stop(this)
        }
    }

    private fun startAlwaysListeningServiceIfPermitted() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        JarvisListeningService.start(this)
    }

    private fun openBatteryOptimizationSettings() {
        try {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            openAppPermissionSettings()
        }
    }

    override fun onStop() {
        if (::viewModel.isInitialized) {
            viewModel.onAppBackgrounded()
        }
        super.onStop()
    }

    override fun onDestroy() {
        (application as? JarvisApp)?.appContainer?.voiceCoordinator?.unbindDeviceCallbacks()
        super.onDestroy()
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

    private fun performReminderVibration() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 180, 120, 220), -1))
        }
    }
}
