package com.aakarna.app.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aakarna.app.audio.buffer.AudioEngineMode
import com.aakarna.app.audio.buffer.RollingBufferState
import com.aakarna.app.ui.theme.LuminescentEmerald
import com.aakarna.app.ui.theme.RefinedCrimson

/**
 * Hero circular visualizer ring displaying the live buffer fill state,
 * ambient glow pulse, active recording duration, and RAM allocation.
 */
@Composable
fun CircularBufferProgressRing(
    state: RollingBufferState,
    modifier: Modifier = Modifier,
    size: Dp = 260.dp,
    strokeWidth: Dp = 14.dp
) {
    val animatedProgress by animateFloatAsState(
        targetValue = if (state.mode == AudioEngineMode.RETROSPECTIVE) state.fillFraction else 1.0f,
        animationSpec = tween(durationMillis = 500, easing = FastOutSlowInEasing),
        label = "buffer_fill_anim"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "pulse_anim")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.98f,
        targetValue = 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_scale"
    )

    val activeColor = when {
        !state.isCapturing -> MaterialTheme.colorScheme.outline
        state.isPaused -> MaterialTheme.colorScheme.tertiary
        state.mode == AudioEngineMode.CONTINUOUS -> RefinedCrimson
        else -> MaterialTheme.colorScheme.secondary
    }

    val trackColor = MaterialTheme.colorScheme.surfaceVariant

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val canvasSize = this.size.minDimension
            val strokePx = strokeWidth.toPx()
            val arcSize = canvasSize - strokePx
            val topLeft = Offset(strokePx / 2, strokePx / 2)

            // Draw Background Track Ring
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = Size(arcSize, arcSize),
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            // Draw Pulsing Halo & Active Progress Arc
            if (state.isCapturing) {
                // Subtle ambient glow ring
                drawCircle(
                    color = activeColor.copy(alpha = 0.08f),
                    radius = (canvasSize / 2f) * pulseScale,
                    center = center
                )

                val sweep = animatedProgress * 360f
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            activeColor.copy(alpha = 0.7f),
                            activeColor,
                            activeColor.copy(alpha = 0.9f)
                        )
                    ),
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = Size(arcSize, arcSize),
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
            }
        }

        // Center Metric Readout
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = if (state.isCapturing) {
                    if (state.isPaused) "PAUSED" else if (state.mode == AudioEngineMode.CONTINUOUS) "REC CONTINUOUS" else "BUFFERING"
                } else "IDLE",
                style = MaterialTheme.typography.labelSmall,
                color = activeColor,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = state.currentDurationFormatted,
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = if (state.mode == AudioEngineMode.RETROSPECTIVE) {
                    "${state.usedMemoryFormatted} / ${state.allocatedMemoryFormatted}"
                } else {
                    "${state.activeProfile.sampleRate / 1000} kHz Direct-to-file"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (state.isSpeechDetected && state.isCapturing) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "• Voice Detected •",
                    style = MaterialTheme.typography.labelSmall,
                    color = LuminescentEmerald,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}
