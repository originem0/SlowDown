package com.sharonZ.slowdown.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import com.sharonZ.slowdown.ui.theme.DeepPine
import com.sharonZ.slowdown.ui.theme.Pine
import com.sharonZ.slowdown.ui.theme.Sunlight

/** Draw on a fixed artboard so the sun stays round on narrow and wide windows. */
@Composable
fun Landscape(modifier: Modifier = Modifier, behindText: Boolean = false) {
    Canvas(modifier) {
        val factor = maxOf(size.width / 360f, size.height / 180f)
        drawRect(Brush.verticalGradient(listOf(Color(0xFF397E73), Color(0xFF8FCEAF), Pine)))
        withTransform({
            translate(size.width - 360f * factor, (size.height - 180f * factor) / 2)
            scale(factor, factor, Offset.Zero)
        }) {
            val sun = Offset(271f, 65f)
            drawCircle(Sunlight.copy(alpha = 0.09f), 64f, sun)
            drawCircle(Sunlight.copy(alpha = 0.17f), 43f, sun)
            drawCircle(Sunlight, 26f, sun)
            fun ridge(color: Color, start: Float, draw: Path.() -> Unit) {
                drawPath(Path().apply {
                    moveTo(0f, start)
                    draw()
                    lineTo(360f, 180f)
                    lineTo(0f, 180f)
                    close()
                }, color)
            }
            ridge(Color(0xFF63A38B), 90f) {
                cubicTo(80f, 110f, 164f, 34f, 230f, 73f)
                cubicTo(285f, 104f, 313f, 47f, 360f, 57f)
            }
            ridge(Color(0xFF317A6B), 89f) {
                cubicTo(92f, 49f, 129f, 69f, 226f, 95f)
                cubicTo(290f, 113f, 317f, 67f, 360f, 74f)
            }
            drawRect(Brush.verticalGradient(listOf(Color(0xFF84C5AE), Color(0xFF24675E)), 103f, 166f),
                Offset(0f, 103f), androidx.compose.ui.geometry.Size(360f, 77f))
            listOf(21f, 11f, 17f, 8f, 12f, 5f).forEachIndexed { i, width ->
                val x = sun.x + if (i % 2 == 0) -3f else 4f
                val y = 106f + i * 5f
                drawLine(Sunlight.copy(alpha = 0.85f - i * 0.11f),
                    Offset(x - width, y), Offset(x + width, y), 1.7f, StrokeCap.Round)
            }
            ridge(Color(0xFF19584F), 79f) {
                cubicTo(130f, 35f, 188f, 122f, 243f, 114f)
                cubicTo(177f, 135f, 346f, 138f, 360f, 150f)
            }
            ridge(Pine, 155f) {
                cubicTo(145f, 104f, 225f, 171f, 290f, 125f)
                cubicTo(320f, 109f, 334f, 86f, 360f, 90f)
            }
            ridge(DeepPine, 111f) {
                cubicTo(198f, 75f, 173f, 195f, 360f, 140f)
            }
            listOf(202f to 44f, 220f to 34f, 231f to 47f).forEach { (x, y) ->
                drawPath(Path().apply {
                    moveTo(x - 6, y - 2)
                    quadraticBezierTo(x - 2, y - 2, x, y + 2)
                    quadraticBezierTo(x + 2, y - 3, x + 7, y - 4)
                }, Pine, style = Stroke(1.3f, cap = StrokeCap.Round))
            }
        }
        if (behindText) {
            drawRect(Brush.horizontalGradient(0f to DeepPine, 0.4f to Pine.copy(alpha = 0.96f),
                0.76f to Color.Transparent))
        }
    }
}
