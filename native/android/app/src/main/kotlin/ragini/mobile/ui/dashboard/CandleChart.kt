package ragini.mobile.ui.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToLong
import ragini.core.RevenuePoint
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.Spacing

/** Days shown at once. */
internal const val CANDLE_WINDOW = 7

private val CHART_HEIGHT = 170.dp
private val BAR_WIDTH = 22.dp
private val BAR_RADIUS = 6.dp
private val SHORTEST_BAR = 4.dp

private val WEEKDAY = TextStyle(fontSize = 10.sp)
private val DAY = TextStyle(fontSize = 11.sp, fontFeatureSettings = "tnum")
private val AVERAGE = TextStyle(fontSize = 9.5.sp)
private val BUBBLE = TextStyle(
    fontSize = 11.sp,
    fontWeight = FontWeight.Bold,
    fontFeatureSettings = "tnum",
)

/**
 * Revenue per day for the [CANDLE_WINDOW] days from [start]. Tapping a bar
 * selects that day; the arrows move the selection by one day.
 *
 * @param selected index into the whole [series].
 */
@Composable
internal fun CandleChart(
    series: List<RevenuePoint>,
    start: Int,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val shown = series.drop(start).take(CANDLE_WINDOW)
    val average = if (shown.isEmpty()) 0L else shown.map { it.revenue }.average().roundToLong()
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val description = "Revenue for ${shown.size} days, average ${rupeeSign(average)} a day"

    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Arrow("‹", "Previous day", enabled = selected > 0) { onSelect(selected - 1) }
        Box(Modifier.weight(1f).height(CHART_HEIGHT)) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = description }) {
                drawBars(shown, selected - start, average, measurer)
            }
            // The whole column of a day can be tapped, not just its bar.
            Row(Modifier.fillMaxSize()) {
                shown.forEachIndexed { offset, point ->
                    val index = start + offset
                    val day = "${dayLabel(point.date)}, ${rupeeSign(point.revenue)}"
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .selectable(
                                selected = index == selected,
                                role = Role.Button,
                                onClick = { onSelect(index) },
                            )
                            .semantics { contentDescription = day },
                    )
                }
            }
        }
        Arrow("›", "Next day", enabled = selected < series.lastIndex) { onSelect(selected + 1) }
    }
}

/** @param selected index into [shown]. */
private fun DrawScope.drawBars(
    shown: List<RevenuePoint>,
    selected: Int,
    average: Long,
    measurer: TextMeasurer,
) {
    if (shown.isEmpty()) return
    val column = size.width / shown.size
    fun centre(index: Int) = column * (index + 0.5f)

    // From the bottom up: the day numbers, the weekdays, the bars, the bubble.
    val dayTop = size.height - measurer.measure("0", DAY).size.height
    val weekdayTop = dayTop - measurer.measure("M", WEEKDAY).size.height
    val base = weekdayTop - 5.dp.toPx()
    val bubbleText = shown.getOrNull(selected)?.let {
        measurer.measure(rupeeSign(it.revenue), BUBBLE)
    }
    val bubbleHeight = measurer.measure("₹0", BUBBLE).size.height + 6.dp.toPx()
    val bubbleGap = 5.dp.toPx()
    val shortest = SHORTEST_BAR.toPx()
    val tallest = (base - bubbleHeight - bubbleGap).coerceAtLeast(shortest)
    val max = shown.maxOf { it.revenue }.coerceAtLeast(1.0)
    fun barHeight(revenue: Double) = (tallest * (revenue / max).toFloat()).coerceAtLeast(shortest)

    shown.forEachIndexed { index, point ->
        val on = index == selected
        val height = barHeight(point.revenue)
        val width = minOf(BAR_WIDTH.toPx(), column - 2.dp.toPx())
        val corner = CornerRadius(minOf(BAR_RADIUS.toPx(), height))
        val bar = Rect(Offset(centre(index) - width / 2, base - height), Size(width, height))
        val path = Path().apply {
            addRoundRect(RoundRect(bar, topLeft = corner, topRight = corner))
        }
        drawPath(path, if (on) RaginiColors.accent else white(0.3f))

        val weight = if (on) FontWeight.Bold else FontWeight.Normal
        val color = if (on) RaginiColors.accent else white(0.55f)
        val letter = measurer.measure(weekdayLetter(point.date), WEEKDAY.copy(fontWeight = weight))
        drawText(letter, color, Offset(centre(index) - letter.size.width / 2f, weekdayTop))
        val number = measurer.measure(dayOfMonth(point.date), DAY.copy(fontWeight = weight))
        drawText(number, color, Offset(centre(index) - number.size.width / 2f, dayTop))
    }

    val bubble = bubbleText?.let {
        val width = it.size.width + 14.dp.toPx()
        val left = (centre(selected) - width / 2).coerceIn(0f, (size.width - width).coerceAtLeast(0f))
        val top = base - barHeight(shown[selected].revenue) - bubbleGap - bubbleHeight
        Rect(Offset(left, top), Size(width, bubbleHeight))
    }

    // With no revenue at all the line would only underline the stubs.
    if (average > 0) {
        val y = base - tallest * (average / max).toFloat()
        val dash = 4.dp.toPx()
        drawLine(
            color = white(0.35f),
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash)),
        )

        val label = measurer.measure("avg ${rupeeSign(average)}", AVERAGE)
        val box = Size(label.size.width + 8.dp.toPx(), label.size.height + 2.dp.toPx())
        val gap = 2.dp.toPx()
        val right = size.width - box.width
        // Above the line at the right, unless the bubble is there.
        val place = listOf(
            Offset(right, y - gap - box.height),
            Offset(right, y + gap),
            Offset(0f, y - gap - box.height),
        ).map { Rect(it, box) }.let { places ->
            places.firstOrNull { bubble == null || !it.overlaps(bubble) } ?: places.last()
        }
        // The backing keeps the label readable where it crosses a bar.
        drawRoundRect(
            color = RaginiColors.indigoDeep,
            topLeft = place.topLeft,
            size = place.size,
            cornerRadius = CornerRadius(4.dp.toPx()),
        )
        drawText(label, white(0.6f), place.topLeft + Offset(4.dp.toPx(), 1.dp.toPx()))
    }

    if (bubbleText != null && bubble != null) {
        drawRoundRect(
            color = RaginiColors.accent,
            topLeft = bubble.topLeft,
            size = bubble.size,
            cornerRadius = CornerRadius(bubble.height / 2),
        )
        drawText(
            bubbleText,
            RaginiColors.onAccent,
            bubble.topLeft + Offset(7.dp.toPx(), 3.dp.toPx()),
        )
    }
}

@Composable
private fun Arrow(glyph: String, description: String, enabled: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(28.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(vertical = Spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = glyph,
            color = if (enabled) RaginiColors.accent else white(0.25f),
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
