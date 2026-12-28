package ragini.mobile.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.core.RevenuePoint
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.Spacing

/** Days shown at once. */
internal const val CANDLE_WINDOW = 7

private val BAR_AREA = 64.dp
private val TALLEST_BAR = 62.dp
private val SHORTEST_BAR = 3.dp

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
    val max = shown.maxOfOrNull { it.revenue }?.coerceAtLeast(1.0) ?: 1.0

    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Arrow("‹", "Previous day", enabled = selected > 0) { onSelect(selected - 1) }
        Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
            shown.forEachIndexed { offset, point ->
                val index = start + offset
                Candle(
                    point = point,
                    fraction = (point.revenue / max).toFloat(),
                    on = index == selected,
                    onClick = { onSelect(index) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        Arrow("›", "Next day", enabled = selected < series.lastIndex) { onSelect(selected + 1) }
    }
}

@Composable
private fun Candle(
    point: RevenuePoint,
    fraction: Float,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = "${dayLabel(point.date)}, ${rupeeSign(point.revenue)}"
    Column(
        modifier = modifier
            .selectable(selected = on, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.height(BAR_AREA), contentAlignment = Alignment.BottomCenter) {
            Box(
                Modifier
                    .width(9.dp)
                    .height((TALLEST_BAR * fraction).coerceAtLeast(SHORTEST_BAR))
                    .alpha(if (on) 1f else 0.35f)
                    .background(RaginiColors.accent, RoundedCornerShape(2.dp)),
            )
        }
        Text(
            text = dayOfMonth(point.date),
            color = if (on) RaginiColors.accent else RaginiColors.paperMute,
            fontSize = 11.sp,
            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.padding(top = 5.dp),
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
            color = if (enabled) RaginiColors.accent else RaginiColors.border2,
            fontSize = 24.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}
