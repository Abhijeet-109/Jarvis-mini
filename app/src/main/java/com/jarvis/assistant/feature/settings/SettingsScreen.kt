package com.jarvis.assistant.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import com.jarvis.assistant.ui.components.ChevronRightIcon
import com.jarvis.assistant.ui.components.InlineStatusStrip
import com.jarvis.assistant.ui.components.JarvisSubTopBar
import com.jarvis.assistant.ui.components.StatusDot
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

/**
 * Grouped hairline Settings screen with real Phase 3 voice engine state
 * and encrypted Phase 5 n8n backend configuration.
 */
@Composable
fun SettingsScreen(
    state: AssistantState,
    onBackClick: () -> Unit,
    onPermissionRowClick: () -> Unit,
    onSttRowClick: () -> Unit,
    onSelectTtsVoice: (String) -> Unit,
    onPreviewTtsVoice: (String) -> Unit,
    onSaveCartesiaConfig: (primaryKey: String?, backupKey: String?, voiceId: String, modelId: String) -> Unit = { _, _, _, _ -> },
    onPreviewCartesiaVoice: () -> Unit = {},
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
    onDismissNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showEndpointDialog by remember { mutableStateOf(false) }
    var showAuthDialog by remember { mutableStateOf(false) }
    var showTtsVoiceDialog by remember { mutableStateOf(false) }
    var showRealmeGuideDialog by remember { mutableStateOf(false) }
    var showWakePhraseDialog by remember { mutableStateOf(false) }
    var showCartesiaDialog by remember { mutableStateOf(false) }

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
            title = "Settings",
            onBackClick = onBackClick,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            SectionEyebrow("LISTENING & BATTERY")
            SettingsGroup {
                val serviceSubtitle = when {
                    state.backgroundServiceRunning && state.backgroundServicePaused -> "Paused · tap Resume in notification"
                    state.backgroundServiceRunning -> "Running in background (foreground service)"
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
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianCanvas,
                                checkedTrackColor = BurnishedAmber,
                                uncheckedThumbColor = MutedAsh,
                                uncheckedTrackColor = ObsidianCanvas,
                                uncheckedBorderColor = HairlineRule,
                            ),
                        )
                    },
                )
                GroupDivider()
                SettingRow(
                    title = "Wake phrase",
                    subtitle = "Tap to choose a preset, custom phrase, or test",
                    onClick = {
                        onClearWakePhraseTest()
                        showWakePhraseDialog = true
                    },
                    trailing = {
                        ValueChevron(
                            text = state.wakePhrase,
                            isConfigured = state.wakeWordReady,
                        )
                    },
                )
                GroupDivider()
                SettingRow(
                    title = "Battery optimization",
                    subtitle = "Allow Unrestricted background usage",
                    onClick = onBatteryOptimizationClick,
                    trailing = {
                        ValueChevron(
                            text = "Open",
                            isConfigured = false,
                        )
                    },
                )
                GroupDivider()
                SettingRow(
                    title = "Realme auto-launch guide",
                    subtitle = "Keep Jarvis alive on Realme UI / ColorOS",
                    onClick = { showRealmeGuideDialog = true },
                    trailing = {
                        ValueChevron(
                            text = "Steps",
                            isConfigured = false,
                        )
                    },
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            SectionEyebrow("WAKE WORD")
            SettingsGroup {
                SettingRow(
                    title = "Wake word engine",
                    subtitle = "Keyword: \"Jarvis\" (covers \"Wake up Jarvis\")",
                    trailing = {
                        Text(
                            text = state.wakeWordLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (state.wakeWordReady) MutedSage else DimSlate,
                        )
                    },
                )
                GroupDivider()
                var sensitivityDraft by remember(state.wakeSensitivity) {
                    mutableStateOf(state.wakeSensitivity)
                }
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
                        Text(
                            text = "Wake sensitivity",
                            style = MaterialTheme.typography.bodyMedium,
                            color = AlabasterBone,
                        )
                        val percent = (sensitivityDraft * 100).toInt()
                        Text(
                            text = "$percent%",
                            style = MaterialTheme.typography.labelMedium,
                            color = BurnishedAmber,
                        )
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Strict (fewer false triggers)",
                            style = MaterialTheme.typography.labelSmall,
                            color = DimSlate,
                        )
                        Text(
                            text = "Sensitive",
                            style = MaterialTheme.typography.labelSmall,
                            color = DimSlate,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            SectionEyebrow("VOICE & PRIVACY")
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
                    trailing = {
                        ValueChevron(
                            text = state.sttEngineLabel,
                            isConfigured = state.sttConfigured,
                        )
                    },
                )
                GroupDivider()
                SettingRow(
                    title = "Voice output (TTS)",
                    subtitle = "Tap to choose and preview an English voice",
                    onClick = { showTtsVoiceDialog = true },
                    trailing = {
                        ValueChevron(
                            text = state.ttsEngineLabel,
                            isConfigured = state.ttsConfigured,
                        )
                    },
                )
                GroupDivider()
                SettingRow(
                    title = "Read details when locked",
                    subtitle = "Off by default: skips reading tasks or finance details while locked",
                    trailing = {
                        Switch(
                            checked = state.readDetailsWhenLocked,
                            onCheckedChange = onReadDetailsWhenLockedToggled,
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = ObsidianCanvas,
                                checkedTrackColor = BurnishedAmber,
                                uncheckedThumbColor = MutedAsh,
                                uncheckedTrackColor = ObsidianCanvas,
                                uncheckedBorderColor = HairlineRule,
                            ),
                        )
                    },
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            SectionEyebrow("CARTESIA VOICE (NATURAL TTS)")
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = state.cartesiaPreviewStatus
                            ?: "Primary → Backup key → Android offline fallback",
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
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "Preview",
                            style = MaterialTheme.typography.bodySmall,
                            color = BurnishedAmber,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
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
                    subtitle = "Header ${state.backendHeaderName} · encrypted via Android Keystore",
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
                        StatusDot(
                            color = dotColor,
                            filled = state.backendStatusLabel.startsWith("Connected") || state.backendOffline,
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Status: ${state.backendStatusLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedAsh,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, if (state.backendTesting) BurnishedAmber else HairlineRule, RoundedCornerShape(8.dp))
                            .clickable(enabled = !state.backendTesting, onClick = onTestConnectionClick)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = if (state.backendTesting) "..." else "Test",
                            style = MaterialTheme.typography.bodySmall,
                            color = AlabasterBone,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            SectionEyebrow("APP INFO")
            SettingsGroup {
                SettingRow(
                    title = "J.A.R.V.I.S Version",
                    subtitle = "Custom reminder alerts active: ${state.activeRemindersCount}",
                    trailing = {
                        Text(
                            text = state.appVersionLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = BurnishedAmber,
                        )
                    },
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Your API key is encrypted on-device with Android Keystore and never committed to source control. Commands are sent over HTTPS only when you submit text or finish speaking.",
                style = MaterialTheme.typography.bodySmall,
                color = DimSlate,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }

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
                    OutlinedTextField(
                        value = urlDraft,
                        onValueChange = { urlDraft = it },
                        label = { Text("HTTPS Webhook URL") },
                        singleLine = true,
                        colors = darkFieldColors(),
                    )
                    OutlinedTextField(
                        value = headerDraft,
                        onValueChange = { headerDraft = it },
                        label = { Text("Auth Header Name") },
                        singleLine = true,
                        colors = darkFieldColors(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveBackendConfig(urlDraft, headerDraft, null)
                    showEndpointDialog = false
                }) {
                    Text("Save", color = BurnishedAmber)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEndpointDialog = false }) {
                    Text("Cancel", color = MutedAsh)
                }
            },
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
                    Text(
                        text = "Paste the value from your n8n credential \"Jarvis Mobile Auth\" (header ${state.backendHeaderName}). Encrypted with Android Keystore.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedAsh,
                    )
                    OutlinedTextField(
                        value = tokenDraft,
                        onValueChange = { tokenDraft = it },
                        label = { Text("Header Value") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = darkFieldColors(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveBackendConfig(state.backendEndpointUrl, state.backendHeaderName, tokenDraft)
                    showAuthDialog = false
                }) {
                    Text("Save", color = BurnishedAmber)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAuthDialog = false }) {
                    Text("Cancel", color = MutedAsh)
                }
            },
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
                    Text(
                        text = "Keys are encrypted on-device with Android Keystore. Leave a key blank to keep the saved one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedAsh,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        CartesiaConfig.PRESETS.forEach { preset ->
                            val selected = voiceIdDraft.equals(preset.voiceId, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) BurnishedAmber.copy(alpha = 0.16f) else ObsidianCanvas)
                                    .border(
                                        1.dp,
                                        if (selected) BurnishedAmber else HairlineRule,
                                        RoundedCornerShape(999.dp),
                                    )
                                    .clickable { voiceIdDraft = preset.voiceId }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) AlabasterBone else MutedAsh,
                                )
                            }
                        }
                    }
                    OutlinedTextField(
                        value = primaryDraft,
                        onValueChange = { primaryDraft = it },
                        label = { Text(if (state.cartesiaPrimaryKeySet) "Primary API Key (saved)" else "Primary API Key") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = darkFieldColors(),
                    )
                    OutlinedTextField(
                        value = backupDraft,
                        onValueChange = { backupDraft = it },
                        label = { Text(if (state.cartesiaBackupKeySet) "Backup API Key (saved)" else "Backup API Key (2nd acct)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        colors = darkFieldColors(),
                    )
                    OutlinedTextField(
                        value = voiceIdDraft,
                        onValueChange = { voiceIdDraft = it },
                        label = { Text("Voice ID (Benedict default)") },
                        singleLine = true,
                        colors = darkFieldColors(),
                    )
                    OutlinedTextField(
                        value = modelIdDraft,
                        onValueChange = { modelIdDraft = it },
                        label = { Text("Model ID") },
                        singleLine = true,
                        colors = darkFieldColors(),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    onSaveCartesiaConfig(
                        primaryDraft.takeIf { it.isNotBlank() },
                        backupDraft.takeIf { it.isNotBlank() },
                        voiceIdDraft,
                        modelIdDraft,
                    )
                    showCartesiaDialog = false
                }) {
                    Text("Save", color = BurnishedAmber)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCartesiaDialog = false }) {
                    Text("Cancel", color = MutedAsh)
                }
            },
        )
    }

    if (showWakePhraseDialog) {
        var phraseDraft by remember { mutableStateOf(state.wakePhrase) }
        val validation = remember(phraseDraft) { onValidateWakePhrase(phraseDraft) }
        AlertDialog(
            onDismissRequest = {
                onClearWakePhraseTest()
                showWakePhraseDialog = false
            },
            containerColor = GraphiteElevated,
            titleContentColor = AlabasterBone,
            title = { Text("Wake Phrase", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        WakePhraseTokenizer.PRESET_PHRASES.forEach { preset ->
                            val selected = phraseDraft.trim().equals(preset, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(if (selected) BurnishedAmber.copy(alpha = 0.16f) else ObsidianCanvas)
                                    .border(
                                        1.dp,
                                        if (selected) BurnishedAmber else HairlineRule,
                                        RoundedCornerShape(999.dp),
                                    )
                                    .clickable {
                                        phraseDraft = preset
                                        onClearWakePhraseTest()
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = preset,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) AlabasterBone else MutedAsh,
                                    maxLines = 1,
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = phraseDraft,
                        onValueChange = {
                            phraseDraft = it
                            if (state.wakePhraseTestStatus != null) onClearWakePhraseTest()
                        },
                        label = { Text("Custom phrase (English)") },
                        singleLine = true,
                        isError = !validation.isValid,
                        colors = darkFieldColors(),
                    )

                    if (!validation.isValid && validation.error != null) {
                        Text(
                            text = validation.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedSignalRed,
                        )
                    } else if (state.wakePhraseTestStatus != null) {
                        Text(
                            text = state.wakePhraseTestStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.wakePhraseTestStatus.startsWith("Detected")) {
                                MutedSage
                            } else if (state.wakePhraseTesting) {
                                BurnishedAmber
                            } else {
                                MutedAsh
                            },
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                1.dp,
                                if (state.wakePhraseTesting) BurnishedAmber else HairlineRule,
                                RoundedCornerShape(10.dp),
                            )
                            .clickable(enabled = validation.isValid && !state.wakePhraseTesting) {
                                onTestWakePhrase(phraseDraft)
                            }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (state.wakePhraseTesting) "Listening (6s)..." else "Test phrase",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (validation.isValid) BurnishedAmber else DimSlate,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = validation.isValid,
                    onClick = {
                        val saved = onSaveWakePhrase(phraseDraft)
                        if (saved.isValid) {
                            onClearWakePhraseTest()
                            showWakePhraseDialog = false
                        }
                    },
                ) {
                    Text("Save", color = if (validation.isValid) BurnishedAmber else DimSlate)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    onClearWakePhraseTest()
                    showWakePhraseDialog = false
                }) {
                    Text("Cancel", color = MutedAsh)
                }
            },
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
                    Text(
                        text = "1. Open Phone Settings → Apps → App management → Jarvis → Battery usage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AlabasterBone,
                    )
                    Text(
                        text = "2. Enable \"Allow background activity\" and \"Allow auto-launch\" (if shown).",
                        style = MaterialTheme.typography.bodySmall,
                        color = AlabasterBone,
                    )
                    Text(
                        text = "3. In Phone Settings → Battery → More settings → App quick freeze, turn OFF freeze for Jarvis.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AlabasterBone,
                    )
                    Text(
                        text = "4. Optional: open Recents, tap the menu on Jarvis, and choose \"Lock\".",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedAsh,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showRealmeGuideDialog = false
                    onBatteryOptimizationClick()
                }) {
                    Text("Open Battery", color = BurnishedAmber)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRealmeGuideDialog = false }) {
                    Text("Done", color = MutedAsh)
                }
            },
        )
    }

    if (showTtsVoiceDialog) {
        var pendingVoiceId by remember(state.availableTtsVoices) {
            mutableStateOf(
                state.availableTtsVoices.firstOrNull { it.isSelected }?.id
                    ?: state.availableTtsVoices.firstOrNull()?.id,
            )
        }
        AlertDialog(
            onDismissRequest = { showTtsVoiceDialog = false },
            containerColor = GraphiteElevated,
            titleContentColor = AlabasterBone,
            title = { Text("Voice Output", style = MaterialTheme.typography.titleLarge) },
            text = {
                if (state.availableTtsVoices.isEmpty()) {
                    Text(
                        text = "No installed English TTS voices were reported by this device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MutedAsh,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(state.availableTtsVoices, key = { it.id }) { voice ->
                            val isChosen = voice.id == pendingVoiceId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (isChosen) BurnishedAmber.copy(alpha = 0.12f) else ObsidianCanvas)
                                    .border(
                                        1.dp,
                                        if (isChosen) BurnishedAmber else HairlineRule,
                                        RoundedCornerShape(10.dp),
                                    )
                                    .clickable { pendingVoiceId = voice.id }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f).padding(end = 8.dp),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .then(
                                                if (isChosen) {
                                                    Modifier.background(BurnishedAmber)
                                                } else {
                                                    Modifier.border(1.dp, DimSlate, CircleShape)
                                                },
                                            ),
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text(
                                        text = voice.label,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isChosen) AlabasterBone else MutedAsh,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    text = "Preview",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BurnishedAmber,
                                    modifier = Modifier
                                        .clickable {
                                            pendingVoiceId = voice.id
                                            onPreviewTtsVoice(voice.id)
                                        }
                                        .padding(horizontal = 6.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = pendingVoiceId != null,
                    onClick = {
                        pendingVoiceId?.let(onSelectTtsVoice)
                        showTtsVoiceDialog = false
                    },
                ) {
                    Text("Save", color = if (pendingVoiceId != null) BurnishedAmber else DimSlate)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTtsVoiceDialog = false }) {
                    Text("Cancel", color = MutedAsh)
                }
            },
        )
    }
}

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
            .alpha(if (enabled) 1f else 0.52f)
            .then(if (enabled && onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                color = AlabasterBone,
            )
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedAsh,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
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
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = if (isConfigured) MutedSage else DimSlate,
        )
        Spacer(modifier = Modifier.width(6.dp))
        ChevronRightIcon(tint = DimSlate, size = 12.dp)
    }
}
