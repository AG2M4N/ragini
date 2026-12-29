package ragini.mobile.ui.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import ragini.core.RevenuePoint
import ragini.core.indianNumber
import ragini.mobile.components.Card
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

private val AXIS = TextStyle(fontSize = 10.sp, fontFeatureSettings = "tnum")

/** @param selected the day picked in the hero, as an index into [series]. */
@Composable
internal fun RevenueTrend(series: List<RevenuePoint>, selected: Int) {
    val bookings = series.sumOf { it.bookings }
    Card {
        CapsLabel("Last 30 days")
        Row(
            modifier = Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = rupeeSign(series.sumOf { it.revenue }),
                style = RaginiText.h1,
                modifier = Modifier.alignByBaseline(),
            )
            Text(
                text = "${indianNumber(bookings)} booking${if (bookings == 1) "" else "s"}",
                style = RaginiText.dim,
                modifier = Modifier.alignByBaseline(),
            )
        }
        if (series.size < 2) {
            Text(
                text = "Not enough data yet",
                style = RaginiText.dim,
                modifier = Modifier.padding(top = Spacing.md),
            )
        } else {
            val measurer = rememberTextMeasurer(cacheSize = 16)
            val peak = series.maxBy { it.revenue }
            val description = "Daily revenue from ${shortDate(series.first().date)} to " +
                "${shortDate(series.last().date)}, highest ${rupeeSign(peak.revenue)} " +
                "on ${shortDate(peak.date)}"
            Canvas(
                Modifier
                    .padding(top = Spacing.md)
                    .fillMaxWidth()
                    .height(150.dp)
                    .semantics { contentDescription = description },
            ) {
                drawTrend(series, selected, measurer)
            }
        }
    }
}

private fun DrawScope.drawTrend(
    series: List<RevenuePoint>,
    selected: Int,
    measurer: TextMeasurer,
) {
    val axisTop = axisTop(series.maxOf { it.revenue })
    val lineHeight = measurer.measure("₹0", AXIS).size.height.toFloat()
    val ticks = listOf(0.0, axisTop / 2, axisTop).map { it to measurer.measure(compactRupees(it), AXIS) }

    // Room for the scale at the left, the peak's label above and the dates below.
    val left = ticks.maxOf { it.second.size.width } + 8.dp.toPx()
    val right = size.width - 7.dp.toPx()
    val top = lineHeight + 10.dp.toPx()
    val bottom = size.height - lineHeight - 8.dp.toPx()
    fun x(index: Int) = left + (right - left) * index / series.lastIndex
    fun y(revenue: Double) = bottom - (bottom - top) * (revenue / axisTop).toFloat()
    fun at(index: Int) = Offset(x(index), y(series[index].revenue))

    ticks.forEach { (value, label) ->
        drawLine(white(0.08f), Offset(left, y(value)), Offset(size.width, y(value)), 1.dp.toPx())
        drawText(label, RaginiColors.paperDim, Offset(0f, y(value) - label.size.height / 2f))
    }

    // Level at every day, so the curve never dips below zero or tops the peak.
    val line = Path().apply {
        moveTo(at(0).x, at(0).y)
        for (index in 1..series.lastIndex) {
            val from = at(index - 1)
            val to = at(index)
            val middle = (from.x + to.x) / 2
            cubicTo(middle, from.y, middle, to.y, to.x, to.y)
        }
    }
    val area = Path().apply {
        addPath(line)
        lineTo(right, bottom)
        lineTo(left, bottom)
        close()
    }
    val peak = series.indices.maxBy { series[it].revenue }
    drawPath(
        path = area,
        brush = Brush.verticalGradient(
            colors = listOf(
                RaginiColors.accent.copy(alpha = 0.35f),
                RaginiColors.accent.copy(alpha = 0f),
            ),
            startY = at(peak).y,
            // Never empty, even when every day is zero.
            endY = bottom.coerceAtLeast(at(peak).y + 1f),
        ),
    )
    drawPath(
        path = line,
        color = RaginiColors.accent,
        style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )

    if (series[peak].revenue > 0) {
        drawCircle(RaginiColors.mint, 4.dp.toPx(), at(peak))
        val text = "peak ${rupeeSign(series[peak].revenue)} · ${shortDate(series[peak].date)}"
        val label = measurer.measure(text, AXIS)
        val width = label.size.width
        // Kept clear of the scale's labels in the left margin.
        val labelLeft = (x(peak) - width / 2f).coerceIn(left, (size.width - width).coerceAtLeast(left))
        val labelTop = at(peak).y - 8.dp.toPx() - label.size.height
        drawText(label, RaginiColors.paper2, Offset(labelLeft, labelTop))
    }
    if (selected in series.indices) {
        drawCircle(RaginiColors.paper, 6.dp.toPx(), at(selected), style = Stroke(2.dp.toPx()))
    }

    fun date(index: Int, place: (Int) -> Float) {
        val label = measurer.measure(shortDate(series[index].date), AXIS)
        val offset = Offset(place(label.size.width), size.height - label.size.height)
        drawText(label, RaginiColors.paperDim, offset)
    }
    date(0) { left }
    if (series.size > 2) {
        val middle = series.lastIndex / 2
        date(middle) { x(middle) - it / 2f }
    }
    date(series.lastIndex) { size.width - it }
}

/** The round figure at or above [max] that the scale ends at; its half is round too. */
private fun axisTop(max: Double): Double {
    if (max <= 100) return 100.0
    val unit = 10.0.pow(floor(log10(max)))
    return listOf(1, 2, 3, 4, 5, 6, 8, 10).map { it * unit }.firstOrNull { it >= max } ?: max
}
