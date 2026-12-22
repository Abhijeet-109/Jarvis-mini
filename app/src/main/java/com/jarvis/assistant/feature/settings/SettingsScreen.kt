package com.jarvis.assistant.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.core.model.AssistantState
import com.jarvis.assistant.ui.components.AcousticSwitchTrack
import com.jarvis.assistant.ui.components.ChevronRightIcon
import com.jarvis.assistant.ui.components.JarvisSubTopBar
import com.jarvis.assistant.ui.components.StatusDot
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.DimSlate
import com.jarvis.assistant.ui.theme.GraphiteElevated
import com.jarvis.assistant.ui.theme.HairlineRule
import com.jarvis.assistant.ui.theme.MutedAsh
import com.jarvis.assistant.ui.theme.MutedSage
import com.jarvis.assistant.ui.theme.ObsidianCanvas

/**
 * Grouped hairline Settings screen representing real Phase 2B status honestly.
 */
@Composable
fun SettingsScreen(
    state: AssistantState,
    onBackClick: () -> Unit,
    onTestConnectionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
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
                SettingRow(
                    title = "Always-listening mode",
                    subtitle = "Planned for Phase 4 foreground service",
                    trailing = { AcousticSwitchTrack(checked = false) },
                )
                GroupDivider()
                SettingRow(
                    title = "Wake phrase",
                    trailing = {
                        ValueChevron(text = "\u201CJarvis\u201D", isConfigured = false)
                    },
                )
                GroupDivider()
                SettingRow(
                    title = "Battery optimization",
                    subtitle = "Required for reliable background listening on Realme UI",
                    trailing = {
                        ValueChevron(text = "Not checked", isConfigured = false)
                    },
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            SectionEyebrow("VOICE & PRIVACY")
            SettingsGroup {
                SettingRow(
                    title = "Microphone permission",
                    trailing = {
                        ValueChevron(
                            text = if (state.microphonePermissionGranted) "Allowed" else "Not requested",
                            isConfigured = state.microphonePermissionGranted,
                        )
                    },
                )
                GroupDivider()
                SettingRow(
                    title = "Local speech engine (STT)",
                    subtitle = "Offline model",
                    trailing = {
                        ValueChevron(
                            text = if (state.sttConfigured) "Ready" else "Not configured",
                            isConfigured = state.sttConfigured,
                        )
                    },
                )
                GroupDivider()
                SettingRow(
                    title = "Voice output (TTS)",
                    subtitle = "Offline voice",
                    trailing = {
                        ValueChevron(
                            text = if (state.ttsConfigured) "Ready" else "Not configured",
                            isConfigured = state.ttsConfigured,
                        )
                    },
                )
            }

            Spacer(modifier = Modifier.height(18.dp))
            SectionEyebrow("BACKEND CONNECTION (N8N)")
            SettingsGroup {
                SettingRow(
                    title = "Endpoint URL",
                    trailing = {
                        ValueChevron(
                            text = if (state.backendConfigured) "Configured" else "Not configured",
                            isConfigured = state.backendConfigured,
                        )
                    },
                )
                GroupDivider()
                SettingRow(
                    title = "Authentication",
                    subtitle = "Stored securely on device",
                    trailing = {
                        ValueChevron(text = "Token unset", isConfigured = false)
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
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusDot(color = DimSlate, filled = false)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Connection status: Standby",
                            style = MaterialTheme.typography.bodySmall,
                            color = MutedAsh,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, HairlineRule, RoundedCornerShape(8.dp))
                            .clickable(onClick = onTestConnectionClick)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = "Test",
                            style = MaterialTheme.typography.bodySmall,
                            color = AlabasterBone,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Audio stays on your device until a wake word triggers capture. A visible notification always appears when listening is active.",
                style = MaterialTheme.typography.bodySmall,
                color = DimSlate,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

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
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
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
