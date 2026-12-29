package ragini.mobile.ui.dashboard

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import ragini.core.RevenuePoint
import ragini.mobile.components.LineIcon
import ragini.mobile.components.LineIconKind
import ragini.mobile.components.RollingText
import ragini.mobile.components.Swap
import ragini.mobile.components.growsWhenSeen
import ragini.mobile.components.pressable
import ragini.mobile.components.rememberGrowth
import ragini.mobile.theme.Motion
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

/** Days shown at once. */
internal const val WEEK = 7

internal val WEEK_CHART_HEIGHT = 176.dp
internal val WEEK_BAR_WIDTH = 30.dp
private val SHORTEST_BAR = 4.dp

/** How far a finger has to go sideways to turn to another week. */
private val SWIPE = 50.dp

private val VALUE = TextStyle(fontSize = 12.sp, fontFeatureSettings = "tnum")

/**
 * Seven days of revenue on the hero card. Every bar carries its own value, so
 * nothing lies over the bars. Tap a day to select it; swipe or use the buttons
 * for another week.
 *
 * @param start the first day shown, as an index into [series] like [selected].
 * @param endsToday the last day of the series is today.
 * @param onPage -1 for the week before, 1 for the week after.
 */
@Composable
internal fun WeekChart(
    series: List<RevenuePoint>,
    start: Int,
    selected: Int,
    endsToday: Boolean,
    onSelect: (Int) -> Unit,
    onPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val days = series.drop(start).take(WEEK)
    val total = days.sumOf { it.revenue }
    Column(modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Swap(dayRange(days), Modifier.weight(1f)) {
                Text(
                    text = it,
                    color = RaginiColors.paper,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            PageButton(LineIconKind.BACK, "Previous week", enabled = start > 0) { onPage(-1) }
            PageButton(
                icon = LineIconKind.FORWARD,
                description = "Next week",
                enabled = start + WEEK < series.size,
            ) { onPage(1) }
        }
        Box(
            Modifier
                .padding(top = Spacing.md)
                .fillMaxWidth()
                .height(WEEK_CHART_HEIGHT)
                .turnsPages(onPage),
        ) {
            WeekBars(
                days = days,
                selected = selected - start,
                today = if (endsToday) series.lastIndex - start else -1,
            )
            // The whole column of a day can be tapped, not just its bar.
            Row(Modifier.fillMaxSize()) {
                days.forEachIndexed { offset, day ->
                    val description = "${dayLabel(day.date)}, ${rupeeSign(day.revenue)}"
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .selectable(
                                selected = start + offset == selected,
                                role = Role.Button,
                                onClick = { onSelect(start + offset) },
                            )
                            .semantics { contentDescription = description },
                    )
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 14.dp),
            thickness = 1.dp,
            color = white(0.18f),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            WeekFigure("${days.size}-day total", total, Modifier.weight(1f))
            WeekFigure(
                label = "Average per day",
                amount = if (days.isEmpty()) 0.0 else total / days.size,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun WeekFigure(label: String, amount: Double, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(text = label, color = white(0.7f), fontSize = 12.sp, maxLines = 1)
        RollingText(
            value = amount,
            format = ::rupeeSign,
            style = RaginiText.figure(17.sp),
            modifier = Modifier.padding(top = 3.dp),
        )
    }
}

/** A round button that turns to another week. Larger to the touch than it looks. */
@Composable
private fun PageButton(
    icon: LineIconKind,
    description: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val strength = animateFloatAsState(if (enabled) 1f else 0.35f, Motion.fade, label = "enabled")
    Box(
        modifier = Modifier
            .size(42.dp)
            .graphicsLayer { alpha = strength.value }
            .pressable(onClick, CircleShape, enabled = enabled, role = Role.Button)
            .semantics { contentDescription = description }
            .padding(4.dp)
            .background(white(0.14f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        LineIcon(icon, RaginiColors.paper)
    }
}

/** Another week with a swipe to the side. Up and down keeps scrolling the screen. */
@Composable
private fun Modifier.turnsPages(onPage: (Int) -> Unit): Modifier {
    val turn by rememberUpdatedState(onPage)
    val far = with(LocalDensity.current) { SWIPE.toPx() }
    var moved by remember { mutableFloatStateOf(0f) }
    return draggable(
        state = rememberDraggableState { moved += it },
        orientation = Orientation.Horizontal,
        onDragStarted = { moved = 0f },
        onDragStopped = { if (abs(moved) > far) turn(if (moved > 0) -1 else 1) },
    )
}

/**
 * The bars. Each day has a column of its own, and everything that belongs to
 * the day — value, bar, name, date — stays inside it. Not read out: the columns
 * lying over it are.
 *
 * @param selected index into [days].
 * @param today the same, or outside of them when today is not shown.
 */
@Composable
private fun WeekBars(days: List<RevenuePoint>, selected: Int, today: Int) {
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val growth = rememberGrowth()
    val highest = days.maxOfOrNull { it.revenue }?.coerceAtLeast(1.0) ?: 1.0
    // One for each column, whichever day is in it: turning the page lets every
    // bar glide to its new height.
    val heights = List(WEEK) { column ->
        val share = days.getOrNull(column)?.let { (it.revenue / highest).toFloat() } ?: 0f
        animateFloatAsState(share.coerceAtLeast(0f), Motion.glide, label = "bar")
    }
    val marker = animateFloatAsState(selected.toFloat(), Motion.standard(), label = "marker")
    Canvas(Modifier.fillMaxSize().growsWhenSeen(growth)) {
        days.forEachIndexed { index, day ->
            drawDay(
                day = day,
                name = if (index == today) "Today" else weekday(day.date),
                column = size.width / days.size,
                index = index,
                height = heights[index].value,
                grown = growth.staggered(index, days.size),
                // Two days share the selection while it moves from one to the other.
                chosen = (1f - abs(index - marker.value)).coerceIn(0f, 1f),
                measurer = measurer,
            )
        }
    }
}

private fun DrawScope.drawDay(
    day: RevenuePoint,
    name: String,
    column: Float,
    index: Int,
    /** From 0 to 1, for the highest of the week. */
    height: Float,
    grown: Float,
    chosen: Float,
    measurer: TextMeasurer,
) {
    val x = column * (index + 0.5f)
    val room = column - 4.dp.toPx()
    val strong = chosen > 0.5f
    val weight = if (strong) FontWeight.Bold else FontWeight.Medium

    // From the bottom up: the date, the day's name, the bar, its value.
    val date = measurer.measure(dayOfMonth(day.date), VALUE.copy(fontWeight = weight))
    val dateColor = lerp(white(0.6f), RaginiColors.accent, chosen)
    val dateHeight = drawAbove(size.height, date, dateColor, x, room)
    val label = measurer.measure(name, VALUE.copy(fontWeight = weight))
    val labelColor = lerp(white(0.85f), RaginiColors.accent, chosen)
    val labelHeight = drawAbove(size.height - dateHeight, label, labelColor, x, room)

    val value = measurer.measure(shortAmount(day.revenue), VALUE.copy(fontWeight = weight))
    val base = size.height - dateHeight - labelHeight - 8.dp.toPx()
    val gap = 4.dp.toPx()
    val tallest = base - gap - value.size.height
    val bar = (tallest * height).coerceAtLeast(SHORTEST_BAR.toPx()) * grown
    val width = minOf(WEEK_BAR_WIDTH.toPx(), column * 0.66f)
    drawRoundRect(
        color = lerp(white(0.32f), RaginiColors.accent, chosen),
        topLeft = Offset(x - width / 2, base - bar),
        size = Size(width, bar),
        cornerRadius = CornerRadius(minOf(7.dp.toPx(), bar / 2)),
    )
    val valueColor = lerp(white(0.75f), RaginiColors.paper, chosen)
    drawAbove(base - bar - gap, value, valueColor.copy(alpha = valueColor.alpha * grown), x, room)
}

/**
 * Draws [text] centred on [x] and standing on [bottom], shrunk when it is wider
 * than the [room] it has, whatever the phone's text size. Returns its height.
 */
private fun DrawScope.drawAbove(
    bottom: Float,
    text: TextLayoutResult,
    color: Color,
    x: Float,
    room: Float,
): Float {
    val fit = (room / text.size.width.coerceAtLeast(1)).coerceIn(0.1f, 1f)
    scale(fit, pivot = Offset(x, bottom)) {
        drawText(text, color, Offset(x - text.size.width / 2f, bottom - text.size.height))
    }
    return text.size.height * fit
}
