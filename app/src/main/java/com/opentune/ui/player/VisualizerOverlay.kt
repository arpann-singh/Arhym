package com.opentune.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import com.opentune.data.settings.VisualizerStyle
import com.opentune.ui.theme.rememberBatteryThrottle
import kotlin.math.PI
import kotlin.math.sin

/**
 * Lightweight Compose audio visualizer supporting Off, Ambient, Spectrum Bars, and Waveform (Roadmap C3).
 * Automatically throttles or yields when Battery Saver is active (Roadmap A3).
 */
@Composable
fun VisualizerOverlay(
    style: VisualizerStyle,
    isPlaying: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    if (style == VisualizerStyle.OFF || !isPlaying) return
    val batteryThrottled = rememberBatteryThrottle()
    if (batteryThrottled && style == VisualizerStyle.AMBIENT) return

    val transition = rememberInfiniteTransition(label = "visualizer")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(if (batteryThrottled) 2800 else 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "phase",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        when (style) {
            VisualizerStyle.OFF -> Unit
            VisualizerStyle.AMBIENT -> {
                val pulse = 0.5f + 0.5f * sin(phase)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.22f * pulse), Color.Transparent),
                        center = Offset(w * 0.5f, h * 0.5f),
                        radius = (minOf(w, h) * (0.45f + 0.12f * pulse)).coerceAtLeast(1f),
                    ),
                    radius = minOf(w, h) * 0.6f,
                    center = Offset(w * 0.5f, h * 0.5f),
                )
            }
            VisualizerStyle.SPECTRUM -> {
                val bars = if (batteryThrottled) 14 else 24
                val gap = w / (bars * 2.2f)
                val barW = (w - gap * (bars + 1)) / bars
                val baseAlpha = 0.42f
                for (i in 0 until bars) {
                    val norm = i / bars.toFloat()
                    val amp = (0.25f + 0.7f * kotlin.math.abs(sin(phase + norm * 5.2f)) * (0.6f + 0.4f * sin(phase * 2f + i)))
                        .coerceIn(0.12f, 1f)
                    val barH = h * 0.45f * amp
                    val x = gap + i * (barW + gap)
                    drawRoundRect(
                        color = accent.copy(alpha = baseAlpha),
                        topLeft = Offset(x, h - barH),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    )
                }
            }
            VisualizerStyle.WAVEFORM -> {
                val path = Path()
                val steps = if (batteryThrottled) 28 else 56
                val midY = h * 0.5f
                for (i in 0..steps) {
                    val x = w * (i / steps.toFloat())
                    val env = sin((i / steps.toFloat()) * PI).toFloat()
                    val y = midY + sin(phase * 2f + i * 0.45f) * (h * 0.24f) * env
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = accent.copy(alpha = 0.55f),
                    style = Stroke(width = 4f, cap = StrokeCap.Round),
                )
            }
        }
    }
}
