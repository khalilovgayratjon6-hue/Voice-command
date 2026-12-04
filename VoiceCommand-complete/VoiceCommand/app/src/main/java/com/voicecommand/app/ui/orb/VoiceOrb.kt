package com.voicecommand.app.ui.orb

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import com.voicecommand.app.ui.theme.PlasmaCyan
import com.voicecommand.app.ui.theme.PlasmaMagenta
import com.voicecommand.app.ui.theme.PlasmaViolet
import com.voicecommand.app.ui.theme.Starlight
import com.voicecommand.app.voice.VoiceState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class OrbMood(val first: Color, val second: Color, val energy: Float) {
    OFF(Color(0xFF3A3F66), Color(0xFF23264A), 0.08f),
    IDLE(PlasmaViolet, Color(0xFF3454D1), 0.18f),
    AWAITING(PlasmaViolet, PlasmaCyan, 0.28f),
    LISTENING(PlasmaCyan, PlasmaViolet, 0.40f),
    THINKING(PlasmaMagenta, PlasmaViolet, 0.50f),
    SPEAKING(PlasmaCyan, PlasmaMagenta, 0.62f),
    ERROR(Color(0xFFFF5C6C), Color(0xFFFF9D4D), 0.22f),
}

fun VoiceState.mood(): OrbMood = when (this) {
    VoiceState.Off -> OrbMood.OFF
    is VoiceState.Idle -> OrbMood.IDLE
    VoiceState.AwaitingWake -> OrbMood.AWAITING
    is VoiceState.Listening -> OrbMood.LISTENING
    is VoiceState.Processing -> OrbMood.THINKING
    is VoiceState.Speaking -> OrbMood.SPEAKING
    is VoiceState.Failed -> OrbMood.ERROR
}

fun VoiceState.loudness(): Float = (this as? VoiceState.Listening)?.level?.coerceIn(0f, 1f) ?: 0f

/** Seconds since entering composition. Read it only while drawing to avoid recomposition. */
@Composable
fun rememberSeconds(): FloatState {
    val seconds = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) withFrameNanos { seconds.floatValue = (it - start) / 1_000_000_000f }
    }
    return seconds
}

/** A layered plasma sphere whose surface follows the assistant's state and the voice level. */
@Composable
fun VoiceOrb(mood: OrbMood, level: Float, modifier: Modifier = Modifier) {
    val seconds = rememberSeconds()
    val first by animateColorAsState(mood.first, tween(600), label = "first")
    val second by animateColorAsState(mood.second, tween(600), label = "second")
    val energy by animateFloatAsState(
        targetValue = mood.energy + level * 0.6f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "energy",
    )
    val path = remember { Path() }

    Canvas(modifier) {
        val t = seconds.floatValue
        val breath = sin(t * if (mood == OrbMood.SPEAKING) 7f else 1.6f)
        val base = size.minDimension * 0.28f * (1f + energy * 0.14f + breath * 0.025f)

        drawCircle(
            brush = Brush.radialGradient(
                listOf(first.copy(alpha = 0.38f + energy * 0.2f), Color.Transparent),
                center = center,
                radius = size.minDimension * 0.5f,
            ),
            radius = size.minDimension * 0.5f,
        )
        if (mood == OrbMood.LISTENING) ripples(t, base, first)

        repeat(3) { layer ->
            blob(path, base * (1f - layer * 0.08f), energy, t, layer)
            drawPath(
                path = path,
                brush = Brush.linearGradient(
                    listOf(first.copy(alpha = 0.55f), second.copy(alpha = 0.35f)),
                    start = orbit(t * 0.7f + layer * 2f, base),
                    end = orbit(t * 0.7f + layer * 2f + PI.toFloat(), base),
                ),
                blendMode = BlendMode.Plus,
            )
            drawPath(path, Starlight.copy(alpha = 0.18f), style = Stroke(width = size.minDimension * 0.004f))
        }

        drawCircle(
            brush = Brush.radialGradient(
                listOf(Starlight.copy(alpha = 0.85f), first.copy(alpha = 0.25f), Color.Transparent),
                center = center,
                radius = base * (0.55f + energy * 0.2f),
            ),
            radius = base * (0.55f + energy * 0.2f),
        )
        if (mood == OrbMood.THINKING) orbitingArcs(t, base * 1.42f, first, second)
    }
}

private fun DrawScope.orbit(angle: Float, radius: Float) =
    Offset(center.x + cos(angle) * radius, center.y + sin(angle) * radius)

private fun DrawScope.blob(path: Path, radius: Float, energy: Float, t: Float, layer: Int) {
    path.rewind()
    val points = 90
    for (i in 0..points) {
        val angle = (i % points) / points.toFloat() * 2f * PI.toFloat()
        // Whole-number frequencies keep the outline closed without a seam.
        val wobble = sin(angle * (3 + layer) + t * (1.4f + layer * 0.5f)) * 0.6f +
            sin(angle * (5 + layer) - t * (2.1f + layer * 0.3f)) * 0.4f
        val r = radius * (1f + wobble * (0.04f + energy * 0.16f))
        val x = center.x + cos(angle) * r
        val y = center.y + sin(angle) * r
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
}

private fun DrawScope.ripples(t: Float, base: Float, color: Color) {
    repeat(3) { index ->
        val progress = (t * 0.55f + index / 3f) % 1f
        drawCircle(
            color = color.copy(alpha = (1f - progress) * 0.35f),
            radius = base * (1.1f + progress * 0.65f),
            style = Stroke(width = size.minDimension * 0.006f),
        )
    }
}

private fun DrawScope.orbitingArcs(t: Float, radius: Float, first: Color, second: Color) {
    val topLeft = Offset(center.x - radius, center.y - radius)
    val area = Size(radius * 2, radius * 2)
    val stroke = Stroke(width = size.minDimension * 0.012f, cap = StrokeCap.Round)
    drawArc(first, startAngle = t * 220f, sweepAngle = 70f, useCenter = false, topLeft = topLeft, size = area, style = stroke)
    drawArc(second, startAngle = 180f - t * 160f, sweepAngle = 50f, useCenter = false, topLeft = topLeft, size = area, style = stroke)
}

/** Flowing ribbons under the orb; they swell with speech. */
@Composable
fun VoiceWaves(mood: OrbMood, level: Float, modifier: Modifier = Modifier) {
    val seconds = rememberSeconds()
    val amplitude by animateFloatAsState(
        targetValue = when (mood) {
            OrbMood.LISTENING -> 0.18f + level * 0.82f
            OrbMood.SPEAKING -> 0.6f
            OrbMood.THINKING -> 0.25f
            OrbMood.OFF -> 0.02f
            else -> 0.08f
        },
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "amplitude",
    )
    val path = remember { Path() }
    Canvas(modifier) {
        val t = seconds.floatValue
        listOf(mood.first, mood.second, PlasmaMagenta).forEachIndexed { layer, color ->
            path.rewind()
            val steps = 80
            for (i in 0..steps) {
                val x = i / steps.toFloat()
                val envelope = sin(x * PI.toFloat())
                val wave = sin(x * (9f + layer * 3f) + t * (3.5f + layer)) *
                    sin(x * 4f - t * (1.3f + layer * 0.4f))
                val y = size.height / 2f + wave * envelope * amplitude * size.height * 0.48f
                if (i == 0) path.moveTo(0f, y) else path.lineTo(x * size.width, y)
            }
            drawPath(
                path,
                color.copy(alpha = 0.75f - layer * 0.18f),
                style = Stroke(width = (3f - layer * 0.7f) * density, cap = StrokeCap.Round),
                blendMode = BlendMode.Plus,
            )
        }
    }
}

/** Slowly drifting colour fields behind every screen. */
@Composable
fun AuroraBackground(modifier: Modifier = Modifier) {
    val seconds = rememberSeconds()
    Canvas(modifier) {
        val t = seconds.floatValue * 0.12f
        listOf(PlasmaViolet, PlasmaCyan, PlasmaMagenta).forEachIndexed { index, color ->
            val phase = t + index * 2.1f
            val at = Offset(size.width * (0.5f + 0.45f * cos(phase)), size.height * (0.35f + 0.3f * sin(phase * 1.3f)))
            val radius = size.maxDimension * 0.42f
            drawCircle(
                brush = Brush.radialGradient(listOf(color.copy(alpha = 0.13f), Color.Transparent), at, radius),
                radius = radius,
                center = at,
            )
        }
    }
}
