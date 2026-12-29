package ragini.mobile.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class LineIconKind { PHONE, CHAT, CLOCK, SEARCH, PERSON, KEY, CHECK, BACK, FORWARD }

/**
 * A small outline icon. Drawn here because the fonts only have these as emoji,
 * which Android shows in full colour. Decoration: it is not read out.
 */
@Composable
fun LineIcon(kind: LineIconKind, color: Color, modifier: Modifier = Modifier, size: Dp = 18.dp) {
    Canvas(modifier.size(size)) {
        // Coordinates below are on a 24 × 24 grid.
        val unit = this.size.minDimension / 24f
        val width = 1.8f * unit
        val stroke = Stroke(width = width, cap = StrokeCap.Round)

        fun at(x: Float, y: Float) = Offset(x * unit, y * unit)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(color, at(x1, y1), at(x2, y2), width, StrokeCap.Round)
        fun circle(x: Float, y: Float, radius: Float) =
            drawCircle(color, radius * unit, at(x, y), style = stroke)
        fun arc(x: Float, y: Float, diameter: Float, start: Float, sweep: Float) = drawArc(
            color = color,
            startAngle = start,
            sweepAngle = sweep,
            useCenter = false,
            topLeft = at(x, y),
            size = Size(diameter * unit, diameter * unit),
            style = stroke,
        )

        when (kind) {
            LineIconKind.PHONE -> {
                drawRoundRect(
                    color = color,
                    topLeft = at(7f, 3f),
                    size = Size(10f * unit, 18f * unit),
                    cornerRadius = CornerRadius(2f * unit),
                    style = stroke,
                )
                line(11f, 17.5f, 13f, 17.5f)
            }
            LineIconKind.CHAT -> {
                // A speech bubble, open at the lower left for its tail.
                arc(4f, 3.5f, 16f, start = 150f, sweep = 330f)
                line(5.07f, 15.5f, 4f, 20f)
                line(4f, 20f, 8f, 18.43f)
            }
            LineIconKind.CLOCK -> {
                circle(12f, 12f, 8.5f)
                line(12f, 12f, 12f, 7f)
                line(12f, 12f, 15.5f, 14f)
            }
            LineIconKind.SEARCH -> {
                circle(10.5f, 10.5f, 6.5f)
                line(15.2f, 15.2f, 20f, 20f)
            }
            LineIconKind.PERSON -> {
                circle(12f, 8f, 4f)
                arc(4.5f, 14f, 15f, start = 180f, sweep = 180f)
            }
            LineIconKind.BACK -> {
                line(14.5f, 6f, 8.5f, 12f)
                line(8.5f, 12f, 14.5f, 18f)
            }
            LineIconKind.FORWARD -> {
                line(9.5f, 6f, 15.5f, 12f)
                line(15.5f, 12f, 9.5f, 18f)
            }
            LineIconKind.CHECK -> {
                line(4.5f, 12.5f, 9.5f, 17.5f)
                line(9.5f, 17.5f, 19.5f, 6.5f)
            }
            LineIconKind.KEY -> {
                circle(7.5f, 12f, 4f)
                line(11.5f, 12f, 21f, 12f)
                line(17.5f, 12f, 17.5f, 15.5f)
                line(21f, 12f, 21f, 15f)
            }
        }
    }
}
