package com.jarvis.assistant.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Minimalist hairline icons avoiding the heavy material-icons-extended dependency. */
@Composable
fun HistoryIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.078f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawArc(
            color = tint,
            startAngle = -140f,
            sweepAngle = 310f,
            useCenter = false,
            topLeft = Offset(s * 0.14f, s * 0.14f),
            size = Size(s * 0.72f, s * 0.72f),
            style = stroke,
        )
        val arrow = Path().apply {
            moveTo(s * 0.14f, s * 0.16f)
            lineTo(s * 0.14f, s * 0.36f)
            lineTo(s * 0.34f, s * 0.36f)
        }
        drawPath(arrow, color = tint, style = stroke)
        val hands = Path().apply {
            moveTo(s * 0.5f, s * 0.31f)
            lineTo(s * 0.5f, s * 0.52f)
            lineTo(s * 0.64f, s * 0.60f)
        }
        drawPath(hands, color = tint, style = stroke)
    }
}

@Composable
fun SettingsSlidersIcon(
    tint: Color,
    background: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.078f
        drawLine(tint, Offset(s * 0.16f, s * 0.31f), Offset(s * 0.84f, s * 0.31f), sw, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.16f, s * 0.69f), Offset(s * 0.84f, s * 0.69f), sw, StrokeCap.Round)
        drawCircle(background, radius = s * 0.10f, center = Offset(s * 0.38f, s * 0.31f))
        drawCircle(tint, radius = s * 0.10f, center = Offset(s * 0.38f, s * 0.31f), style = Stroke(sw))
        drawCircle(background, radius = s * 0.10f, center = Offset(s * 0.62f, s * 0.69f))
        drawCircle(tint, radius = s * 0.10f, center = Offset(s * 0.62f, s * 0.69f), style = Stroke(sw))
    }
}

@Composable
fun BackArrowIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.082f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(tint, Offset(s * 0.22f, s * 0.5f), Offset(s * 0.82f, s * 0.5f), sw, StrokeCap.Round)
        val chevron = Path().apply {
            moveTo(s * 0.46f, s * 0.24f)
            lineTo(s * 0.20f, s * 0.5f)
            lineTo(s * 0.46f, s * 0.76f)
        }
        drawPath(chevron, tint, style = stroke)
    }
}

@Composable
fun CloseIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.088f
        drawLine(tint, Offset(s * 0.24f, s * 0.24f), Offset(s * 0.76f, s * 0.76f), sw, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.76f, s * 0.24f), Offset(s * 0.24f, s * 0.76f), sw, StrokeCap.Round)
    }
}

@Composable
fun MicOutlineIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.085f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(s * 0.37f, s * 0.14f),
            size = Size(s * 0.26f, s * 0.46f),
            cornerRadius = CornerRadius(s * 0.13f, s * 0.13f),
            style = stroke,
        )
        drawArc(
            color = tint,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(s * 0.21f, s * 0.26f),
            size = Size(s * 0.58f, s * 0.49f),
            style = stroke,
        )
        drawLine(tint, Offset(s * 0.5f, s * 0.75f), Offset(s * 0.5f, s * 0.89f), sw, StrokeCap.Round)
    }
}

@Composable
fun UpArrowIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.095f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(tint, Offset(s * 0.5f, s * 0.80f), Offset(s * 0.5f, s * 0.22f), sw, StrokeCap.Round)
        val tip = Path().apply {
            moveTo(s * 0.26f, s * 0.46f)
            lineTo(s * 0.5f, s * 0.20f)
            lineTo(s * 0.74f, s * 0.46f)
        }
        drawPath(tip, tint, style = stroke)
    }
}

@Composable
fun ChevronRightIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val p = Path().apply {
            moveTo(s * 0.34f, s * 0.22f)
            lineTo(s * 0.66f, s * 0.5f)
            lineTo(s * 0.34f, s * 0.78f)
        }
        drawPath(p, tint, style = Stroke(width = s * 0.10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
fun BellIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.08f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val p = Path().apply {
            moveTo(s * 0.22f, s * 0.72f)
            lineTo(s * 0.78f, s * 0.72f)
            cubicTo(s * 0.72f, s * 0.62f, s * 0.72f, s * 0.42f, s * 0.70f, s * 0.34f)
            cubicTo(s * 0.66f, s * 0.20f, s * 0.34f, s * 0.20f, s * 0.30f, s * 0.34f)
            cubicTo(s * 0.28f, s * 0.42f, s * 0.28f, s * 0.62f, s * 0.22f, s * 0.72f)
        }
        drawPath(p, tint, style = stroke)
        drawArc(
            color = tint,
            startAngle = 0f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(s * 0.41f, s * 0.72f),
            size = Size(s * 0.18f, s * 0.14f),
            style = stroke,
        )
    }
}

@Composable
fun PlusIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.09f
        drawLine(tint, Offset(s * 0.5f, s * 0.20f), Offset(s * 0.5f, s * 0.80f), sw, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.20f, s * 0.5f), Offset(s * 0.80f, s * 0.5f), sw, StrokeCap.Round)
    }
}

@Composable
fun LinkIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val stroke = Stroke(width = s * 0.08f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawCircle(tint, radius = s * 0.26f, center = Offset(s * 0.5f, s * 0.5f), style = stroke)
        drawLine(tint, Offset(s * 0.18f, s * 0.5f), Offset(s * 0.82f, s * 0.5f), s * 0.06f, StrokeCap.Round)
    }
}

@Composable
fun VoiceWaveIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.085f
        drawLine(tint, Offset(s * 0.20f, s * 0.42f), Offset(s * 0.20f, s * 0.58f), sw, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.40f, s * 0.24f), Offset(s * 0.40f, s * 0.76f), sw, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.60f, s * 0.34f), Offset(s * 0.60f, s * 0.66f), sw, StrokeCap.Round)
        drawLine(tint, Offset(s * 0.80f, s * 0.44f), Offset(s * 0.80f, s * 0.56f), sw, StrokeCap.Round)
    }
}

@Composable
fun TrashIcon(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
) {
    Canvas(modifier = modifier.size(size)) {
        val s = this.size.minDimension
        val sw = s * 0.08f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawLine(tint, Offset(s * 0.20f, s * 0.28f), Offset(s * 0.80f, s * 0.28f), sw, StrokeCap.Round)
        drawRoundRect(
            color = tint,
            topLeft = Offset(s * 0.28f, s * 0.28f),
            size = Size(s * 0.44f, s * 0.54f),
            cornerRadius = CornerRadius(s * 0.06f, s * 0.06f),
            style = stroke,
        )
        drawLine(tint, Offset(s * 0.40f, s * 0.18f), Offset(s * 0.60f, s * 0.18f), sw, StrokeCap.Round)
    }
}
