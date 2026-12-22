package com.jarvis.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.AnodizedSurface
import com.jarvis.assistant.ui.theme.BurnishedAmber
import com.jarvis.assistant.ui.theme.DimSlate
import com.jarvis.assistant.ui.theme.GraphiteElevated
import com.jarvis.assistant.ui.theme.HairlineRule
import com.jarvis.assistant.ui.theme.MutedAsh
import com.jarvis.assistant.ui.theme.ObsidianCanvas

enum class ComposerActionMode {
    MIC_BUTTON,
    SEND_ARROW_MUTED,
    SEND_AMBER_CIRCLE,
}

/**
 * Rounded thumb-reach command composer matching Acoustic Obsidian spec.
 *
 * When backend connectivity is unavailable, submissions remain honest and
 * do not fabricate assistant replies.
 */
@Composable
fun CommandComposer(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    actionMode: ComposerActionMode,
    onActionClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingMicClick: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(26.dp))
            .background(GraphiteElevated)
            .border(1.dp, HairlineRule, RoundedCornerShape(26.dp))
            .padding(start = if (leadingMicClick != null) 8.dp else 18.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingMicClick != null) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .clickable(onClick = leadingMicClick),
                contentAlignment = Alignment.Center,
            ) {
                MicOutlineIcon(tint = MutedAsh, size = 18.dp)
            }
            Spacer(modifier = Modifier.width(6.dp))
        }

        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = DimSlate,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                cursorBrush = SolidColor(BurnishedAmber),
                textStyle = TextStyle(
                    fontFamily = MaterialTheme.typography.bodyMedium.fontFamily,
                    fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                    color = AlabasterBone,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(modifier = Modifier.width(8.dp))

        when (actionMode) {
            ComposerActionMode.MIC_BUTTON -> {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(AnodizedSurface)
                        .border(1.dp, BurnishedAmber, CircleShape)
                        .clickable(onClick = onActionClick),
                    contentAlignment = Alignment.Center,
                ) {
                    MicOutlineIcon(tint = BurnishedAmber, size = 17.dp)
                }
            }
            ComposerActionMode.SEND_ARROW_MUTED -> {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .clickable(enabled = enabled, onClick = onActionClick),
                    contentAlignment = Alignment.Center,
                ) {
                    UpArrowIcon(tint = if (value.isNotBlank()) AlabasterBone else MutedAsh, size = 18.dp)
                }
            }
            ComposerActionMode.SEND_AMBER_CIRCLE -> {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(if (enabled && value.isNotBlank()) BurnishedAmber else BurnishedAmber.copy(alpha = 0.45f))
                        .clickable(enabled = enabled, onClick = onActionClick),
                    contentAlignment = Alignment.Center,
                ) {
                    UpArrowIcon(tint = ObsidianCanvas, size = 17.dp)
                }
            }
        }
    }
}
