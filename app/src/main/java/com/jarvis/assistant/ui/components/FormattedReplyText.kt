package com.jarvis.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.core.model.ReplySegment
import com.jarvis.assistant.core.model.TaskLineParser
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.BurnishedAmber
import com.jarvis.assistant.ui.theme.GraphiteElevated
import com.jarvis.assistant.ui.theme.HairlineRule
import com.jarvis.assistant.ui.theme.MutedAsh
import com.jarvis.assistant.ui.theme.MutedSignalRed

/**
 * Renders assistant replies, converting "- title — yyyy-MM-dd HH:mm" lines
 * into structured Acoustic Obsidian task rows with overdue indicators.
 */
@Composable
fun FormattedReplyContent(
    reply: String,
    plainTextStyle: TextStyle,
    modifier: Modifier = Modifier,
) {
    val segments = remember(reply) { TaskLineParser.parse(reply) }
    val hasTaskRows = segments.any { it is ReplySegment.TaskRow }

    if (!hasTaskRows) {
        Text(
            text = reply,
            style = plainTextStyle,
            color = AlabasterBone,
            modifier = modifier,
        )
        return
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        segments.forEach { segment ->
            when (segment) {
                is ReplySegment.PlainText -> {
                    Text(
                        text = segment.text,
                        style = plainTextStyle,
                        color = AlabasterBone,
                    )
                }
                is ReplySegment.TaskRow -> {
                    TaskScheduleRow(row = segment)
                }
            }
        }
    }
}

@Composable
private fun TaskScheduleRow(row: ReplySegment.TaskRow) {
    val accent = if (row.isOverdue) MutedSignalRed else BurnishedAmber
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(GraphiteElevated)
            .border(
                width = 1.dp,
                color = if (row.isOverdue) MutedSignalRed.copy(alpha = 0.45f) else HairlineRule,
                shape = RoundedCornerShape(12.dp),
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column {
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AlabasterBone,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = row.scheduleLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (row.isOverdue) MutedSignalRed else MutedAsh,
                )
            }
        }

        if (row.isOverdue) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(MutedSignalRed.copy(alpha = 0.14f))
                    .border(1.dp, MutedSignalRed.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                Text(
                    text = "Overdue",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.6.sp),
                    color = MutedSignalRed,
                )
            }
        }
    }
}
