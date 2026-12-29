package ragini.mobile.ui.dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import ragini.mobile.components.Bone
import ragini.mobile.components.BoneText
import ragini.mobile.components.Card
import ragini.mobile.components.Loaded
import ragini.mobile.components.RevealValue
import ragini.mobile.components.RollingText
import ragini.mobile.components.growsWhenSeen
import ragini.mobile.components.rememberGrowth
import ragini.mobile.theme.Motion
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

private val CHART_HEIGHT = 150.dp
private val TOTAL = RaginiText.figure(24.sp)
private val BEST_DAY = TextStyle(
    color = RaginiColors.paper2,
    fontSize = 12.5.sp,
    fontFeatureSettings = "tnum",
)
private val AXIS = TextStyle(fontSize = 10.sp, fontFeatureSettings = "tnum")

/**
 * @param series null while it is not known.
 * @param selected the day picked in the hero, as an index into [series].
 */
@Composable
internal fun RevenueTrend(
    series: List<RevenuePoint>?,
    selected: Int,
    modifier: Modifier = Modifier,
) {
    Card(modifier) {
        CapsLabel("Last 30 days")
        Loaded(series, skeleton = { TrendSkeleton() }) { Trend(it, selected) }
    }
}

@Composable
private fun TrendSkeleton() {
    Column {
        BoneText(140.dp, TOTAL, Modifier.padding(top = 6.dp))
        Bone(Modifier.padding(top = Spacing.md).fillMaxWidth().height(CHART_HEIGHT))
        BoneText(170.dp, BEST_DAY, Modifier.padding(top = Spacing.md))
    }
}

@Composable
private fun Trend(series: List<RevenuePoint>, selected: Int) {
    val bookings = series.sumOf { it.bookings }
    Column {
        Row(
            modifier = Modifier.padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            RollingText(
                value = series.sumOf { it.revenue },
                format = ::rupeeSign,
                style = TOTAL,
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
            return@Column
        }
        val measurer = rememberTextMeasurer(cacheSize = 16)
        // The earliest when several are equal; none without any revenue.
        val best = series.maxBy { it.revenue }.takeIf { it.revenue > 0 }
        val bestDay = best?.let { "Best day: ${rupeeSign(it.revenue)} on ${shortDate(it.date)}" }
        val chosen = series.getOrNull(selected)
            ?.let { "Selected ${shortDate(it.date)}: ${rupeeSign(it.revenue)}" }
        val description = listOfNotNull("Daily revenue, last 30 days", bestDay, chosen)
            .joinToString(". ")
        val growth = rememberGrowth()
        val glide = rememberSeriesGlide(series)
        val top = axisTop(best?.revenue ?: 0.0)
        val scale = animateFloatAsState(top.toFloat(), Motion.glide, label = "scale")
        val marker = animateFloatAsState(selected.toFloat(), Motion.standard(), label = "marker")
        Canvas(
            Modifier
                .padding(top = Spacing.md)
                .fillMaxWidth()
                .height(CHART_HEIGHT)
                .growsWhenSeen(growth)
                .semantics { contentDescription = description },
        ) {
            drawTrend(
                TrendFrame(
                    series = series,
                    best = series.indexOf(best),
                    axisTop = top,
                    scale = scale.value,
                    marker = marker.value,
                    valueOf = glide::valueOf,
                    drawn = growth.part(to = 0.75f),
                    extras = growth.part(from = 0.65f),
                ),
                measurer,
            )
        }
        // Said under the chart and not in it, where it would lie over the line.
        RevealValue(bestDay) {
            Row(
                // Part of the chart's description.
                modifier = Modifier.padding(top = Spacing.md).clearAndSetSemantics {},
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(8.dp).background(RaginiColors.mint, CircleShape))
                Text(text = it, style = BEST_DAY)
            }
        }
    }
}

/** What to draw at one moment, with everything that moves where it is now. */
private class TrendFrame(
    val series: List<RevenuePoint>,
    /** The day with the highest revenue, or -1. */
    val best: Int,
    /** What the scale's labels say it ends at. */
    val axisTop: Double,
    /** The same, on its way there. */
    val scale: Float,
    /** Where the selection is, between two days while it moves. */
    val marker: Float,
    val valueOf: (RevenuePoint) -> Double,
    /** How much of the line is there, from the left. */
    val drawn: Float,
    /** How visible the area and the marks are, which follow the line. */
    val extras: Float,
)

private fun DrawScope.drawTrend(frame: TrendFrame, measurer: TextMeasurer) {
    val series = frame.series
    val lineHeight = measurer.measure("0", AXIS).size.height.toFloat()
    val ticks = listOf(0.0, frame.axisTop / 2, frame.axisTop)
        .map { it to measurer.measure(shortAmount(it), AXIS) }

    // Room for the scale at the left and the dates below; at the right and at
    // the top for the ring around the selected day.
    val left = ticks.maxOf { it.second.size.width } + 8.dp.toPx()
    val right = size.width - 7.dp.toPx()
    val top = maxOf(lineHeight / 2, 7.dp.toPx())
    val bottom = size.height - lineHeight - 8.dp.toPx()
    fun x(position: Float) = left + (right - left) * position / series.lastIndex
    fun y(share: Double) = bottom - (bottom - top) * share.toFloat()
    fun at(index: Int) =
        Offset(x(index.toFloat()), y(frame.valueOf(series[index]) / frame.scale.coerceAtLeast(1f)))

    ticks.forEach { (value, label) ->
        val height = y(value / frame.axisTop)
        drawLine(white(0.08f), Offset(left, height), Offset(size.width, height), 1.dp.toPx())
        drawText(label, RaginiColors.paperDim, Offset(0f, height - label.size.height / 2f))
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
    val highest = series.indices.minOf { at(it).y }
    drawPath(
        path = area,
        brush = Brush.verticalGradient(
            colors = listOf(
                RaginiColors.accent.copy(alpha = 0.35f),
                RaginiColors.accent.copy(alpha = 0f),
            ),
            startY = highest,
            // Never empty, even when every day is zero.
            endY = bottom.coerceAtLeast(highest + 1f),
        ),
        alpha = frame.extras,
    )
    // The line draws itself: uncovered from the left. The margins leave room
    // for its round ends.
    val end = if (frame.drawn < 1f) x(series.lastIndex * frame.drawn) else size.width
    clipRect(right = end) {
        drawPath(
            path = line,
            color = RaginiColors.accent,
            style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }

    if (frame.best >= 0) {
        drawCircle(RaginiColors.mint, 4.dp.toPx(), at(frame.best), alpha = frame.extras)
    }
    if (frame.marker >= 0f) {
        val position = frame.marker.coerceAtMost(series.lastIndex.toFloat())
        val height = between(position, series.lastIndex) { at(it).y }
        drawCircle(
            color = RaginiColors.paper,
            radius = 6.dp.toPx(),
            center = Offset(x(position), height),
            alpha = frame.extras,
            style = Stroke(2.dp.toPx()),
        )
    }

    fun date(index: Int, place: (Int) -> Float) {
        val label = measurer.measure(shortDate(series[index].date), AXIS)
        val offset = Offset(place(label.size.width), size.height - label.size.height)
        drawText(label, RaginiColors.paperDim, offset)
    }
    date(0) { left }
    if (series.size > 2) {
        val middle = series.lastIndex / 2
        date(middle) { x(middle.toFloat()) - it / 2f }
    }
    date(series.lastIndex) { size.width - it }
}

/** The round figure at or above [max] that the scale ends at; its half is round too. */
private fun axisTop(max: Double): Double {
    if (max <= 100) return 100.0
    val unit = 10.0.pow(floor(log10(max)))
    return listOf(1, 2, 3, 4, 5, 6, 8, 10).map { it * unit }.firstOrNull { it >= max } ?: max
}
