package com.jarvis.assistant.feature.history

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.core.model.AssistantState
import com.jarvis.assistant.ui.components.CommandComposer
import com.jarvis.assistant.ui.components.ComposerActionMode
import com.jarvis.assistant.ui.components.HistoryEntry
import com.jarvis.assistant.ui.components.JarvisSubTopBar
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.DimSlate
import com.jarvis.assistant.ui.theme.GraphiteElevated
import com.jarvis.assistant.ui.theme.HairlineRule
import com.jarvis.assistant.ui.theme.MutedAsh
import com.jarvis.assistant.ui.theme.MutedSignalRed
import com.jarvis.assistant.ui.theme.ObsidianCanvas

/**
 * Editorial chronological transcript screen separated by hairline rules.
 *
 * Displays real local voice and typed entries captured during the session.
 */
@Composable
fun HistoryScreen(
    state: AssistantState,
    onBackClick: () -> Unit,
    onMicClick: () -> Unit,
    onSendCommand: (String) -> Unit,
    onClearHistory: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf("") }
    var showClearDialog by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        JarvisSubTopBar(
            title = "History",
            onBackClick = onBackClick,
            trailing = if (state.history.isNotEmpty()) {
                {
                    Text(
                        text = "Clear history",
                        style = MaterialTheme.typography.labelMedium,
                        color = MutedSignalRed,
                        modifier = Modifier
                            .clickable { showClearDialog = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            } else {
                null
            },
        )

        if (state.history.isEmpty()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "No conversations yet",
                    style = MaterialTheme.typography.headlineSmall,
                    color = AlabasterBone,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Speak or type a message to see your local transcript log here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MutedAsh,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 280.dp),
                )
            }
        } else {
            val grouped = state.history.groupBy { it.dayGroup }
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            ) {
                grouped.forEach { (day, entries) ->
                    item(key = "header-$day") {
                        Text(
                            text = day,
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.4.sp),
                            color = DimSlate,
                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                        )
                    }
                    itemsIndexed(entries, key = { _, item -> item.id }) { index, item ->
                        HistoryEntry(
                            item = item,
                            showDivider = index < entries.lastIndex,
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(GraphiteElevated),
        ) {
            HorizontalDivider(thickness = 1.dp, color = HairlineRule)
            CommandComposer(
                value = draft,
                onValueChange = { draft = it },
                placeholder = "Message Jarvis...",
                actionMode = ComposerActionMode.SEND_AMBER_CIRCLE,
                leadingMicClick = onMicClick,
                onActionClick = {
                    if (draft.isNotBlank()) {
                        val text = draft
                        draft = ""
                        onSendCommand(text)
                    }
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = GraphiteElevated,
            titleContentColor = AlabasterBone,
            title = { Text("Clear history?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    text = "This removes all locally saved Jarvis conversations from this device.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MutedAsh,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    onClearHistory()
                }) {
                    Text("Clear", color = MutedSignalRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel", color = MutedAsh)
                }
            },
        )
    }
}
