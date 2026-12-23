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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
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
        scale = 1.00f, ripple = 0.22f, lobes = 4f, spin = 0.24f, amber = 0.44f, glow = 0.30f, strokeOnly = 0f,
    )
    AssistantStatus.WAKE_DETECTED -> BlobVisualTarget(
        scale = 1.13f, ripple = 0.46f, lobes = 5f, spin = 1.05f, amber = 1.00f, glow = 0.92f, strokeOnly = 0f,
    )
    AssistantStatus.LISTENING -> BlobVisualTarget(
        scale = 1.08f, ripple = 0.72f, lobes = 6f, spin = 0.52f, amber = 0.90f, glow = 0.68f, strokeOnly = 0f,
    )
    AssistantStatus.PROCESSING -> BlobVisualTarget(
        scale = 0.92f, ripple = 0.28f, lobes = 5f, spin = 1.45f, amber = 0.94f, glow = 0.58f, strokeOnly = 0f,
    )
    AssistantStatus.SPEAKING -> BlobVisualTarget(
        scale = 1.04f, ripple = 0.60f, lobes = 5f, spin = 0.64f, amber = 1.00f, glow = 0.80f, strokeOnly = 0f,
    )
    AssistantStatus.INACTIVE -> BlobVisualTarget(
        scale = 0.88f, ripple = 0.08f, lobes = 4f, spin = 0.00f, amber = 0.00f, glow = 0.00f, strokeOnly = 0f,
    )
    AssistantStatus.PERMISSION_REQUIRED -> BlobVisualTarget(
        scale = 0.86f, ripple = 0.10f, lobes = 4f, spin = 0.00f, amber = 0.00f, glow = 0.00f, strokeOnly = 1f,
    )
}

/**
 * Unified procedural organic Jarvis Blob rendered via Jetpack Compose [Canvas].
 *
 * Distinct sculptural motion per state:
 * - [AssistantStatus.INACTIVE]: solid matte anodized pebble, frame loop stopped.
 * - [AssistantStatus.IDLE]: slow calm breathing silhouette with subtle amber core.
 * - [AssistantStatus.WAKE_DETECTED]: crisp radial ignition flare ("Yes, sir").
 * - [AssistantStatus.LISTENING]: 6-lobe fluid contour driven live by microphone RMS level.
 * - [AssistantStatus.PROCESSING]: denser core with sleek orbiting vortex arcs.
 * - [AssistantStatus.SPEAKING]: harmonic concentric acoustic wave rings pulsing with speech.
 *
 * Stops its frame loop completely when inactive or when the host lifecycle drops below
 * [Lifecycle.State.RESUMED] (reduces animation/battery whenever the app is not visible).
 */
@Composable
fun JarvisBlob(
    status: AssistantStatus,
    audioLevel: Float,
    modifier: Modifier = Modifier,
) {
    val target = targetFor(status)
    val blobSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 135f)
    val audioSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 220f)

    val scale by animateFloatAsState(target.scale, blobSpring, label = "blobScale")
    val ripple by animateFloatAsState(target.ripple, blobSpring, label = "blobRipple")
    val amber by animateFloatAsState(target.amber, blobSpring, label = "blobAmber")
    val glow by animateFloatAsState(target.glow, blobSpring, label = "blobGlow")
    val strokeOnly by animateFloatAsState(target.strokeOnly, blobSpring, label = "blobStrokeOnly")
    val lobes by animateFloatAsState(target.lobes, blobSpring, label = "blobLobes")

    val rawClampedAudio = when (status) {
        AssistantStatus.LISTENING,
        AssistantStatus.SPEAKING,
        -> audioLevel.coerceIn(0f, 1f)
        AssistantStatus.IDLE -> (audioLevel * 0.25f).coerceIn(0f, 0.22f)
        AssistantStatus.WAKE_DETECTED -> 0.35f
        else -> 0f
    }
    val smoothAudio by animateFloatAsState(rawClampedAudio, audioSpring, label = "blobAudio")

    var phase by remember { mutableFloatStateOf(0f) }
    var elapsedSeconds by remember { mutableFloatStateOf(0f) }
    var wakePulseTime by remember { mutableFloatStateOf(0f) }

    val lifecycleOwner = LocalLifecycleOwner.current
    val shouldAnimate = status != AssistantStatus.INACTIVE &&
        status != AssistantStatus.PERMISSION_REQUIRED

    LaunchedEffect(status) {
        if (status == AssistantStatus.WAKE_DETECTED) {
            wakePulseTime = 0f
        }
    }

    LaunchedEffect(lifecycleOwner, shouldAnimate, target.spin, status) {
        if (!shouldAnimate) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { nanos ->
                    if (lastNanos != 0L) {
                        val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceAtMost(0.05f)
                        elapsedSeconds += dt
                        // Mic level subtly accelerates listening contour flow.
                        val speedBoost = if (status == AssistantStatus.LISTENING) {
                            1f + smoothAudio * 0.9f
                        } else {
                            1f
                        }
                        phase += dt * target.spin * speedBoost
                        if (status == AssistantStatus.WAKE_DETECTED) {
                            wakePulseTime += dt
                        }
                    }
                    lastNanos = nanos
                }
            }
        }
    }

    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val minDim = size.minDimension

        val breath = when (status) {
            AssistantStatus.IDLE -> 1f + sin(elapsedSeconds * 0.95f) * 0.032f
            AssistantStatus.PROCESSING -> 1f + sin(elapsedSeconds * 2.8f) * 0.022f
            else -> 1f
        }
        val audioExpand = when (status) {
            AssistantStatus.LISTENING -> smoothAudio * 0.14f
            AssistantStatus.SPEAKING -> smoothAudio * 0.10f
            AssistantStatus.IDLE -> smoothAudio * 0.05f
            else -> 0f
        }
        val baseR = minDim * 0.30f * scale * breath * (1f + audioExpand)
        val effRipple = ripple + smoothAudio * (if (status == AssistantStatus.LISTENING) 0.56f else 0.40f)

        // 1. Soft internal ambient halo (restrained, never harsh neon)
        if (glow > 0.02f) {
            val haloR = baseR * (1.46f + smoothAudio * 0.24f)
            drawCircle(
                brush = Brush.radialGradient(
                    0.26f to BurnishedAmber.copy(alpha = (glow * 0.16f + smoothAudio * 0.08f).coerceAtMost(0.28f)),
                    0.62f to AmberDeep.copy(alpha = glow * 0.08f),
                    1.00f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = haloR,
                ),
                radius = haloR,
                center = Offset(cx, cy),
            )
        }

        // 2. Wake ignition burst ring (distinct crisp pulse on "Jarvis" detection)
        if (status == AssistantStatus.WAKE_DETECTED) {
            val pulse = (wakePulseTime * 1.45f) % 1f
            val ringR = baseR * (0.95f + pulse * 0.58f)
            drawCircle(
                color = BurnishedAmber.copy(alpha = (1f - pulse) * 0.62f),
                radius = ringR,
                center = Offset(cx, cy),
                style = Stroke(width = minDim * (0.008f * (1f - pulse * 0.5f))),
            )
        }

        // 3. Concentric liquid acoustic ripples when speaking
        if (status == AssistantStatus.SPEAKING) {
            for (r in 0..2) {
                val wave = ((elapsedSeconds * 0.72f + r * 0.33f) % 1f)
                val ringR = baseR * (1.03f + wave * (0.36f + smoothAudio * 0.18f))
                val ringPath = buildOrganicPath(
                    cx = cx,
                    cy = cy,
                    baseRadius = ringR,
                    phase = phase * 0.75f + r * 0.6f,
                    ripple = effRipple * 0.45f,
                    lobes = 5f,
                    seedOffset = r * 2.1f,
                )
                drawPath(
                    path = ringPath,
                    color = BurnishedAmber.copy(alpha = (1f - wave) * amber * (0.20f + smoothAudio * 0.16f)),
                    style = Stroke(width = minDim * 0.0046f),
                )
            }
        }

        // 4. Sleek orbiting vortex arcs when processing / thinking
        if (status == AssistantStatus.PROCESSING) {
            val arcR = baseR * 1.24f
            val topLeft = Offset(cx - arcR, cy - arcR)
            val arcSize = Size(arcR * 2f, arcR * 2f)
            val baseAngle = elapsedSeconds * 115f
            for (i in 0..2) {
                drawArc(
                    color = if (i == 0) BurnishedAmber.copy(alpha = 0.78f) else AlabasterBone.copy(alpha = 0.24f),
                    startAngle = baseAngle + i * 120f,
                    sweepAngle = if (i == 0) 76f else 48f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = minDim * 0.0065f, cap = StrokeCap.Round),
                )
            }
        }

        // 5. Outer volumetric obsidian-ferrofluid body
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
            drawPath(path = outerPath, color = Color(0xFF161619).copy(alpha = 0.90f))
            drawPath(
                path = outerPath,
                color = ContourRim,
                style = Stroke(width = minDim * 0.006f),
            )
            return@Canvas
        }

        // Solid matte anodized pebble for INACTIVE (cleaner than thin wireframe rings)
        if (status == AssistantStatus.INACTIVE && amber < 0.03f) {
            drawPath(
                path = outerPath,
                brush = Brush.radialGradient(
                    0.0f to Color(0xFF34322F),
                    0.48f to Color(0xFF1F1F22),
                    0.88f to Color(0xFF141416),
                    1.0f to Color(0xFF101012),
                    center = Offset(cx - baseR * 0.28f, cy - baseR * 0.30f),
                    radius = baseR * 1.28f,
                ),
            )
            drawPath(
                path = outerPath,
                color = MattePebbleRim,
                style = Stroke(width = minDim * 0.0055f),
            )
            clipPath(outerPath) {
                drawCircle(
                    brush = Brush.radialGradient(
                        0.0f to AlabasterBone.copy(alpha = 0.08f),
                        0.6f to Color.Transparent,
                        center = Offset(cx - baseR * 0.28f, cy - baseR * 0.32f),
                        radius = baseR * 0.72f,
                    ),
                    radius = baseR * 0.72f,
                    center = Offset(cx - baseR * 0.28f, cy - baseR * 0.32f),
                )
            }
            return@Canvas
        }

        drawPath(
            path = outerPath,
            brush = Brush.radialGradient(
                0.0f to Color(0xFF423626),
                0.45f to Color(0xFF211E18),
                1.0f to Color(0xFF11100E),
                center = Offset(cx - baseR * 0.28f, cy - baseR * 0.30f),
                radius = baseR * 1.30f,
            ),
        )

        drawPath(
            path = outerPath,
            color = AlabasterBone.copy(alpha = 0.20f + amber * 0.14f + smoothAudio * 0.14f),
            style = Stroke(width = minDim * 0.0052f),
        )

        // 6. Sculptural silk folds & subsurface amber caustics clipped inside main contour
        clipPath(outerPath) {
            val layers = if (status == AssistantStatus.PROCESSING) 3 else 4
            for (i in 0 until layers) {
                val f = i.toFloat() / layers
                val swirl = if (status == AssistantStatus.PROCESSING) 1.75f else 0.9f
                val ox = cos(phase * swirl + i * 1.57f) * baseR * (0.12f + f * 0.08f)
                val oy = sin(phase * (swirl * 0.85f) + i * 1.30f) * baseR * (0.12f + f * 0.06f)
                val lr = baseR * (0.86f - f * 0.16f)
                val layerPath = buildOrganicPath(
                    cx = cx + ox,
                    cy = cy + oy,
                    baseRadius = lr,
                    phase = phase * (1.15f + f * 0.45f),
                    ripple = effRipple * 1.15f,
                    lobes = (lobes - (i % 2)).coerceAtLeast(3f),
                    seedOffset = i * 1.45f,
                )

                val coreAlpha = amber * (if (i == layers - 1) 0.68f else 0.26f)
                drawPath(
                    path = layerPath,
                    brush = Brush.radialGradient(
                        0.0f to BurnishedAmber.copy(alpha = coreAlpha),
                        0.45f to AmberDeep.copy(alpha = amber * 0.32f),
                        1.0f to ObsidianCanvas.copy(alpha = 0f),
                        center = Offset(cx + ox - lr * 0.2f, cy + oy - lr * 0.15f),
                        radius = lr,
                    ),
                )

                val rimAlpha = (0.18f + smoothAudio * 0.22f) * (1f - f * 0.55f)
                drawPath(
                    path = layerPath,
                    color = AlabasterBone.copy(alpha = rimAlpha),
                    style = Stroke(width = minDim * (if (i == 0) 0.0052f else 0.003f)),
                )
            }

            // 7. Inner burnished amber ember core
            val coreR = baseR * (0.32f + smoothAudio * 0.20f)
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to AlabasterBone.copy(alpha = amber * 0.52f),
                    0.32f to BurnishedAmber.copy(alpha = amber * 0.64f),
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
