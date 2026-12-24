package com.jarvis.assistant.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.AnodizedSurface
import com.jarvis.assistant.ui.theme.BurnishedAmber
import com.jarvis.assistant.ui.theme.DimSlate
import com.jarvis.assistant.ui.theme.GraphiteElevated
import com.jarvis.assistant.ui.theme.HairlineRule
import com.jarvis.assistant.ui.theme.MutedAsh
import com.jarvis.assistant.ui.theme.MutedSage
import com.jarvis.assistant.ui.theme.ObsidianCanvas
import com.jarvis.assistant.ui.theme.SpaceGrotesk

/** Primary Home top bar with honest status dot/badge and minimal navigation actions. */
@Composable
fun JarvisTopBar(
    status: AssistantStatus,
    onHistoryClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onDismissActive: () -> Unit,
    onAlertsClick: () -> Unit = {},
    hasActiveAlerts: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val isActiveOverlay = status == AssistantStatus.WAKE_DETECTED ||
        status == AssistantStatus.LISTENING ||
        status == AssistantStatus.PROCESSING

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(60.dp)
            .padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "J.A.R.V.I.S",
                fontFamily = SpaceGrotesk,
                fontSize = 20.sp,
                letterSpacing = 1.4.sp,
                color = if (status == AssistantStatus.INACTIVE) MutedAsh else AlabasterBone,
            )
            Spacer(modifier = Modifier.width(10.dp))
            StatusChip(status = status)
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isActiveOverlay) {
                IconButton(onClick = onDismissActive, modifier = Modifier.size(48.dp)) {
                    CloseIcon(tint = MutedAsh)
                }
            } else {
                if (status != AssistantStatus.PERMISSION_REQUIRED) {
                    Box(contentAlignment = Alignment.Center) {
                        IconButton(onClick = onAlertsClick, modifier = Modifier.size(48.dp)) {
                            BellIcon(tint = if (hasActiveAlerts) BurnishedAmber else MutedAsh, size = 19.dp)
                        }
                        if (hasActiveAlerts) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(top = 12.dp, end = 12.dp)
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(BurnishedAmber),
                            )
                        }
                    }
                    IconButton(onClick = onHistoryClick, modifier = Modifier.size(48.dp)) {
                        HistoryIcon(tint = MutedAsh)
                    }
                }
                IconButton(onClick = onSettingsClick, modifier = Modifier.size(48.dp)) {
                    SettingsSlidersIcon(tint = MutedAsh, background = ObsidianCanvas)
                }
            }
        }
    }
}

/** Secondary screen top bar (History / Settings) with back navigation and hairline divider. */
@Composable
fun JarvisSubTopBar(
    title: String,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Box(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBackClick, modifier = Modifier.size(48.dp)) {
                    BackArrowIcon(tint = AlabasterBone)
                }
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = AlabasterBone,
                )
            }
            if (trailing != null) {
                Box(modifier = Modifier.padding(end = 12.dp)) { trailing() }
            }
        }
        HorizontalDivider(
            modifier = Modifier.align(Alignment.BottomCenter),
            thickness = 1.dp,
            color = HairlineRule,
        )
    }
}

@Composable
private fun StatusChip(status: AssistantStatus) {
    when (status) {
        AssistantStatus.IDLE -> {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(color = MutedSage, filled = true)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "ready",
                    style = MaterialTheme.typography.labelMedium,
                    color = MutedAsh,
                )
            }
        }
        AssistantStatus.INACTIVE -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(GraphiteElevated)
                    .border(1.dp, HairlineRule, RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(color = DimSlate, filled = false)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "mic off",
                    style = MaterialTheme.typography.labelMedium,
                    color = DimSlate,
                )
            }
        }
        AssistantStatus.WAKE_DETECTED -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(AnodizedSurface)
                    .border(1.dp, BurnishedAmber, RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(color = BurnishedAmber, filled = true)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "WAKE",
                    style = MaterialTheme.typography.labelMedium,
                    color = BurnishedAmber,
                )
            }
        }
        AssistantStatus.LISTENING -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(AnodizedSurface)
                    .border(1.dp, BurnishedAmber, RoundedCornerShape(999.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(color = BurnishedAmber, filled = true)
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "MIC ACTIVE",
                    style = MaterialTheme.typography.labelMedium,
                    color = BurnishedAmber,
                )
            }
        }
        AssistantStatus.PROCESSING -> StatusDot(color = BurnishedAmber, filled = true)
        AssistantStatus.SPEAKING -> StatusDot(color = MutedSage, filled = true)
        AssistantStatus.PERMISSION_REQUIRED -> StatusDot(color = DimSlate, filled = false)
    }
}

@Composable
fun StatusDot(
    color: Color,
    filled: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(6.dp)
            .clip(CircleShape)
            .then(
                if (filled) {
                    Modifier.background(color)
                } else {
                    Modifier.border(1.3.dp, color, CircleShape)
                },
            ),
    )
}
