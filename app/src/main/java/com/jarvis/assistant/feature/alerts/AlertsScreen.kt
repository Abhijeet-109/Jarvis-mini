package com.jarvis.assistant.feature.alerts

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.core.model.AssistantState
import com.jarvis.assistant.reminders.AlertStatus
import com.jarvis.assistant.reminders.AlertTone
import com.jarvis.assistant.reminders.CustomReminder
import com.jarvis.assistant.ui.components.JarvisSubTopBar
import com.jarvis.assistant.ui.components.PlusIcon
import com.jarvis.assistant.ui.components.StatusDot
import com.jarvis.assistant.ui.components.TrashIcon
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.BurnishedAmber
import com.jarvis.assistant.ui.theme.DimSlate
import com.jarvis.assistant.ui.theme.GraphiteElevated
import com.jarvis.assistant.ui.theme.HairlineRule
import com.jarvis.assistant.ui.theme.MutedAsh
import com.jarvis.assistant.ui.theme.MutedSage
import com.jarvis.assistant.ui.theme.MutedSignalRed
import com.jarvis.assistant.ui.theme.ObsidianCanvas
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Full local App Alerts manager (Upcoming, Fired, Missed) with Add, Edit, Toggle,
 * Delete (with confirmation), per-alert tone, snooze length, vibration, and preview.
 *
 * Explicitly clarifies that editing/deleting affects the **app alert only** and does
 * not silently modify the Google Sheet.
 */
@Composable
fun AlertsScreen(
    state: AssistantState,
    onBackClick: () -> Unit,
    onAddAlert: (title: String, dueMillis: Long, snoozeMin: Int, tone: AlertTone, vibrate: Boolean) -> Unit,
    onUpdateAlert: (id: String, title: String, dueMillis: Long, snoozeMin: Int, tone: AlertTone, vibrate: Boolean, enabled: Boolean) -> Unit,
    onToggleAlert: (id: String, enabled: Boolean) -> Unit,
    onDeleteAlert: (id: String) -> Unit,
    onPreviewTone: (AlertTone) -> Unit,
    onSaveDefaults: (AlertTone, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var editingAlert by remember { mutableStateOf<CustomReminder?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingDelete by remember { mutableStateOf<CustomReminder?>(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        JarvisSubTopBar(
            title = "Alerts",
            onBackClick = onBackClick,
            trailing = {
                IconButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.size(48.dp),
                ) {
                    PlusIcon(tint = BurnishedAmber, size = 20.dp)
                }
            },
        )

        // Subtle honest notice: local app alerts do not silently edit Google Sheet.
        Text(
            text = "App alerts only · editing or deleting here does not change your Google Sheet.",
            style = MaterialTheme.typography.bodySmall,
            color = DimSlate,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
        )

        // Default tone & vibration bar
        DefaultToneCard(
            defaultTone = state.defaultAlertTone,
            defaultVibrate = state.defaultAlertVibrate,
            onPreview = onPreviewTone,
            onChange = onSaveDefaults,
            modifier = Modifier.padding(horizontal = 16.dp),
        )

        Spacer(modifier = Modifier.height(10.dp))

        if (state.alerts.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "No alerts scheduled",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AlabasterBone,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Ask Jarvis to remind you of a task, or tap + above to add a local app alert.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedAsh,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            val grouped = state.alerts.groupBy { it.status }
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf(AlertStatus.UPCOMING, AlertStatus.MISSED, AlertStatus.FIRED).forEach { status ->
                    val rows = grouped[status].orEmpty()
                    if (rows.isNotEmpty()) {
                        item(key = "header-${status.name}") {
                            Text(
                                text = status.label.uppercase(Locale.US),
                                style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                                color = when (status) {
                                    AlertStatus.MISSED -> MutedSignalRed
                                    AlertStatus.UPCOMING -> BurnishedAmber
                                    AlertStatus.FIRED -> DimSlate
                                },
                                modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
                            )
                        }
                        items(rows, key = { it.id }) { alert ->
                            AlertRowCard(
                                alert = alert,
                                onEdit = { editingAlert = alert },
                                onToggle = { onToggleAlert(alert.id, it) },
                                onDelete = { pendingDelete = alert },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        AlertEditorDialog(
            titleHeading = "New App Alert",
            initialTitle = "",
            initialMinutesFromNow = 10,
            initialSnoozeMin = 5,
            initialTone = state.defaultAlertTone,
            initialVibrate = state.defaultAlertVibrate,
            onPreviewTone = onPreviewTone,
            onDismiss = { showAddDialog = false },
            onSave = { t, dueMs, snooze, tone, vib ->
                onAddAlert(t, dueMs, snooze, tone, vib)
                showAddDialog = false
            },
        )
    }

    editingAlert?.let { current ->
        val remainingMin = ((current.dueMillis - System.currentTimeMillis()) / 60_000L)
            .toInt()
            .coerceAtLeast(1)
        AlertEditorDialog(
            titleHeading = "Edit Alert (App alert only)",
            initialTitle = current.title,
            initialMinutesFromNow = remainingMin,
            initialSnoozeMin = current.snoozeMinutes,
            initialTone = current.tone,
            initialVibrate = current.vibrate,
            onPreviewTone = onPreviewTone,
            onDismiss = { editingAlert = null },
            onSave = { t, dueMs, snooze, tone, vib ->
                onUpdateAlert(current.id, t, dueMs, snooze, tone, vib, current.enabled)
                editingAlert = null
            },
        )
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            containerColor = GraphiteElevated,
            titleContentColor = AlabasterBone,
            title = { Text("Delete alert?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "Removes \"${target.title}\" and its cached voice audio from this device. App alert only — your Google Sheet is not changed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedAsh,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDeleteAlert(target.id)
                    pendingDelete = null
                }) {
                    Text("Delete", color = MutedSignalRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text("Cancel", color = MutedAsh)
                }
            },
        )
    }
}

@Composable
private fun DefaultToneCard(
    defaultTone: AlertTone,
    defaultVibrate: Boolean,
    onPreview: (AlertTone) -> Unit,
    onChange: (AlertTone, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(GraphiteElevated)
            .border(1.dp, HairlineRule, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Default tone & vibration",
                style = MaterialTheme.typography.bodySmall,
                color = AlabasterBone,
            )
            Switch(
                checked = defaultVibrate,
                onCheckedChange = { onChange(defaultTone, it) },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = ObsidianCanvas,
                    checkedTrackColor = BurnishedAmber,
                    uncheckedThumbColor = MutedAsh,
                    uncheckedTrackColor = ObsidianCanvas,
                    uncheckedBorderColor = HairlineRule,
                ),
            )
        }
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
        androidx.compose.foundation.layout.FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AlertTone.entries.forEach { tone ->
                val selected = tone == defaultTone
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (selected) BurnishedAmber.copy(alpha = 0.16f) else ObsidianCanvas)
                        .border(1.dp, if (selected) BurnishedAmber else HairlineRule, RoundedCornerShape(999.dp))
                        .clickable {
                            onChange(tone, defaultVibrate)
                            onPreview(tone)
                        }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = tone.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selected) AlabasterBone else MutedAsh,
                    )
                }
            }
        }
    }
}

@Composable
private fun AlertRowCard(
    alert: CustomReminder,
    onEdit: () -> Unit,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    val timeLabel = remember(alert.dueMillis) {
        val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(alert.dueMillis), ZoneId.systemDefault())
        dt.format(DateTimeFormatter.ofPattern("d MMM · h:mm a", Locale.ENGLISH))
    }
    val dotColor = when (alert.status) {
        AlertStatus.UPCOMING -> if (alert.enabled) MutedSage else DimSlate
        AlertStatus.MISSED -> MutedSignalRed
        AlertStatus.FIRED -> DimSlate
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(GraphiteElevated)
            .border(1.dp, HairlineRule, RoundedCornerShape(14.dp))
            .clickable(onClick = onEdit)
            .padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusDot(color = dotColor, filled = alert.enabled || alert.status == AlertStatus.MISSED)
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = alert.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (alert.status == AlertStatus.FIRED) MutedAsh else AlabasterBone,
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "$timeLabel · ${alert.tone.label} · Snooze ${alert.snoozeMinutes}m",
                style = MaterialTheme.typography.labelSmall,
                color = MutedAsh,
            )
        }
        Switch(
            checked = alert.enabled,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ObsidianCanvas,
                checkedTrackColor = BurnishedAmber,
                uncheckedThumbColor = MutedAsh,
                uncheckedTrackColor = ObsidianCanvas,
                uncheckedBorderColor = HairlineRule,
            ),
        )
        IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
            TrashIcon(tint = DimSlate, size = 18.dp)
        }
    }
}

@Composable
private fun AlertEditorDialog(
    titleHeading: String,
    initialTitle: String,
    initialMinutesFromNow: Int,
    initialSnoozeMin: Int,
    initialTone: AlertTone,
    initialVibrate: Boolean,
    onPreviewTone: (AlertTone) -> Unit,
    onDismiss: () -> Unit,
    onSave: (title: String, dueMillis: Long, snoozeMin: Int, tone: AlertTone, vibrate: Boolean) -> Unit,
) {
    var titleDraft by remember { mutableStateOf(initialTitle) }
    var minutesDraft by remember { mutableStateOf(initialMinutesFromNow.toString()) }
    var snoozeDraft by remember { mutableIntStateOf(initialSnoozeMin) }
    var toneDraft by remember { mutableStateOf(initialTone) }
    var vibrateDraft by remember { mutableStateOf(initialVibrate) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = AlabasterBone,
        unfocusedTextColor = AlabasterBone,
        focusedBorderColor = BurnishedAmber,
        unfocusedBorderColor = HairlineRule,
        focusedLabelColor = BurnishedAmber,
        unfocusedLabelColor = MutedAsh,
        cursorColor = BurnishedAmber,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = GraphiteElevated,
        titleContentColor = AlabasterBone,
        title = { Text(titleHeading, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = titleDraft,
                    onValueChange = { titleDraft = it },
                    label = { Text("Reminder title") },
                    singleLine = true,
                    colors = fieldColors,
                )
                OutlinedTextField(
                    value = minutesDraft,
                    onValueChange = { minutesDraft = it.filter(Char::isDigit) },
                    label = { Text("Minutes from now") },
                    singleLine = true,
                    colors = fieldColors,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Snooze:", style = MaterialTheme.typography.labelSmall, color = MutedAsh)
                    listOf(2, 5, 10, 15).forEach { m ->
                        val sel = snoozeDraft == m
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (sel) BurnishedAmber.copy(alpha = 0.16f) else ObsidianCanvas)
                                .border(1.dp, if (sel) BurnishedAmber else HairlineRule, RoundedCornerShape(999.dp))
                                .clickable { snoozeDraft = m }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text("${m}m", style = MaterialTheme.typography.labelSmall, color = if (sel) AlabasterBone else MutedAsh)
                        }
                    }
                }
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                androidx.compose.foundation.layout.FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AlertTone.entries.forEach { t ->
                        val sel = toneDraft == t
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (sel) BurnishedAmber.copy(alpha = 0.16f) else ObsidianCanvas)
                                .border(1.dp, if (sel) BurnishedAmber else HairlineRule, RoundedCornerShape(999.dp))
                                .clickable {
                                    toneDraft = t
                                    onPreviewTone(t)
                                }
                                .padding(horizontal = 10.dp, vertical = 5.dp),
                        ) {
                            Text(t.label, style = MaterialTheme.typography.labelSmall, color = if (sel) AlabasterBone else MutedAsh)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Vibrate", style = MaterialTheme.typography.bodySmall, color = AlabasterBone)
                    Switch(
                        checked = vibrateDraft,
                        onCheckedChange = { vibrateDraft = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = ObsidianCanvas,
                            checkedTrackColor = BurnishedAmber,
                            uncheckedThumbColor = MutedAsh,
                            uncheckedTrackColor = ObsidianCanvas,
                            uncheckedBorderColor = HairlineRule,
                        ),
                    )
                }
            }
        },
        confirmButton = {
            val mins = minutesDraft.toLongOrNull()?.coerceAtLeast(1L) ?: 10L
            TextButton(
                enabled = titleDraft.isNotBlank(),
                onClick = {
                    val dueMs = System.currentTimeMillis() + mins * 60_000L
                    onSave(titleDraft.trim(), dueMs, snoozeDraft, toneDraft, vibrateDraft)
                },
            ) {
                Text("Save", color = if (titleDraft.isNotBlank()) BurnishedAmber else DimSlate)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MutedAsh)
            }
        },
    )
}
