package com.jarvis.assistant.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.AnodizedSurface
import com.jarvis.assistant.ui.theme.BurnishedAmber
import com.jarvis.assistant.ui.theme.ContourRim
import com.jarvis.assistant.ui.theme.DimSlate
import com.jarvis.assistant.ui.theme.GraphiteElevated
import com.jarvis.assistant.ui.theme.HairlineRule

/**
 * High-trust pill control clearly pairing microphone icon/dot, text state,
 * and toggle thumb so listening status is never ambiguous.
 */
@Composable
fun AlwaysListeningControl(
    enabled: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(GraphiteElevated)
            .border(1.dp, HairlineRule, RoundedCornerShape(999.dp))
            .clickable(role = Role.Switch, onClick = onToggle)
            .padding(start = 14.dp, end = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        StatusDot(
            color = if (enabled) BurnishedAmber else DimSlate,
            filled = enabled,
        )
        Text(
            text = "Always listening",
            style = MaterialTheme.typography.bodyMedium,
            color = AlabasterBone,
        )
        Text(
            text = if (enabled) "ON" else "OFF",
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) BurnishedAmber else DimSlate,
        )
        AcousticSwitchTrack(checked = enabled)
    }
}

@Composable
fun AcousticSwitchTrack(
    checked: Boolean,
    modifier: Modifier = Modifier,
) {
    val trackColor by animateColorAsState(
        targetValue = if (checked) BurnishedAmber.copy(alpha = 0.22f) else AnodizedSurface,
        label = "switchTrack",
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) BurnishedAmber else ContourRim,
        label = "switchBorder",
    )
    val thumbColor by animateColorAsState(
        targetValue = if (checked) BurnishedAmber else DimSlate,
        label = "switchThumb",
    )
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 16.dp else 0.dp,
        label = "switchThumbOffset",
    )

    Box(
        modifier = modifier
            .width(38.dp)
            .height(22.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(trackColor)
            .border(1.dp, borderColor, RoundedCornerShape(999.dp))
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Spacer(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(14.dp)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}
