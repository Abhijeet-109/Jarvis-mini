package com.jarvis.assistant.feature.history

import androidx.compose.foundation.background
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.jarvis.assistant.ui.theme.ObsidianCanvas

/**
 * Editorial chronological transcript screen separated by hairline rules.
 *
 * Displays an honest empty state when no real backend conversations exist.
 */
@Composable
fun HistoryScreen(
    state: AssistantState,
    onBackClick: () -> Unit,
    onMicClick: () -> Unit,
    onSendAttempt: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draft by remember { mutableStateOf("") }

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
            trailing = if (state.isPreviewMode) {
                {
                    Text(
                        text = "sample preview",
                        style = MaterialTheme.typography.labelSmall,
                        color = DimSlate,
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
                    text = "Responses will appear here once voice and n8n backend integration are connected.",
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

        // Docked composer bar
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
                        draft = ""
                        onSendAttempt()
                    }
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            )
        }
    }
}
