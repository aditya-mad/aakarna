package com.aakarna.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Animated live waveform bar visualizer based on decibel levels.
 */
@Composable
fun WaveformVisualizer(
    decibels: Float,
    isCapturing: Boolean,
    modifier: Modifier = Modifier,
    barCount: Int = 28,
    maxBarHeight: Dp = 48.dp,
    barWidth: Dp = 3.dp,
    barColor: Color = MaterialTheme.colorScheme.primary
) {
    // Normalize dB (-60 to 0) into (0.05 to 1.0)
    val normalizedEnergy = if (isCapturing) {
        ((decibels + 60f) / 60f).coerceIn(0.08f, 1.0f)
    } else {
        0.05f
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(maxBarHeight),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until barCount) {
            val variance = 0.4f + 0.6f * (sinMultiplier(i, barCount))
            val targetHeightFraction = if (isCapturing) {
                (normalizedEnergy * variance).coerceIn(0.08f, 1.0f)
            } else {
                0.08f
            }

            val animatedHeight by animateFloatAsState(
                targetValue = targetHeightFraction,
                animationSpec = tween(durationMillis = 120),
                label = "bar_anim_$i"
            )

            Box(
                modifier = Modifier
                    .width(barWidth)
                    .height(maxBarHeight * animatedHeight)
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (isCapturing) barColor.copy(alpha = 0.5f + (animatedHeight * 0.5f))
                        else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                    )
            )
        }
    }
}

private fun sinMultiplier(index: Int, total: Int): Float {
    val progress = index.toFloat() / total
    return (kotlin.math.sin(progress * Math.PI)).toFloat()
}
