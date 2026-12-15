package com.sharonZ.slowdown.ui.components

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sharonZ.slowdown.ui.theme.DeepPine
import com.sharonZ.slowdown.ui.theme.Mist
import com.sharonZ.slowdown.ui.theme.Pine
import com.sharonZ.slowdown.ui.theme.SlowDownDesign

@Immutable
data class MindfulBreath(val scale: Float, val inhaling: Boolean? = null)

@Composable
fun rememberMindfulBreath(durationMillis: Int = 4_000): MindfulBreath {
    if (!remember { ValueAnimator.areAnimatorsEnabled() }) return MindfulBreath(1f)

    val transition = rememberInfiniteTransition(label = "mindful_breath")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis * 2, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "breath_phase"
    )
    // Scale alone cannot tell inhalation from exhalation: both pass through the same values.
    val inhaling = phase < 1f
    val expansion = if (inhaling) phase else 2f - phase
    val easedExpansion = SlowDownDesign.Easing.breathing.transform(expansion)
    return MindfulBreath(scale = 0.94f + easedExpansion * 0.14f, inhaling = inhaling)
}

@Composable
fun MindfulAtmosphere(
    breathScale: Float,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.fillMaxSize()) {
        val shortSide = size.minDimension
        val glowCenter = Offset(size.width * 0.5f, size.height * 0.38f)
        drawRect(
            Brush.verticalGradient(
                colors = listOf(DeepPine, Pine, Color(0xFF12322F)),
                startY = 0f,
                endY = size.height
            )
        )
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(accent.copy(alpha = 0.15f), accent.copy(alpha = 0.035f), Color.Transparent),
                center = glowCenter,
                radius = shortSide * 0.8f * breathScale
            ),
            radius = shortSide * 0.8f * breathScale,
            center = glowCenter
        )

        val horizon = Path().apply {
            moveTo(0f, size.height * 0.73f)
            cubicTo(
                size.width * 0.25f, size.height * 0.66f,
                size.width * 0.72f, size.height * 0.82f,
                size.width, size.height * 0.71f
            )
        }
        drawPath(horizon, Mist.copy(alpha = 0.035f), style = Stroke(width = 1.dp.toPx()))
    }
}

@Composable
fun BreathingOrb(
    size: Dp,
    breathScale: Float,
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.widthIn(max = size).fillMaxWidth().aspectRatio(1f)
            .testTag("breathing_orb"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val canvasSize = this.size
            val center = Offset(canvasSize.width / 2f, canvasSize.height / 2f)
            val baseRadius = canvasSize.minDimension * 0.415f
            val radius = baseRadius * breathScale
            val highlight = lerp(accent, Color.White, 0.45f)
            val shade = lerp(accent, Pine, 0.35f)

            // Feather every layer into the canvas so the orb stays open, without a stroked edge.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.07f),
                        accent.copy(alpha = 0.025f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius * 1.6f
                ),
                radius = radius * 1.6f,
                center = center
            )
            drawCircle(
                brush = Brush.radialGradient(
                    0.58f to Color.Transparent,
                    0.78f to accent.copy(alpha = 0.07f),
                    1f to Color.Transparent,
                    center = center,
                    radius = radius * 1.2f
                ),
                radius = radius * 1.2f,
                center = center
            )
            drawCircle(
                brush = Brush.radialGradient(
                    0f to accent.copy(alpha = 0.28f),
                    0.45f to accent.copy(alpha = 0.38f),
                    0.7f to accent.copy(alpha = 0.25f),
                    0.9f to accent.copy(alpha = 0.07f),
                    1f to Color.Transparent,
                    center = center,
                    radius = radius * 1.08f
                ),
                radius = radius * 1.08f,
                center = center
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        shade.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = Offset(center.x + radius * 0.16f, center.y + radius * 0.2f),
                    radius = radius * 0.9f
                ),
                radius = radius * 0.9f,
                center = center
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        highlight.copy(alpha = 0.24f),
                        accent.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = Offset(center.x - radius * 0.24f, center.y - radius * 0.3f),
                    radius = radius * 0.9f
                ),
                radius = radius * 0.9f,
                center = center
            )
        }
        content()
    }
}
