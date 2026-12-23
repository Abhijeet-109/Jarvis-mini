package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.jarvis.assistant.core.model.AssistantStatus
import com.jarvis.assistant.ui.theme.AlabasterBone
import com.jarvis.assistant.ui.theme.AmberDeep
import com.jarvis.assistant.ui.theme.BurnishedAmber
import com.jarvis.assistant.ui.theme.ContourRim
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

private const val PARTICLE_COUNT = 1_440

private data class ParticleTarget(
    val radiusScale: Float,
    val noiseAmp: Float,
    val spinSpeed: Float,
    val amberMix: Float,
    val glowAlpha: Float,
    val ringOnly: Float,
)

private fun particleTargetFor(status: AssistantStatus): ParticleTarget = when (status) {
    AssistantStatus.IDLE -> ParticleTarget(
        radiusScale = 1.00f, noiseAmp = 0.055f, spinSpeed = 0.28f, amberMix = 0.56f, glowAlpha = 0.28f, ringOnly = 0f,
    )
    AssistantStatus.WAKE_DETECTED -> ParticleTarget(
        radiusScale = 1.16f, noiseAmp = 0.14f, spinSpeed = 1.10f, amberMix = 1.00f, glowAlpha = 0.85f, ringOnly = 0f,
    )
    AssistantStatus.LISTENING -> ParticleTarget(
        radiusScale = 1.08f, noiseAmp = 0.13f, spinSpeed = 0.62f, amberMix = 0.92f, glowAlpha = 0.64f, ringOnly = 0f,
    )
    AssistantStatus.PROCESSING -> ParticleTarget(
        radiusScale = 0.88f, noiseAmp = 0.09f, spinSpeed = 1.85f, amberMix = 0.95f, glowAlpha = 0.54f, ringOnly = 0f,
    )
    AssistantStatus.SPEAKING -> ParticleTarget(
        radiusScale = 1.05f, noiseAmp = 0.15f, spinSpeed = 0.72f, amberMix = 1.00f, glowAlpha = 0.76f, ringOnly = 0f,
    )
    AssistantStatus.INACTIVE -> ParticleTarget(
        radiusScale = 0.82f, noiseAmp = 0.015f, spinSpeed = 0.00f, amberMix = 0.00f, glowAlpha = 0.00f, ringOnly = 0f,
    )
    AssistantStatus.PERMISSION_REQUIRED -> ParticleTarget(
        radiusScale = 0.84f, noiseAmp = 0.02f, spinSpeed = 0.00f, amberMix = 0.00f, glowAlpha = 0.00f, ringOnly = 1f,
    )
}

/**
 * 3D Fibonacci-sphere particle core rendered on Jetpack Compose [Canvas] (~1,440 points).
 *
 * - Zero heap allocations inside the draw loop for smooth frame pacing on Realme 7.
 * - Distinct idle, wake flare, listening (live mic RMS), thinking (orbital swirl),
 *   and speaking (live Cartesia PCM amplitude or TTS cadence) motion.
 * - Drag horizontally/vertically to spin and disturb particles with smooth momentum decay.
 * - Completely halts its animation loop when inactive or when lifecycle < [Lifecycle.State.RESUMED].
 */
@Composable
fun JarvisBlob(
    status: AssistantStatus,
    audioLevel: Float,
    modifier: Modifier = Modifier,
) {
    val target = particleTargetFor(status)
    val stateSpring = spring<Float>(dampingRatio = 0.82f, stiffness = 135f)
    val audioSpring = spring<Float>(dampingRatio = 0.68f, stiffness = 240f)

    val radiusScale by animateFloatAsState(target.radiusScale, stateSpring, label = "pRadius")
    val noiseAmp by animateFloatAsState(target.noiseAmp, stateSpring, label = "pNoise")
    val amberMix by animateFloatAsState(target.amberMix, stateSpring, label = "pAmber")
    val glowAlpha by animateFloatAsState(target.glowAlpha, stateSpring, label = "pGlow")
    val ringOnly by animateFloatAsState(target.ringOnly, stateSpring, label = "pRing")

    val rawAudio = when (status) {
        AssistantStatus.LISTENING,
        AssistantStatus.SPEAKING,
        -> audioLevel.coerceIn(0f, 1f)
        AssistantStatus.IDLE -> (audioLevel * 0.28f).coerceIn(0f, 0.25f)
        AssistantStatus.WAKE_DETECTED -> 0.45f
        else -> 0f
    }
    val smoothAudio by animateFloatAsState(rawAudio, audioSpring, label = "pAudio")

    // Precomputed unit Fibonacci sphere coordinates (zero allocations during draw).
    val sphere = remember { FibonacciSphere.create(PARTICLE_COUNT) }

    var yaw by remember { mutableFloatStateOf(0f) }
    var pitch by remember { mutableFloatStateOf(0.24f) }
    var velYaw by remember { mutableFloatStateOf(0f) }
    var velPitch by remember { mutableFloatStateOf(0f) }
    var disturbEnergy by remember { mutableFloatStateOf(0f) }
    var elapsed by remember { mutableFloatStateOf(0f) }
    var wakePulseTime by remember { mutableFloatStateOf(0f) }

    val lifecycleOwner = LocalLifecycleOwner.current
    val shouldAnimate = status != AssistantStatus.INACTIVE &&
        status != AssistantStatus.PERMISSION_REQUIRED

    LaunchedEffect(status) {
        if (status == AssistantStatus.WAKE_DETECTED) {
            wakePulseTime = 0f
        }
    }

    LaunchedEffect(lifecycleOwner, shouldAnimate, target.spinSpeed, status) {
        if (!shouldAnimate) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { nanos ->
                    if (lastNanos != 0L) {
                        val dt = ((nanos - lastNanos) / 1_000_000_000f).coerceAtMost(0.05f)
                        elapsed += dt
                        val audioBoost = if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) {
                            1f + smoothAudio * 0.85f
                        } else {
                            1f
                        }
                        yaw += dt * target.spinSpeed * audioBoost + velYaw * dt
                        pitch = (pitch + velPitch * dt).coerceIn(-1.15f, 1.15f)
                        // Exponential momentum decay for interactive drag.
                        val decay = 0.92f
                        velYaw *= decay
                        velPitch *= decay
                        disturbEnergy *= 0.94f
                        if (status == AssistantStatus.WAKE_DETECTED) {
                            wakePulseTime += dt
                        }
                    }
                    lastNanos = nanos
                }
            }
        }
    }

    val dragModifier = Modifier.pointerInput(Unit) {
        detectDragGestures { change, dragAmount ->
            change.consume()
            yaw += dragAmount.x * 0.008f
            pitch = (pitch + dragAmount.y * 0.006f).coerceIn(-1.15f, 1.15f)
            velYaw = (dragAmount.x * 0.22f).coerceIn(-4f, 4f)
            velPitch = (dragAmount.y * 0.16f).coerceIn(-3f, 3f)
            disturbEnergy = (disturbEnergy + 0.18f).coerceAtMost(1f)
        }
    }

    Canvas(modifier = modifier.then(dragModifier)) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val minDim = size.minDimension

        val breath = when (status) {
            AssistantStatus.IDLE -> 1f + sin(elapsed * 0.95f) * 0.032f
            AssistantStatus.PROCESSING -> 1f + sin(elapsed * 2.9f) * 0.025f
            else -> 1f
        }
        val baseR = minDim * 0.34f * radiusScale * breath * (1f + smoothAudio * 0.11f)

        // 1. Subtle volumetric amber ambient core (Acoustic Obsidian restraint)
        if (glowAlpha > 0.02f) {
            val haloR = baseR * (1.38f + smoothAudio * 0.22f)
            drawCircle(
                brush = Brush.radialGradient(
                    0.00f to BurnishedAmber.copy(alpha = (glowAlpha * 0.28f + smoothAudio * 0.12f).coerceAtMost(0.42f)),
                    0.46f to AmberDeep.copy(alpha = glowAlpha * 0.13f),
                    1.00f to Color.Transparent,
                    center = Offset(cx, cy),
                    radius = haloR,
                ),
                radius = haloR,
                center = Offset(cx, cy),
            )
        }

        // 2. Wake ignition burst ring
        if (status == AssistantStatus.WAKE_DETECTED) {
            val pulse = (wakePulseTime * 1.4f) % 1f
            val ringR = baseR * (0.96f + pulse * 0.52f)
            drawCircle(
                color = BurnishedAmber.copy(alpha = (1f - pulse) * 0.55f),
                radius = ringR,
                center = Offset(cx, cy),
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = minDim * 0.005f),
            )
        }

        val cosY = cos(yaw)
        val sinY = sin(yaw)
        val cosP = cos(pitch)
        val sinP = sin(pitch)

        val effNoise = noiseAmp + smoothAudio * (if (status == AssistantStatus.LISTENING) 0.22f else 0.16f) +
            disturbEnergy * 0.18f
        val timeFreq = when (status) {
            AssistantStatus.PROCESSING -> elapsed * 3.4f
            AssistantStatus.SPEAKING -> elapsed * 2.8f
            AssistantStatus.LISTENING -> elapsed * 2.5f
            AssistantStatus.WAKE_DETECTED -> elapsed * 3.8f
            else -> elapsed * 1.0f
        }
        val fov = 2.6f
        val count = sphere.count
        val xs = sphere.x
        val ys = sphere.y
        val zs = sphere.z
        val seeds = sphere.seed

        val dotScale = minDim * 0.0052f
        val inactiveBase = Color(0xFF5A5751)

        // 3. Draw 3D projected particles (depth-attenuated brightness & size)
        for (i in 0 until count) {
            val bx = xs[i]
            val by = ys[i]
            val bz = zs[i]

            // Keep hollow silhouette for PERMISSION_REQUIRED
            if (ringOnly > 0.5f && bz < -0.25f) continue

            // Lightweight harmonic 3D displacement field (no GC, smooth organic flow)
            val disp = if (effNoise > 0.01f) {
                val n1 = sin(bx * 3.8f + timeFreq + seeds[i]) * cos(by * 3.5f - timeFreq * 0.8f)
                val n2 = sin(bz * 4.2f + timeFreq * 1.2f)
                val swirl = if (status == AssistantStatus.PROCESSING) {
                    sin(by * 7.5f - elapsed * 4.5f) * 0.45f
                } else {
                    0f
                }
                1f + (n1 * 0.65f + n2 * 0.35f + swirl) * effNoise
            } else {
                1f
            }

            val px = bx * disp
            val py = by * disp
            val pz = bz * disp

            // Rotate Y (yaw) then X (pitch)
            val rx = px * cosY + pz * sinY
            val rz1 = -px * sinY + pz * cosY
            val ry = py * cosP - rz1 * sinP
            val rz = py * sinP + rz1 * cosP

            val depth = (rz + 1f) * 0.5f // 0 (back) .. 1 (front)
            val perspective = fov / (fov - rz * 0.72f)
            val sx = cx + rx * baseR * perspective
            val sy = cy + ry * baseR * perspective

            // Back-hemisphere particles dimmer & smaller for true 3D volumetric illusion.
            val alpha = when {
                ringOnly > 0.5f -> (0.14f + depth * 0.34f).coerceIn(0f, 1f)
                amberMix < 0.05f -> (0.08f + depth * 0.28f).coerceIn(0f, 1f)
                else -> (0.10f + depth * 0.68f + smoothAudio * depth * 0.22f).coerceIn(0f, 1f)
            }
            val dotR = dotScale * (0.45f + depth * 0.85f) * (1f + smoothAudio * 0.28f)

            val particleColor = when {
                ringOnly > 0.5f -> ContourRim.copy(alpha = alpha)
                amberMix < 0.05f -> inactiveBase.copy(alpha = alpha)
                status == AssistantStatus.PROCESSING && kotlin.math.abs(ry) < 0.22f ->
                    AlabasterBone.copy(alpha = alpha)
                depth > 0.82f && (status == AssistantStatus.SPEAKING || status == AssistantStatus.WAKE_DETECTED) ->
                    AlabasterBone.copy(alpha = alpha)
                else -> lerpColor(AmberDeep, BurnishedAmber, (depth * 0.85f + amberMix * 0.3f).coerceIn(0f, 1f))
                    .copy(alpha = alpha)
            }

            drawCircle(
                color = particleColor,
                radius = dotR,
                center = Offset(sx, sy),
            )
        }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color = Color(
    red = a.red + (b.red - a.red) * t,
    green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t,
    alpha = 1f,
)

private class FibonacciSphere(
    val count: Int,
    val x: FloatArray,
    val y: FloatArray,
    val z: FloatArray,
    val seed: FloatArray,
) {
    companion object {
        fun create(count: Int): FibonacciSphere {
            val xs = FloatArray(count)
            val ys = FloatArray(count)
            val zs = FloatArray(count)
            val seeds = FloatArray(count)
            val goldenAngle = (PI * (3.0 - sqrt(5.0))).toFloat()

            for (i in 0 until count) {
                val t = (i + 0.5f) / count.toFloat()
                val phi = acos(1f - 2f * t)
                val theta = goldenAngle * i
                val sinPhi = sin(phi)
                xs[i] = cos(theta) * sinPhi
                ys[i] = cos(phi)
                zs[i] = sin(theta) * sinPhi
                seeds[i] = (i * 0.37f) % 6.28318f
            }
            return FibonacciSphere(count, xs, ys, zs, seeds)
        }
    }
}
