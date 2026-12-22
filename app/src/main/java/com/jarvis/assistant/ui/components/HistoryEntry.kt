package com.jarvis.assistant.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.core.model.HistoryItem
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.DimSlate
import com.jarvis.assistant.ui.theme.HairlineRule
import com.jarvis.assistant.ui.theme.MutedAsh
import com.jarvis.assistant.ui.theme.MutedSage

/** Editorial transcript row separated by hairline rules (no chat bubble clutter). */
@Composable
fun HistoryEntry(
    item: HistoryItem,
    showDivider: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(vertical = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = item.timestamp,
                    style = MaterialTheme.typography.labelMedium,
                    color = DimSlate,
                )
            }
            Text(
                text = item.userQuery,
                style = MaterialTheme.typography.bodyMedium,
                color = MutedAsh,
                modifier = Modifier.padding(top = 4.dp, end = 40.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = item.assistantReply,
                style = MaterialTheme.typography.bodyLarge,
                color = AlabasterBone,
            )
            if (!item.sourceTag.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(color = MutedSage, filled = true)
                    Spacer(modifier = Modifier.width(7.dp))
                    Text(
                        text = item.sourceTag,
                        style = MaterialTheme.typography.labelMedium,
                        color = MutedAsh,
                    )
                }
            }
        }
        if (showDivider) {
            HorizontalDivider(thickness = 1.dp, color = HairlineRule)
        }
    }
}
