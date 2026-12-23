package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.AmberDeep
import com.jarvis.assistant.ui.theme.BurnishedAmber
import com.jarvis.assistant.ui.theme.ContourRim
import com.jarvis.assistant.ui.theme.MattePebbleRim
import com.jarvis.assistant.ui.theme.ObsidianCanvas
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private data class BlobVisualTarget(
    val scale: Float,
    val ripple: Float,
    val lobes: Float,
    val spin: Float,
    val amber: Float,
    val glow: Float,
    val strokeOnly: Float,
)

private fun targetFor(status: AssistantStatus): BlobVisualTarget = when (status) {
    AssistantStatus.IDLE -> BlobVisualTarget(
        scale = 1.00f, ripple = 0.22f, lobes = 4f, spin = 0.22f, amber = 0.42f, glow = 0.30f, strokeOnly = 0f,
    )
    AssistantStatus.WAKE_DETECTED -> BlobVisualTarget(
        scale = 1.12f, ripple = 0.48f, lobes = 5f, spin = 0.90f, amber = 1.00f, glow = 0.88f, strokeOnly = 0f,
    )
    AssistantStatus.LISTENING -> BlobVisualTarget(
        scale = 1.09f, ripple = 0.72f, lobes = 6f, spin = 0.48f, amber = 0.88f, glow = 0.65f, strokeOnly = 0f,
    )
    AssistantStatus.PROCESSING -> BlobVisualTarget(
        scale = 0.94f, ripple = 0.30f, lobes = 5f, spin = 1.25f, amber = 0.92f, glow = 0.55f, strokeOnly = 0f,
    )
    AssistantStatus.SPEAKING -> BlobVisualTarget(
        scale = 1.04f, ripple = 0.62f, lobes = 5f, spin = 0.62f, amber = 1.00f, glow = 0.78f, strokeOnly = 0f,
    )
    AssistantStatus.INACTIVE -> BlobVisualTarget(
        scale = 0.90f, ripple = 0.14f, lobes = 4f, spin = 0.00f, amber = 0.00f, glow = 0.00f, strokeOnly = 0f,
    )
    AssistantStatus.PERMISSION_REQUIRED -> BlobVisualTarget(
        scale = 0.86f, ripple = 0.12f, lobes = 4f, spin = 0.00f, amber = 0.00f, glow = 0.00f, strokeOnly = 1f,
    )
}

/**
 * Unified procedural organic Jarvis Blob rendered via Jetpack Compose [Canvas].
 *
 * Compatible with API 26+ (including Realme 7) with zero external 3D dependencies
 * and zero static image swapping. Stops its frame loop completely when [status]
 * is [AssistantStatus.INACTIVE] or [AssistantStatus.PERMISSION_REQUIRED], or when
 * the host lifecycle drops below [Lifecycle.State.STARTED].
 */
@Composable
fun JarvisBlob(
    status: AssistantStatus,
    audioLevel: Float,
    modifier: Modifier = Modifier,
) {
    val target = targetFor(status)
    val blobSpring = spring<Float>(dampingRatio = 0.85f, stiffness = 120f)

    val scale by animateFloatAsState(target.scale, blobSpring, label = "blobScale")
    val ripple by animateFloatAsState(target.ripple, blobSpring, label = "blobRipple")
    val amber by animateFloatAsState(target.amber, blobSpring, label = "blobAmber")
    val glow by animateFloatAsState(target.glow, blobSpring, label = "blobGlow")
    val strokeOnly by animateFloatAsState(target.strokeOnly, blobSpring, label = "blobStrokeOnly")
    val lobes by animateFloatAsState(target.lobes, blobSpring, label = "blobLobes")

    var phase by remember { mutableFloatStateOf(0f) }
    var elapsedSeconds by remember { mutableFloatStateOf(0f) }

    val lifecycleOwner = LocalLifecycleOwner.current
    val shouldAnimate = status != AssistantStatus.INACTIVE &&
        status != AssistantStatus.PERMISSION_REQUIRED

    LaunchedEffect(lifecycleOwner, shouldAnimate, target.spin) {
        if (!shouldAnimate) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { nanos ->
                    if (lastNanos != 0L) {
                        val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceAtMost(0.05f)
                        elapsedSeconds += dt
                        phase += dt * target.spin
                    }
                    lastNanos = nanos
                }
            }
        }
    }

    val clampedAudio = if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) {
        audioLevel.coerceIn(0f, 1f)
    } else {
        0f
    }

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val minDim = size.minDimension

        val breath = if (status == AssistantStatus.IDLE) {
            1f + sin(elapsedSeconds * 0.95f) * 0.032f
        } else {
            1f
        }
        val baseR = minDim * 0.30f * scale * breath * (1f + clampedAudio * 0.09f)
        val effRipple = ripple + clampedAudio * 0.42f

        // 1. Soft internal ambient halo (restrained, never harsh neon)
        if (glow > 0.02f) {
            val haloR = baseR * 1.48f
            drawCircle(
                brush = Brush.radialGradient(
                    0.28f to BurnishedAmber.copy(alpha = glow * 0.16f),
                    0.62f to AmberDeep.copy(alpha = glow * 0.07f),
                    1.00f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = haloR,
                ),
                radius = haloR,
                center = Offset(cx, cy),
            )
        }

        // 2. Concentric liquid ripples when speaking
        if (status == AssistantStatus.SPEAKING || glow > 0.65f) {
            for (r in 0..1) {
                val wave = ((elapsedSeconds * 0.65f + r * 0.5f) % 1f)
                val ringR = baseR * (1.02f + wave * (0.34f + clampedAudio * 0.14f))
                val ringPath = buildOrganicPath(
                    cx = cx,
                    cy = cy,
                    baseRadius = ringR,
                    phase = phase * 0.7f,
                    ripple = effRipple * 0.55f,
                    lobes = 5f,
                    seedOffset = r * 2.1f,
                )
                drawPath(
                    path = ringPath,
                    color = BurnishedAmber.copy(alpha = (1f - wave) * amber * 0.24f),
                    style = Stroke(width = minDim * 0.0045f),
                )
            }
        }

        // 3. Outer volumetric obsidian-ferrofluid body
        val outerPath = buildOrganicPath(
            cx = cx,
            cy = cy,
            baseRadius = baseR,
            phase = phase,
            ripple = effRipple,
            lobes = lobes,
            seedOffset = 0f,
        )

        if (strokeOnly > 0.5f) {
            drawPath(path = outerPath, color = Color(0xFF161619).copy(alpha = 0.85f))
            drawPath(
                path = outerPath,
                color = ContourRim,
                style = Stroke(width = minDim * 0.006f),
            )
            return@Canvas
        }

        val bodyBrush = if (amber < 0.04f) {
            Brush.radialGradient(
                0.0f to Color(0xFF282725),
                0.55f to Color(0xFF1B1B1D),
                1.0f to Color(0xFF121214),
                center = Offset(cx - baseR * 0.28f, cy - baseR * 0.30f),
                radius = baseR * 1.30f,
            )
        } else {
            Brush.radialGradient(
                0.0f to Color(0xFF3C3224),
                0.45f to Color(0xFF201D18),
                1.0f to Color(0xFF11100E),
                center = Offset(cx - baseR * 0.28f, cy - baseR * 0.30f),
                radius = baseR * 1.30f,
            )
        }
        drawPath(path = outerPath, brush = bodyBrush)

        drawPath(
            path = outerPath,
            color = if (amber < 0.04f) {
                MattePebbleRim
            } else {
                AlabasterBone.copy(alpha = 0.22f + amber * 0.14f)
            },
            style = Stroke(width = minDim * 0.005f),
        )

        // 4. Sculptural silk folds & subsurface amber caustics clipped inside main contour
        clipPath(outerPath) {
            val layers = 4
            for (i in 0 until layers) {
                val f = i.toFloat() / layers
                val ox = cos(phase * 0.9f + i * 1.57f) * baseR * (0.12f + f * 0.08f)
                val oy = sin(phase * 0.7f + i * 1.30f) * baseR * (0.12f + f * 0.06f)
                val lr = baseR * (0.86f - f * 0.16f)
                val layerPath = buildOrganicPath(
                    cx = cx + ox,
                    cy = cy + oy,
                    baseRadius = lr,
                    phase = phase * (1.1f + f * 0.4f),
                    ripple = effRipple * 1.15f,
                    lobes = (lobes - (i % 2)).coerceAtLeast(3f),
                    seedOffset = i * 1.45f,
                )

                val layerBrush = if (amber < 0.04f) {
                    Brush.radialGradient(
                        0.0f to Color(0xFF2A2825).copy(alpha = 0.45f),
                        1.0f to Color.Transparent,
                        center = Offset(cx + ox - lr * 0.2f, cy + oy - lr * 0.15f),
                        radius = lr,
                    )
                } else {
                    val coreAlpha = amber * (if (i == layers - 1) 0.65f else 0.26f)
                    Brush.radialGradient(
                        0.0f to BurnishedAmber.copy(alpha = coreAlpha),
                        0.45f to AmberDeep.copy(alpha = amber * 0.30f),
                        1.0f to ObsidianCanvas.copy(alpha = 0f),
                        center = Offset(cx + ox - lr * 0.2f, cy + oy - lr * 0.15f),
                        radius = lr,
                    )
                }
                drawPath(path = layerPath, brush = layerBrush)

                val rimAlpha = if (amber < 0.04f) {
                    (0.06f - f * 0.01f).coerceAtLeast(0.02f)
                } else {
                    (0.20f + clampedAudio * 0.18f) * (1f - f * 0.55f)
                }
                drawPath(
                    path = layerPath,
                    color = AlabasterBone.copy(alpha = rimAlpha),
                    style = Stroke(width = minDim * (if (i == 0) 0.0052f else 0.003f)),
                )
            }

            // 5. Inner burnished amber ember core
            if (amber > 0.04f) {
                val coreR = baseR * (0.34f + clampedAudio * 0.14f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.00f to AlabasterBone.copy(alpha = amber * 0.46f),
                        0.32f to BurnishedAmber.copy(alpha = amber * 0.58f),
                        0.75f to AmberDeep.copy(alpha = amber * 0.22f),
                        1.00f to Color.Transparent,
                        center = Offset(cx, cy),
                        radius = coreR,
                    ),
                    radius = coreR,
                    center = Offset(cx, cy),
                )
            }
        }
    }
}

private fun buildOrganicPath(
    cx: Float,
    cy: Float,
    baseRadius: Float,
    phase: Float,
    ripple: Float,
    lobes: Float,
    seedOffset: Float,
): Path {
    val steps = 96
    val xs = FloatArray(steps + 1)
    val ys = FloatArray(steps + 1)
    val twoPi = (2.0 * PI).toFloat()

    for (i in 0..steps) {
        val a = (i.toFloat() / steps) * twoPi
        val w1 = sin(a * lobes + phase * 1.1f + seedOffset) * 0.55f
        val w2 = cos(a * (lobes + 2f) - phase * 0.78f + seedOffset * 1.7f) * 0.30f
        val w3 = sin(a * 2f + phase * 0.45f - seedOffset * 0.8f) * 0.15f
        val r = baseRadius * (1f + (w1 + w2 + w3) * ripple * 0.24f)
        xs[i] = cx + cos(a) * r
        ys[i] = cy + sin(a) * r
    }

    return Path().apply {
        moveTo(xs[0], ys[0])
        for (i in 1..steps) {
            val mx = (xs[i - 1] + xs[i]) * 0.5f
            val my = (ys[i - 1] + ys[i]) * 0.5f
            quadraticTo(xs[i - 1], ys[i - 1], mx, my)
        }
        close()
    }
}
