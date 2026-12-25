package com.jarvis.assistant.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.core.model.AssistantState
import com.jarvis.assistant.data.local.CartesiaConfig
import com.jarvis.assistant.ui.components.BellIcon
import com.jarvis.assistant.ui.components.ChevronRightIcon
import com.jarvis.assistant.ui.components.InlineStatusStrip
import com.jarvis.assistant.ui.components.JarvisSubTopBar
import com.jarvis.assistant.ui.components.LinkIcon
import com.jarvis.assistant.ui.components.MicOutlineIcon
import com.jarvis.assistant.ui.components.StatusDot
import com.jarvis.assistant.ui.components.VoiceWaveIcon
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.BurnishedAmber
import com.jarvis.assistant.ui.theme.DimSlate
import com.jarvis.assistant.ui.theme.GraphiteElevated
import com.jarvis.assistant.ui.theme.HairlineRule
import com.jarvis.assistant.ui.theme.MutedAsh
import com.jarvis.assistant.ui.theme.MutedSage
import com.jarvis.assistant.ui.theme.MutedSignalRed
import com.jarvis.assistant.ui.theme.ObsidianCanvas
import com.jarvis.assistant.voice.wakeword.WakePhraseResult
import com.jarvis.assistant.voice.wakeword.WakePhraseTokenizer

private enum class SettingsSubPage(val title: String) {
    ROOT("Settings"),
    VOICE("Voice & Boost"),
    WAKE("Wake & Listening"),
    CONNECTION("Connection"),
    FAVORITES("Favourite Contacts"),
    BLOCKED_APPS("Blocked Apps"),
    UNLOCK_PINS("Unlock & Security PIN"),
    SETUP("Setup Checklist"),
}

/**
 * Polished Acoustic Obsidian Settings with live status header, icon rows,
 * sub-screens (Voice, Wake, Alerts shortcut, Connection), Voice boost slider,
 * and hidden long-press version toggle for DEV PREVIEW STATES.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    state: AssistantState,
    onBackClick: () -> Unit,
    onOpenAlertsScreen: () -> Unit = {},
    onPermissionRowClick: () -> Unit,
    onSttRowClick: () -> Unit,
    onSelectTtsVoice: (String) -> Unit,
    onPreviewTtsVoice: (String) -> Unit,
    onSaveCartesiaConfig: (primaryKey: String?, backupKey: String?, voiceId: String, modelId: String) -> Unit = { _, _, _, _ -> },
    onPreviewCartesiaVoice: () -> Unit = {},
    onVoiceBoostChanged: (Float) -> Unit = {},
    onWakeSensitivityChanged: (Float) -> Unit,
    onValidateWakePhrase: (String) -> WakePhraseResult = {
        WakePhraseResult(it, listOf(WakePhraseTokenizer.DEFAULT_ENCODED_SPEC))
    },
    onSaveWakePhrase: (String) -> WakePhraseResult = {
        WakePhraseResult(it, listOf(WakePhraseTokenizer.DEFAULT_ENCODED_SPEC))
    },
    onTestWakePhrase: (String?) -> Unit = {},
    onClearWakePhraseTest: () -> Unit = {},
    onAlwaysListeningToggled: (Boolean) -> Unit,
    onBatteryOptimizationClick: () -> Unit,
    onReadDetailsWhenLockedToggled: (Boolean) -> Unit,
    onSaveBackendConfig: (endpointUrl: String, headerName: String, authToken: String?) -> Unit,
    onTestConnectionClick: () -> Unit,
    onVersionLongPress: () -> Unit = {},
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var subPage by remember { mutableStateOf(SettingsSubPage.ROOT) }
    var showEndpointDialog by remember { mutableStateOf(false) }
    var showAuthDialog by remember { mutableStateOf(false) }
    var showTtsVoiceDialog by remember { mutableStateOf(false) }
    var showRealmeGuideDialog by remember { mutableStateOf(false) }
    var showWakePhraseDialog by remember { mutableStateOf(false) }
    var showCartesiaDialog by remember { mutableStateOf(false) }

    BackHandler(enabled = subPage != SettingsSubPage.ROOT) {
        subPage = SettingsSubPage.ROOT
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        if (!state.noticeBanner.isNullOrBlank()) {
            InlineStatusStrip(
                message = state.noticeBanner,
                actionLabel = "Dismiss",
                onActionClick = onDismissNotice,
            )
        }

        JarvisSubTopBar(
            title = subPage.title,
            onBackClick = {
                if (subPage != SettingsSubPage.ROOT) subPage = SettingsSubPage.ROOT else onBackClick()
            },
        )

        if (subPage == SettingsSubPage.BLOCKED_APPS) {
            // Dedicated LazyColumn outside verticalScroll eliminates all scroll & toggle lag.
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                BlockedAppsSubPage()
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                when (subPage) {
                SettingsSubPage.ROOT -> {
                    // Live 3-pill status header (Listening, Backend, Voice)
                    StatusHeaderCard(state = state)

                    Spacer(modifier = Modifier.height(18.dp))
                    SectionEyebrow("CORE CONTROLS")
                    SettingsGroup {
                        SettingIconRow(
                            icon = { VoiceWaveIcon(tint = BurnishedAmber, size = 18.dp) },
                            title = "Voice & Boost",
                            subtitle = "${state.ttsEngineLabel} · Boost ${(state.voiceBoost * 100).toInt()}%",
                            onClick = { subPage = SettingsSubPage.VOICE },
                        )
                        GroupDivider()
                        SettingIconRow(
                            icon = { MicOutlineIcon(tint = BurnishedAmber, size = 18.dp) },
                            title = "Wake & Listening",
                            subtitle = if (state.alwaysListeningEnabled) "Always-listening · \"${state.wakePhrase}\"" else "Tap to configure wake word",
                            onClick = { subPage = SettingsSubPage.WAKE },
                        )
                        GroupDivider()
                        SettingIconRow(
                            icon = { BellIcon(tint = BurnishedAmber, size = 18.dp) },
                            title = "Alerts",
                            subtitle = "${state.activeRemindersCount} active · ${state.defaultAlertTone.label}",
                            onClick = onOpenAlertsScreen,
                        )
                        GroupDivider()
                        SettingIconRow(
                            icon = { LinkIcon(tint = BurnishedAmber, size = 18.dp) },
                            title = "Connection",
                            subtitle = state.backendStatusLabel,
                            onClick = { subPage = SettingsSubPage.CONNECTION },
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    SectionEyebrow("DEVICE & PRIVACY")
                    SettingsGroup {
                        SettingRow(
                            title = "Favourite Contacts",
                            subtitle = "Pin aliases like \"Mom\" to exact numbers (on-device)",
                            trailing = {
                                Text("Manage", style = MaterialTheme.typography.labelMedium, color = MutedSage)
                                Spacer(modifier = Modifier.width(6.dp))
                                ChevronRightIcon(tint = DimSlate)
                            },
                            onClick = { subPage = SettingsSubPage.FAVORITES },
                        )
                        GroupDivider()
                        SettingRow(
                            title = "Blocked Apps",
                            subtitle = "Toggle which apps J.A.R.V.I.S can open",
                            trailing = {
                                Text("Toggles", style = MaterialTheme.typography.labelMedium, color = BurnishedAmber)
                                Spacer(modifier = Modifier.width(6.dp))
                                ChevronRightIcon(tint = DimSlate)
                            },
                            onClick = { subPage = SettingsSubPage.BLOCKED_APPS },
                        )
                        GroupDivider()
                        SettingRow(
                            title = "Unlock & Security PIN",
                            subtitle = "Screen Lock PIN, App Lock PIN & Accessibility",
                            trailing = {
                                Text("PINs", style = MaterialTheme.typography.labelMedium, color = BurnishedAmber)
                                Spacer(modifier = Modifier.width(6.dp))
                                ChevronRightIcon(tint = DimSlate)
                            },
                            onClick = { subPage = SettingsSubPage.UNLOCK_PINS },
                        )
                        GroupDivider()
                        SettingRow(
                            title = "Setup Checklist",
                            subtitle = "Fix missing Android permissions in one tap",
                            trailing = {
                                Text("Check", style = MaterialTheme.typography.labelMedium, color = MutedSage)
                                Spacer(modifier = Modifier.width(6.dp))
                                ChevronRightIcon(tint = DimSlate)
                            },
                            onClick = { subPage = SettingsSubPage.SETUP },
                        )
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    SectionEyebrow("APP INFO")
                    SettingsGroup {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = onVersionLongPress,
                                )
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("J.A.R.V.I.S Version", style = MaterialTheme.typography.bodyMedium, color = AlabasterBone)
                                val gapNote = state.lastChimeToSpeechGapMs?.let { " · Alert gap ${it} ms" }.orEmpty()
                                Text(
                                    text = "Alerts active: ${state.activeRemindersCount}$gapNote",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = DimSlate,
                                )
                            }
                            Text(
                                text = state.appVersionLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = BurnishedAmber,
                            )
                        }
                    }
                    if (state.devPreviewUnlocked) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Developer preview unlocked on Home screen.",
                            style = MaterialTheme.typography.labelSmall,
                            color = BurnishedAmber,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }

                SettingsSubPage.VOICE -> {
                    SectionEyebrow("NATURAL VOICE (CARTESIA)")
                    SettingsGroup {
                        val activePreset = CartesiaConfig.PRESETS
                            .firstOrNull { it.voiceId.equals(state.cartesiaVoiceId, ignoreCase = true) }
                            ?.name ?: "Custom"
                        SettingRow(
                            title = "Butler voice & failover keys",
                            subtitle = "$activePreset (${state.cartesiaModelId}) · ${state.cartesiaActiveSource}",
                            onClick = { showCartesiaDialog = true },
                            trailing = {
                                ValueChevron(
                                    text = when {
                                        state.cartesiaPrimaryKeySet && state.cartesiaBackupKeySet -> "2 keys"
                                        state.cartesiaPrimaryKeySet || state.cartesiaBackupKeySet -> "1 key"
                                        else -> "Fallback"
                                    },
                                    isConfigured = state.cartesiaPrimaryKeySet || state.cartesiaBackupKeySet,
                                )
                            },
                        )
                        GroupDivider()
                        var boostDraft by remember(state.voiceBoost) { mutableStateOf(state.voiceBoost) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Voice boost", style = MaterialTheme.typography.bodyMedium, color = AlabasterBone)
                                Text("${(boostDraft * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = BurnishedAmber)
                            }
                            Slider(
                                value = boostDraft,
                                onValueChange = { boostDraft = it },
                                onValueChangeFinished = { onVoiceBoostChanged(boostDraft) },
                                colors = SliderDefaults.colors(
                                    thumbColor = BurnishedAmber,
                                    activeTrackColor = BurnishedAmber,
                                    inactiveTrackColor = HairlineRule,
                                ),
                            )
                            Text(
                                text = "Applies Cartesia gain (up to 1.5x) + mild LoudnessEnhancer without changing pitch or system volume.",
                                style = MaterialTheme.typography.labelSmall,
                                color = DimSlate,
                            )
                        }
                        GroupDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = state.cartesiaPreviewStatus ?: "Voice Pack → Reply Cache → Live Cartesia → On-device Piper",
                                style = MaterialTheme.typography.bodySmall,
                                color = MutedAsh,
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, HairlineRule, RoundedCornerShape(8.dp))
                                    .clickable(onClick = onPreviewCartesiaVoice)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text("Preview", style = MaterialTheme.typography.bodySmall, color = BurnishedAmber)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    SectionEyebrow("OFFLINE FALLBACK & PRIVACY")
                    SettingsGroup {
                        SettingRow(
                            title = "On-device Piper fallback",
                            subtitle = "Private names & offline speech (Android TTS removed)",
                            onClick = { showTtsVoiceDialog = true },
                            trailing = { ValueChevron(text = "Voices", isConfigured = state.ttsConfigured) },
                        )
                        GroupDivider()
                        SettingRow(
                            title = "Read details when locked",
                            subtitle = "Off by default: skips reading tasks or finance details while locked",
                            trailing = {
                                Switch(
                                    checked = state.readDetailsWhenLocked,
                                    onCheckedChange = onReadDetailsWhenLockedToggled,
                                    colors = amberSwitchColors(),
                                )
                            },
                        )
                    }
                }

                SettingsSubPage.WAKE -> {
                    SectionEyebrow("ALWAYS-LISTENING & PHRASES")
                    SettingsGroup {
                        val serviceSubtitle = when {
                            state.backgroundServiceRunning && state.backgroundServicePaused -> "Paused · tap Resume in notification"
                            state.backgroundServiceRunning -> "Running in background"
                            state.alwaysListeningEnabled -> "Enabled · starts when app opens"
                            else -> "Listen for \"Jarvis\" with screen off"
                        }
                        SettingRow(
                            title = "Always-listening mode",
                            subtitle = serviceSubtitle,
                            trailing = {
                                Switch(
                                    checked = state.alwaysListeningEnabled,
                                    onCheckedChange = onAlwaysListeningToggled,
                                    colors = amberSwitchColors(),
                                )
                            },
                        )
                        GroupDivider()
                        SettingRow(
                            title = "Wake phrase",
                            subtitle = "Presets, custom phrase, or live test",
                            onClick = {
                                onClearWakePhraseTest()
                                showWakePhraseDialog = true
                            },
                            trailing = { ValueChevron(text = state.wakePhrase, isConfigured = state.wakeWordReady) },
                        )
                        GroupDivider()
                        var sensitivityDraft by remember(state.wakeSensitivity) { mutableStateOf(state.wakeSensitivity) }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Wake sensitivity", style = MaterialTheme.typography.bodyMedium, color = AlabasterBone)
                                Text("${(sensitivityDraft * 100).toInt()}%", style = MaterialTheme.typography.labelMedium, color = BurnishedAmber)
                            }
                            Slider(
                                value = sensitivityDraft,
                                onValueChange = { sensitivityDraft = it },
                                onValueChangeFinished = { onWakeSensitivityChanged(sensitivityDraft) },
                                colors = SliderDefaults.colors(
                                    thumbColor = BurnishedAmber,
                                    activeTrackColor = BurnishedAmber,
                                    inactiveTrackColor = HairlineRule,
                                ),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))
                    SectionEyebrow("PERMISSIONS & BATTERY")
                    SettingsGroup {
                        SettingRow(
                            title = "Microphone permission",
                            onClick = onPermissionRowClick,
                            trailing = {
                                ValueChevron(
                                    text = if (state.microphonePermissionGranted) "Allowed" else "Not allowed",
                                    isConfigured = state.microphonePermissionGranted,
                                )
                            },
                        )
                        GroupDivider()
                        SettingRow(
                            title = "Speech recognition (STT)",
                            subtitle = "Tap to open Android voice input settings",
                            onClick = onSttRowClick,
                            trailing = { ValueChevron(text = state.sttEngineLabel, isConfigured = state.sttConfigured) },
                        )
                        GroupDivider()
                        SettingRow(
                            title = "Battery optimization",
                            subtitle = "Allow Unrestricted background usage",
                            onClick = onBatteryOptimizationClick,
                            trailing = { ValueChevron(text = "Open", isConfigured = false) },
                        )
                        GroupDivider()
                        SettingRow(
                            title = "Realme auto-launch guide",
                            subtitle = "Keep J.A.R.V.I.S alive on Realme UI",
                            onClick = { showRealmeGuideDialog = true },
                            trailing = { ValueChevron(text = "Steps", isConfigured = false) },
                        )
                    }
                }

                SettingsSubPage.CONNECTION -> {
                    SectionEyebrow("BACKEND CONNECTION (N8N)")
                    SettingsGroup {
                        SettingRow(
                            title = "Endpoint URL",
                            subtitle = state.backendEndpointUrl,
                            onClick = { showEndpointDialog = true },
                            trailing = {
                                ValueChevron(
                                    text = if (state.backendEndpointUrl.startsWith("https://")) "HTTPS" else "Invalid",
                                    isConfigured = state.backendEndpointUrl.startsWith("https://"),
                                )
                            },
                        )
                        GroupDivider()
                        SettingRow(
                            title = "Authentication",
                            subtitle = "Header ${state.backendHeaderName} · encrypted via Keystore",
                            onClick = { showAuthDialog = true },
                            trailing = {
                                ValueChevron(
                                    text = if (state.backendTokenSet) "Token set" else "Token unset",
                                    isConfigured = state.backendTokenSet,
                                )
                            },
                        )
                        GroupDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                val dotColor = when {
                                    state.backendStatusLabel.startsWith("Connected") -> MutedSage
                                    state.backendOffline || state.backendStatusLabel.startsWith("Auth failed") -> MutedSignalRed
                                    else -> DimSlate
                                }
                                StatusDot(color = dotColor, filled = state.backendStatusLabel.startsWith("Connected") || state.backendOffline)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Status: ${state.backendStatusLabel}", style = MaterialTheme.typography.bodySmall, color = MutedAsh)
                            }
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(1.dp, if (state.backendTesting) BurnishedAmber else HairlineRule, RoundedCornerShape(8.dp))
                                    .clickable(enabled = !state.backendTesting, onClick = onTestConnectionClick)
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            ) {
                                Text(if (state.backendTesting) "..." else "Test", style = MaterialTheme.typography.bodySmall, color = AlabasterBone)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = "API keys are encrypted on-device with Android Keystore and never committed to source control.",
                        style = MaterialTheme.typography.bodySmall,
                        color = DimSlate,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                SettingsSubPage.FAVORITES -> FavoritesSubPage()
                SettingsSubPage.BLOCKED_APPS -> Unit
                SettingsSubPage.UNLOCK_PINS -> UnlockSecuritySubPage()
                SettingsSubPage.SETUP -> SetupChecklistSubPage()
            }
            Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Dialogs
    if (showEndpointDialog) {
        var urlDraft by remember { mutableStateOf(state.backendEndpointUrl) }
        var headerDraft by remember { mutableStateOf(state.backendHeaderName) }
        AlertDialog(
            onDismissRequest = { showEndpointDialog = false },
            containerColor = GraphiteElevated,
            titleContentColor = AlabasterBone,
            title = { Text("Backend Endpoint", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(value = urlDraft, onValueChange = { urlDraft = it }, label = { Text("HTTPS Webhook URL") }, singleLine = true, colors = darkFieldColors())
                    OutlinedTextField(value = headerDraft, onValueChange = { headerDraft = it }, label = { Text("Auth Header Name") }, singleLine = true, colors = darkFieldColors())
                }
            },
            confirmButton = {
                TextButton(onClick = { onSaveBackendConfig(urlDraft, headerDraft, null); showEndpointDialog = false }) {
                    Text("Save", color = BurnishedAmber)
                }
            },
            dismissButton = { TextButton(onClick = { showEndpointDialog = false }) { Text("Cancel", color = MutedAsh) } },
        )
    }

    if (showAuthDialog) {
        var tokenDraft by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAuthDialog = false },
            containerColor = GraphiteElevated,
            titleContentColor = AlabasterBone,
            title = { Text("Jarvis API Key", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Paste value from \"Jarvis Mobile Auth\" (header ${state.backendHeaderName}).", style = MaterialTheme.typography.bodySmall, color = MutedAsh)
                    OutlinedTextField(value = tokenDraft, onValueChange = { tokenDraft = it }, label = { Text("Header Value") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), colors = darkFieldColors())
                }
            },
            confirmButton = {
                TextButton(onClick = { onSaveBackendConfig(state.backendEndpointUrl, state.backendHeaderName, tokenDraft); showAuthDialog = false }) {
                    Text("Save", color = BurnishedAmber)
                }
            },
            dismissButton = { TextButton(onClick = { showAuthDialog = false }) { Text("Cancel", color = MutedAsh) } },
        )
    }

    if (showCartesiaDialog) {
        var primaryDraft by remember { mutableStateOf("") }
        var backupDraft by remember { mutableStateOf("") }
        var voiceIdDraft by remember { mutableStateOf(state.cartesiaVoiceId) }
        var modelIdDraft by remember { mutableStateOf(state.cartesiaModelId) }
        AlertDialog(
            onDismissRequest = { showCartesiaDialog = false },
            containerColor = GraphiteElevated,
            titleContentColor = AlabasterBone,
            title = { Text("Cartesia Natural Voice", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CartesiaConfig.PRESETS.forEach { preset ->
                            val selected = voiceIdDraft.equals(preset.voiceId, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) BurnishedAmber.copy(alpha = 0.16f) else ObsidianCanvas)
                                    .border(1.dp, if (selected) BurnishedAmber else HairlineRule, RoundedCornerShape(999.dp))
                                    .clickable { voiceIdDraft = preset.voiceId }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(preset.name, style = MaterialTheme.typography.labelSmall, color = if (selected) AlabasterBone else MutedAsh)
                            }
                        }
                    }
                    OutlinedTextField(value = primaryDraft, onValueChange = { primaryDraft = it }, label = { Text(if (state.cartesiaPrimaryKeySet) "Primary API Key (saved)" else "Primary API Key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), colors = darkFieldColors())
                    OutlinedTextField(value = backupDraft, onValueChange = { backupDraft = it }, label = { Text(if (state.cartesiaBackupKeySet) "Backup API Key (saved)" else "Backup API Key") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), colors = darkFieldColors())
                    OutlinedTextField(value = voiceIdDraft, onValueChange = { voiceIdDraft = it }, label = { Text("Voice ID (Benedict default)") }, singleLine = true, colors = darkFieldColors())
                    OutlinedTextField(value = modelIdDraft, onValueChange = { modelIdDraft = it }, label = { Text("Model ID") }, singleLine = true, colors = darkFieldColors())
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveCartesiaConfig(primaryDraft.takeIf { it.isNotBlank() }, backupDraft.takeIf { it.isNotBlank() }, voiceIdDraft, modelIdDraft)
                    showCartesiaDialog = false
                }) { Text("Save", color = BurnishedAmber) }
            },
            dismissButton = { TextButton(onClick = { showCartesiaDialog = false }) { Text("Cancel", color = MutedAsh) } },
        )
    }

    if (showWakePhraseDialog) {
        var phraseDraft by remember { mutableStateOf(state.wakePhrase) }
        val validation = remember(phraseDraft) { onValidateWakePhrase(phraseDraft) }
        AlertDialog(
            onDismissRequest = { onClearWakePhraseTest(); showWakePhraseDialog = false },
            containerColor = GraphiteElevated,
            titleContentColor = AlabasterBone,
            title = { Text("Wake Phrase", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        WakePhraseTokenizer.PRESET_PHRASES.forEach { preset ->
                            val selected = phraseDraft.trim().equals(preset, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) BurnishedAmber.copy(alpha = 0.16f) else ObsidianCanvas)
                                    .border(1.dp, if (selected) BurnishedAmber else HairlineRule, RoundedCornerShape(999.dp))
                                    .clickable { phraseDraft = preset; onClearWakePhraseTest() }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(preset, style = MaterialTheme.typography.labelSmall, color = if (selected) AlabasterBone else MutedAsh, maxLines = 1)
                            }
                        }
                    }
                    OutlinedTextField(value = phraseDraft, onValueChange = { phraseDraft = it; if (state.wakePhraseTestStatus != null) onClearWakePhraseTest() }, label = { Text("Custom phrase (English)") }, singleLine = true, isError = !validation.isValid, colors = darkFieldColors())
                    if (!validation.isValid && validation.error != null) {
                        Text(validation.error, style = MaterialTheme.typography.bodySmall, color = MutedSignalRed)
                    } else if (state.wakePhraseTestStatus != null) {
                        Text(state.wakePhraseTestStatus, style = MaterialTheme.typography.bodySmall, color = if (state.wakePhraseTestStatus.startsWith("Detected")) MutedSage else if (state.wakePhraseTesting) BurnishedAmber else MutedAsh)
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .border(1.dp, if (state.wakePhraseTesting) BurnishedAmber else HairlineRule, RoundedCornerShape(10.dp))
                            .clickable(enabled = validation.isValid && !state.wakePhraseTesting) { onTestWakePhrase(phraseDraft) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(if (state.wakePhraseTesting) "Listening (6s)..." else "Test phrase", style = MaterialTheme.typography.labelLarge, color = if (validation.isValid) BurnishedAmber else DimSlate)
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = validation.isValid, onClick = { if (onSaveWakePhrase(phraseDraft).isValid) { onClearWakePhraseTest(); showWakePhraseDialog = false } }) {
                    Text("Save", color = if (validation.isValid) BurnishedAmber else DimSlate)
                }
            },
            dismissButton = { TextButton(onClick = { onClearWakePhraseTest(); showWakePhraseDialog = false }) { Text("Cancel", color = MutedAsh) } },
        )
    }

    if (showRealmeGuideDialog) {
        AlertDialog(
            onDismissRequest = { showRealmeGuideDialog = false },
            containerColor = GraphiteElevated,
            titleContentColor = AlabasterBone,
            title = { Text("Realme UI Background Setup", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("1. Phone Settings → Apps → App management → J.A.R.V.I.S → Battery usage.", style = MaterialTheme.typography.bodySmall, color = AlabasterBone)
                    Text("2. Enable \"Allow background activity\" and \"Allow auto-launch\".", style = MaterialTheme.typography.bodySmall, color = AlabasterBone)
                    Text("3. Battery → More settings → App quick freeze → turn OFF for J.A.R.V.I.S.", style = MaterialTheme.typography.bodySmall, color = AlabasterBone)
                    Text("4. Recents → tap menu on J.A.R.V.I.S → Lock.", style = MaterialTheme.typography.bodySmall, color = MutedAsh)
                }
            },
            confirmButton = { TextButton(onClick = { showRealmeGuideDialog = false; onBatteryOptimizationClick() }) { Text("Open Battery", color = BurnishedAmber) } },
            dismissButton = { TextButton(onClick = { showRealmeGuideDialog = false }) { Text("Done", color = MutedAsh) } },
        )
    }

    if (showTtsVoiceDialog) {
        var pendingVoiceId by remember(state.availableTtsVoices) {
            mutableStateOf(state.availableTtsVoices.firstOrNull { it.isSelected }?.id ?: state.availableTtsVoices.firstOrNull()?.id)
        }
        AlertDialog(
            onDismissRequest = { showTtsVoiceDialog = false },
            containerColor = GraphiteElevated,
            titleContentColor = AlabasterBone,
            title = { Text("Offline Fallback Voice", style = MaterialTheme.typography.titleLarge) },
            text = {
                if (state.availableTtsVoices.isEmpty()) {
                    Text("No installed English TTS voices reported.", style = MaterialTheme.typography.bodySmall, color = MutedAsh)
                } else {
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.availableTtsVoices, key = { it.id }) { voice ->
                            val isChosen = voice.id == pendingVoiceId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isChosen) BurnishedAmber.copy(alpha = 0.12f) else ObsidianCanvas)
                                    .border(1.dp, if (isChosen) BurnishedAmber else HairlineRule, RoundedCornerShape(10.dp))
                                    .clickable { pendingVoiceId = voice.id }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Box(modifier = Modifier.size(8.dp).clip(CircleShape).then(if (isChosen) Modifier.background(BurnishedAmber) else Modifier.border(1.dp, DimSlate, CircleShape)))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(voice.label, style = MaterialTheme.typography.bodySmall, color = if (isChosen) AlabasterBone else MutedAsh, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                                Text("Preview", style = MaterialTheme.typography.labelMedium, color = BurnishedAmber, modifier = Modifier.clickable { pendingVoiceId = voice.id; onPreviewTtsVoice(voice.id) }.padding(horizontal = 6.dp, vertical = 4.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = pendingVoiceId != null, onClick = { pendingVoiceId?.let(onSelectTtsVoice); showTtsVoiceDialog = false }) {
                    Text("Save", color = if (pendingVoiceId != null) BurnishedAmber else DimSlate)
                }
            },
            dismissButton = { TextButton(onClick = { showTtsVoiceDialog = false }) { Text("Cancel", color = MutedAsh) } },
        )
    }
}

@Composable
private fun StatusHeaderCard(state: AssistantState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GraphiteElevated)
            .border(1.dp, HairlineRule, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        StatusPill(label = "Listening", value = if (state.alwaysListeningEnabled) "On" else "Off", active = state.alwaysListeningEnabled)
        StatusPill(
            label = "Backend",
            value = when {
                state.backendOffline -> "Offline"
                state.backendStatusLabel.startsWith("Connected") -> "Online"
                state.backendConfigured -> "Standby"
                else -> "Unset"
            },
            active = !state.backendOffline && state.backendStatusLabel.startsWith("Connected"),
        )
        StatusPill(label = "Voice", value = if (state.cartesiaPrimaryKeySet || state.cartesiaBackupKeySet) "Cartesia" else "Offline", active = state.cartesiaPrimaryKeySet || state.cartesiaBackupKeySet)
    }
}

@Composable
private fun StatusPill(label: String, value: String, active: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(color = if (active) MutedSage else DimSlate, filled = active)
            Spacer(modifier = Modifier.width(6.dp))
            Text(value, style = MaterialTheme.typography.labelMedium, color = AlabasterBone)
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = DimSlate)
    }
}

@Composable
private fun SettingIconRow(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(32.dp), contentAlignment = Alignment.Center) { icon() }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = AlabasterBone)
            Spacer(modifier = Modifier.height(2.dp))
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MutedAsh, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        ChevronRightIcon(tint = DimSlate, size = 12.dp)
    }
}

@Composable
private fun amberSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = ObsidianCanvas,
    checkedTrackColor = BurnishedAmber,
    uncheckedThumbColor = MutedAsh,
    uncheckedTrackColor = ObsidianCanvas,
    uncheckedBorderColor = HairlineRule,
)

@Composable
private fun darkFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = AlabasterBone,
    unfocusedTextColor = AlabasterBone,
    focusedBorderColor = BurnishedAmber,
    unfocusedBorderColor = HairlineRule,
    focusedLabelColor = BurnishedAmber,
    unfocusedLabelColor = MutedAsh,
    cursorColor = BurnishedAmber,
)

@Composable
private fun SectionEyebrow(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
        color = DimSlate,
        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GraphiteElevated)
            .border(1.dp, HairlineRule, RoundedCornerShape(16.dp)),
        content = content,
    )
}

@Composable
private fun GroupDivider() {
    HorizontalDivider(thickness = 1.dp, color = HairlineRule)
}

@Composable
private fun SettingRow(
    title: String,
    subtitle: String? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .alpha(if (enabled) 1f else 0.52f)
            .then(if (enabled && onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = AlabasterBone)
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MutedAsh, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
    }
}

@Composable
private fun ValueChevron(
    text: String,
    isConfigured: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = if (isConfigured) MutedSage else DimSlate)
        Spacer(modifier = Modifier.width(6.dp))
        ChevronRightIcon(tint = DimSlate, size = 12.dp)
    }
}
