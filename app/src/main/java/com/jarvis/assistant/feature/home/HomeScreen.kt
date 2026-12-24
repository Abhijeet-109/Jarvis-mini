package com.jarvis.assistant.feature.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.core.model.AssistantState
import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.ui.components.AlwaysListeningControl
import com.jarvis.assistant.ui.components.CommandComposer
import com.jarvis.assistant.ui.components.ComposerActionMode
import com.jarvis.assistant.ui.components.FormattedReplyContent
import com.jarvis.assistant.ui.components.InlineStatusStrip
import com.jarvis.assistant.ui.components.JarvisBlob
import com.jarvis.assistant.ui.components.JarvisTopBar
import com.jarvis.assistant.ui.components.MicOutlineIcon
import com.jarvis.assistant.ui.components.StatusDot
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.AlabasterSoft
import com.jarvis.assistant.ui.theme.AmberDeep
import com.jarvis.assistant.ui.theme.AnodizedSurface
import com.jarvis.assistant.ui.theme.BurnishedAmber
import com.jarvis.assistant.ui.theme.DimSlate
import com.jarvis.assistant.ui.theme.GraphiteElevated
import com.jarvis.assistant.ui.theme.HairlineRule
import com.jarvis.assistant.ui.theme.JarvisTheme
import com.jarvis.assistant.ui.theme.MutedAsh
import com.jarvis.assistant.ui.theme.MutedSage
import com.jarvis.assistant.ui.theme.MutedSignalRed
import com.jarvis.assistant.ui.theme.ObsidianCanvas
import kotlin.math.abs
import kotlin.math.sin

/**
 * Primary Assistant Stage hosting all six Jarvis visual states inside one route.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: AssistantState,
    isDebugBuild: Boolean,
    onHistoryClick: () -> Unit,
    onAlertsClick: () -> Unit = {},
    onSettingsClick: () -> Unit,
    onRequestListening: () -> Unit,
    onEnableWakeWord: () -> Unit = onRequestListening,
    onStopListening: () -> Unit,
    onContinueWithTextOnly: () -> Unit,
    onDismissActive: () -> Unit,
    onOpenAppPermissions: () -> Unit,
    onTextCommandSubmitted: (String) -> Unit,
    onDismissNotice: () -> Unit,
    onPreviewStateSelected: (AssistantStatus) -> Unit,
    onPreviewAudioLevelChange: (Float) -> Unit,
    onTogglePreviewOffline: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var draftCommand by remember { mutableStateOf("") }
    var showPreviewSheet by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(ObsidianCanvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding(),
    ) {
        val bannerMessage = when {
            state.backendOffline -> "Backend unreachable — offline"
            !state.noticeBanner.isNullOrBlank() -> state.noticeBanner
            else -> null
        }
        if (bannerMessage != null) {
            InlineStatusStrip(
                message = bannerMessage,
                actionLabel = if (state.backendOffline) "Retry" else "Dismiss",
                onActionClick = onDismissNotice,
            )
        }

        JarvisTopBar(
            status = state.status,
            onHistoryClick = onHistoryClick,
            onAlertsClick = onAlertsClick,
            hasActiveAlerts = state.activeRemindersCount > 0,
            onSettingsClick = onSettingsClick,
            onDismissActive = onDismissActive,
        )

        // Hero stage with unified procedural JarvisBlob
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = if (state.status == AssistantStatus.SPEAKING) {
                Arrangement.Top
            } else {
                Arrangement.Center
            },
        ) {
            val blobSize = when (state.status) {
                AssistantStatus.SPEAKING -> 186.dp
                AssistantStatus.PERMISSION_REQUIRED -> 168.dp
                else -> 252.dp
            }

            if (state.status == AssistantStatus.SPEAKING) {
                Spacer(modifier = Modifier.height(6.dp))
            }

            JarvisBlob(
                status = state.status,
                audioLevel = state.audioLevel,
                modifier = Modifier
                    .size(blobSize)
                    .clickable {
                        when (state.status) {
                            AssistantStatus.IDLE, AssistantStatus.INACTIVE -> onRequestListening()
                            AssistantStatus.WAKE_DETECTED -> Unit
                            AssistantStatus.LISTENING -> onStopListening()
                            AssistantStatus.SPEAKING -> onDismissActive()
                            AssistantStatus.PERMISSION_REQUIRED -> onRequestListening()
                            AssistantStatus.PROCESSING -> Unit
                        }
                    },
            )

            Spacer(modifier = Modifier.height(14.dp))

            when (state.status) {
                AssistantStatus.INACTIVE -> InactiveCopy(state.statusMessage)
                AssistantStatus.IDLE -> IdleCopy(
                    isPreviewMode = state.isPreviewMode,
                    wakeWordEnabled = state.wakeWordEnabled,
                    wakePhrase = state.wakePhrase,
                )
                AssistantStatus.WAKE_DETECTED -> WakeDetectedCopy(greeting = state.wakeGreeting)
                AssistantStatus.LISTENING -> ListeningCopy(
                    transcript = state.liveTranscript,
                    audioLevel = state.audioLevel,
                    isFollowUp = state.followUpActive,
                )
                AssistantStatus.PROCESSING -> ProcessingCopy(
                    commandEcho = state.lastCommandEcho,
                    hint = state.processingHint,
                )
                AssistantStatus.SPEAKING -> SpeakingCopy(
                    promptEcho = state.lastCommandEcho,
                    response = state.lastResponse,
                    title = state.lastResponseTitle,
                    tag = state.lastResponseTag,
                )
                AssistantStatus.PERMISSION_REQUIRED -> PermissionCopy()
            }
        }

        // Thumb zone controls
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 8.dp, bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            when (state.status) {
                AssistantStatus.INACTIVE -> {
                    AmberPrimaryButton(
                        label = "Turn listening on",
                        onClick = onEnableWakeWord,
                        leadingMic = true,
                    )
                    CommandComposer(
                        value = draftCommand,
                        onValueChange = { draftCommand = it },
                        placeholder = "Or type a command while muted...",
                        actionMode = ComposerActionMode.SEND_ARROW_MUTED,
                        onActionClick = {
                            if (draftCommand.isNotBlank()) {
                                val text = draftCommand
                                draftCommand = ""
                                onTextCommandSubmitted(text)
                            }
                        },
                    )
                }
                AssistantStatus.IDLE -> {
                    if (state.isPreviewMode) {
                        AlwaysListeningControl(
                            enabled = state.alwaysListeningEnabled,
                            onToggle = onDismissActive,
                        )
                    } else {
                        AmberPrimaryButton(
                            label = "Tap to speak",
                            onClick = onRequestListening,
                            leadingMic = true,
                        )
                    }
                    CommandComposer(
                        value = draftCommand,
                        onValueChange = { draftCommand = it },
                        placeholder = "Type a command...",
                        actionMode = ComposerActionMode.MIC_BUTTON,
                        onActionClick = {
                            if (draftCommand.isNotBlank()) {
                                val text = draftCommand
                                draftCommand = ""
                                onTextCommandSubmitted(text)
                            } else if (state.isPreviewMode) {
                                onPreviewStateSelected(AssistantStatus.LISTENING)
                            } else {
                                onRequestListening()
                            }
                        },
                    )
                }
                AssistantStatus.WAKE_DETECTED -> {
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(AnodizedSurface)
                            .border(1.dp, HairlineRule, RoundedCornerShape(999.dp))
                            .clickable(onClick = onDismissActive)
                            .padding(horizontal = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelMedium,
                            color = MutedAsh,
                        )
                    }
                }
                AssistantStatus.LISTENING -> {
                    OutlineAmberButton(
                        label = "Done listening",
                        onClick = {
                            if (state.isPreviewMode) {
                                onPreviewStateSelected(AssistantStatus.PROCESSING)
                            } else {
                                onStopListening()
                            }
                        },
                    )
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MutedAsh,
                        modifier = Modifier
                            .clickable(onClick = onDismissActive)
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                    )
                }
                AssistantStatus.PROCESSING -> {
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(AnodizedSurface)
                            .border(1.dp, HairlineRule, RoundedCornerShape(999.dp))
                            .clickable(onClick = onDismissActive)
                            .padding(horizontal = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelMedium,
                            color = MutedAsh,
                        )
                    }
                }
                AssistantStatus.SPEAKING -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SurfacePillButton(
                            label = "Stop speaking",
                            showStopSquare = true,
                            onClick = onDismissActive,
                            modifier = Modifier.weight(1f),
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(BurnishedAmber)
                                .clickable {
                                    if (state.isPreviewMode) {
                                        onPreviewStateSelected(AssistantStatus.LISTENING)
                                    } else {
                                        onRequestListening()
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Ask follow-up",
                                style = MaterialTheme.typography.labelLarge,
                                color = ObsidianCanvas,
                            )
                        }
                    }
                    CommandComposer(
                        value = draftCommand,
                        onValueChange = { draftCommand = it },
                        placeholder = "Type a command...",
                        actionMode = ComposerActionMode.SEND_ARROW_MUTED,
                        onActionClick = {
                            if (draftCommand.isNotBlank()) {
                                val text = draftCommand
                                draftCommand = ""
                                onTextCommandSubmitted(text)
                            }
                        },
                    )
                }
                AssistantStatus.PERMISSION_REQUIRED -> {
                    AmberPrimaryButton(
                        label = "Grant microphone access",
                        onClick = {
                            if (state.isPreviewMode) {
                                onPreviewStateSelected(AssistantStatus.IDLE)
                            } else {
                                onRequestListening()
                            }
                        },
                        leadingMic = false,
                    )
                    SurfacePillButton(
                        label = "Continue with text only",
                        showStopSquare = false,
                        onClick = onContinueWithTextOnly,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = "Open app permissions",
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDecoration = TextDecoration.Underline,
                        ),
                        color = MutedAsh,
                        modifier = Modifier
                            .clickable(onClick = onOpenAppPermissions)
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }

            if (isDebugBuild && state.devPreviewUnlocked) {
                Text(
                    text = if (state.isPreviewMode) {
                        "UI PREVIEW ACTIVE · TAP TO SWITCH STATE"
                    } else {
                        "DEV PREVIEW STATES"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.isPreviewMode) BurnishedAmber else DimSlate,
                    modifier = Modifier
                        .clickable { showPreviewSheet = true }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                )
            }
        }
    }

    if (isDebugBuild && state.devPreviewUnlocked && showPreviewSheet) {
        ModalBottomSheet(
            onDismissRequest = { showPreviewSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = GraphiteElevated,
            contentColor = AlabasterBone,
        ) {
            DebugPreviewSheetContent(
                currentStatus = state.status,
                audioLevel = state.audioLevel,
                offlineBannerVisible = state.backendOffline,
                onSelectStatus = onPreviewStateSelected,
                onAudioLevelChange = onPreviewAudioLevelChange,
                onToggleOffline = onTogglePreviewOffline,
                onClose = { showPreviewSheet = false },
            )
        }
    }
}

@Composable
private fun InactiveCopy(message: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "Listening is off",
            style = MaterialTheme.typography.headlineSmall,
            color = AlabasterBone,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MutedAsh,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 280.dp),
        )
    }
}

@Composable
private fun IdleCopy(
    isPreviewMode: Boolean,
    wakeWordEnabled: Boolean,
    wakePhrase: String = "Jarvis",
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "Waiting for your command.",
            style = MaterialTheme.typography.headlineSmall,
            color = AlabasterBone,
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (isPreviewMode || wakeWordEnabled) {
                "Offline wake word active · tap anytime"
            } else {
                "Manual voice mode · tap blob or button"
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MutedAsh,
        )
    }
}

@Composable
private fun WakeDetectedCopy(greeting: String = "At your service, sir.") {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = "WAKING",
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
            color = BurnishedAmber,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = greeting,
            style = MaterialTheme.typography.headlineSmall,
            color = AlabasterBone,
        )
    }
}

@Composable
private fun ListeningCopy(
    transcript: String,
    audioLevel: Float,
    isFollowUp: Boolean = false,
) {
    val transition = rememberInfiniteTransition(label = "listeningBars")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28318f,
        animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
        label = "eqPhase",
    )

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = if (isFollowUp) "FOLLOW-UP" else "LISTENING",
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
            color = BurnishedAmber,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = buildAnnotatedString {
                append(transcript.ifBlank { "Speak now..." })
                withStyle(SpanStyle(color = BurnishedAmber)) { append("|") }
            },
            style = MaterialTheme.typography.displaySmall,
            color = if (transcript.isBlank()) MutedAsh else AlabasterBone,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(28.dp),
        ) {
            val count = 22
            for (i in 0 until count) {
                val dist = abs(i - (count - 1) / 2f) / ((count - 1) / 2f)
                val envelope = 1f - dist * dist
                val barColor = when {
                    dist < 0.45f -> BurnishedAmber
                    dist < 0.75f -> AmberDeep
                    else -> DimSlate
                }
                val barHeight = 5f + envelope * (6f + audioLevel.coerceIn(0f, 1f) * 20f *
                    (0.65f + 0.35f * sin(phase + i * 0.7f)))
                Box(
                    modifier = Modifier
                        .width(2.5.dp)
                        .height(barHeight.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(barColor),
                )
            }
        }
    }
}

@Composable
private fun ProcessingCopy(
    commandEcho: String,
    hint: String,
) {
    val transition = rememberInfiniteTransition(label = "thinkingArc")
    val sweepAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1400, easing = LinearEasing), RepeatMode.Restart),
        label = "arcRotation",
    )
    val stageLabel = when {
        hint.contains("server", ignoreCase = true) || hint.contains("jarvis", ignoreCase = true) -> "Contacting"
        hint.contains("voice", ignoreCase = true) || hint.contains("reply", ignoreCase = true) -> "Preparing reply"
        else -> "Understanding"
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = stageLabel.uppercase(),
            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
            color = BurnishedAmber,
        )
        Spacer(modifier = Modifier.height(12.dp))
        androidx.compose.foundation.Canvas(modifier = Modifier.size(34.dp)) {
            drawArc(
                color = HairlineRule,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx()),
            )
            drawArc(
                color = BurnishedAmber,
                startAngle = sweepAngle,
                sweepAngle = 92f,
                useCenter = false,
                style = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = 2.5.dp.toPx(),
                    cap = androidx.compose.ui.graphics.StrokeCap.Round,
                ),
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = commandEcho,
            style = MaterialTheme.typography.bodyLarge,
            color = AlabasterBone,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 290.dp),
        )
        if (hint.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = hint,
                style = MaterialTheme.typography.bodySmall,
                color = MutedAsh,
            )
        }
    }
}

@Composable
private fun SpeakingCopy(
    promptEcho: String,
    response: String,
    title: String,
    tag: String?,
) {
    val words = response.split(" ")
    val cutoff = (words.size * 0.68f).toInt().coerceAtLeast(1)

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.Start,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "SPEAKING",
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.6.sp),
                color = BurnishedAmber,
            )
            Spacer(modifier = Modifier.width(12.dp))
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(2.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(HairlineRule),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.62f)
                        .height(2.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(BurnishedAmber),
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = promptEcho,
            style = MaterialTheme.typography.bodySmall,
            color = MutedAsh,
        )
        Spacer(modifier = Modifier.height(10.dp))
        val hasTaskLines = remember(response) {
            com.jarvis.assistant.core.model.TaskLineParser.parse(response)
                .any { it is com.jarvis.assistant.core.model.ReplySegment.TaskRow }
        }
        if (hasTaskLines) {
            FormattedReplyContent(
                reply = response,
                plainTextStyle = MaterialTheme.typography.bodyLarge,
            )
        } else {
            Text(
                text = buildAnnotatedString {
                    append(words.take(cutoff).joinToString(" "))
                    if (cutoff < words.size) {
                        append(" ")
                        withStyle(SpanStyle(color = AlabasterSoft)) {
                            append(words.drop(cutoff).joinToString(" "))
                        }
                    }
                },
                style = MaterialTheme.typography.headlineSmall.copy(lineHeight = 30.sp),
                color = AlabasterBone,
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(thickness = 1.dp, color = HairlineRule)
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusDot(color = MutedSage, filled = true)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = AlabasterBone,
                )
            }
            if (!tag.isNullOrBlank()) {
                Text(
                    text = tag,
                    style = MaterialTheme.typography.labelMedium,
                    color = MutedAsh,
                )
            }
        }
    }
}

@Composable
private fun PermissionCopy() {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .width(24.dp)
                .height(2.dp)
                .rotate(-16f)
                .clip(RoundedCornerShape(99.dp))
                .background(MutedSignalRed),
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "Microphone access needed",
            style = MaterialTheme.typography.headlineSmall,
            color = AlabasterBone,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = "Jarvis captures audio only when you tap to speak. No audio is uploaded to any Jarvis backend.",
            style = MaterialTheme.typography.bodyMedium,
            color = MutedAsh,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 284.dp),
        )
        Spacer(modifier = Modifier.height(16.dp))
        HorizontalDivider(modifier = Modifier.width(36.dp), thickness = 1.dp, color = HairlineRule)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "SYSTEM SETTING · RECORD_AUDIO",
            style = MaterialTheme.typography.labelSmall,
            color = DimSlate,
        )
    }
}

@Composable
private fun AmberPrimaryButton(
    label: String,
    onClick: () -> Unit,
    leadingMic: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(BurnishedAmber)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (leadingMic) {
            MicOutlineIcon(tint = ObsidianCanvas, size = 18.dp)
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = ObsidianCanvas,
        )
    }
}

@Composable
private fun OutlineAmberButton(
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(AnodizedSurface)
            .border(1.dp, BurnishedAmber, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(BurnishedAmber),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = AlabasterBone,
        )
    }
}

@Composable
private fun SurfacePillButton(
    label: String,
    showStopSquare: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(999.dp))
            .background(GraphiteElevated)
            .border(1.dp, HairlineRule, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (showStopSquare) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(BurnishedAmber),
            )
            Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = AlabasterBone,
        )
    }
}

@Composable
private fun DebugPreviewSheetContent(
    currentStatus: AssistantStatus,
    audioLevel: Float,
    offlineBannerVisible: Boolean,
    onSelectStatus: (AssistantStatus) -> Unit,
    onAudioLevelChange: (Float) -> Unit,
    onToggleOffline: () -> Unit,
    onClose: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            text = "DEV PREVIEW ONLY — VISUAL STATES",
            style = MaterialTheme.typography.labelMedium,
            color = BurnishedAmber,
        )
        Text(
            text = "Preview every blob visual state inside the native Compose app. Release builds hide this panel completely.",
            style = MaterialTheme.typography.bodySmall,
            color = MutedAsh,
        )

        val rows = listOf(
            listOf(AssistantStatus.INACTIVE, AssistantStatus.IDLE, AssistantStatus.WAKE_DETECTED),
            listOf(AssistantStatus.LISTENING, AssistantStatus.PROCESSING, AssistantStatus.SPEAKING),
            listOf(AssistantStatus.PERMISSION_REQUIRED),
        )
        rows.forEach { group ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                group.forEach { status ->
                    val selected = status == currentStatus
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) BurnishedAmber.copy(alpha = 0.14f) else AnodizedSurface)
                            .border(
                                1.dp,
                                if (selected) BurnishedAmber else HairlineRule,
                                RoundedCornerShape(10.dp),
                            )
                            .clickable { onSelectStatus(status) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = when (status) {
                                AssistantStatus.PERMISSION_REQUIRED -> "Permission"
                                else -> status.displayLabel
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (selected) AlabasterBone else MutedAsh,
                        )
                    }
                }
            }
        }

        Column {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "SIMULATED AUDIO LEVEL",
                    style = MaterialTheme.typography.labelSmall,
                    color = DimSlate,
                )
                Text(
                    text = "${(audioLevel * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = BurnishedAmber,
                )
            }
            Slider(
                value = audioLevel,
                onValueChange = onAudioLevelChange,
                colors = SliderDefaults.colors(
                    thumbColor = BurnishedAmber,
                    activeTrackColor = BurnishedAmber,
                    inactiveTrackColor = HairlineRule,
                ),
            )
        }

        AnimatedVisibility(visible = true, enter = fadeIn(), exit = fadeOut()) {
            SurfacePillButton(
                label = if (offlineBannerVisible) "Hide offline banner" else "Show offline banner",
                showStopSquare = false,
                onClick = onToggleOffline,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Text(
            text = "Close",
            style = MaterialTheme.typography.labelLarge,
            color = MutedAsh,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClose)
                .padding(vertical = 8.dp),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF0F0F11)
@Composable
private fun HomeInactivePreview() {
    JarvisTheme {
        HomeScreen(
            state = AssistantState(),
            isDebugBuild = false,
            onHistoryClick = {},
            onSettingsClick = {},
            onRequestListening = {},
            onStopListening = {},
            onContinueWithTextOnly = {},
            onDismissActive = {},
            onOpenAppPermissions = {},
            onTextCommandSubmitted = {},
            onDismissNotice = {},
            onPreviewStateSelected = {},
            onPreviewAudioLevelChange = {},
            onTogglePreviewOffline = {},
        )
    }
}
