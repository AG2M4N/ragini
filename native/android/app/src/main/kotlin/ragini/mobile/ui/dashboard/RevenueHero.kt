package ragini.mobile.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToLong
import ragini.core.RevenuePoint
import ragini.core.indianNumber
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Radius
import ragini.mobile.theme.Spacing

/** The selected day's revenue on a solid block, with the days around it. */
@Composable
internal fun RevenueHero(
    series: List<RevenuePoint>,
    start: Int,
    selected: Int,
    isToday: Boolean,
    onSelect: (Int) -> Unit,
    onToday: () -> Unit,
) {
    val point = series.getOrNull(selected)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.lg))
            .background(RaginiColors.indigo)
            .drawBehind { drawGrid() }
            .padding(18.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            CapsLabel(
                text = if (isToday) "Today's revenue" else dayLabel(point?.date),
                color = white(0.7f),
                modifier = Modifier.weight(1f),
            )
            if (!isToday) {
                Text(
                    text = "Today ›",
                    color = RaginiColors.accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onToday),
                )
            }
        }
        Text(
            text = buildAnnotatedString {
                withStyle(SpanStyle(color = white(0.7f), fontSize = 30.sp)) {
                    append("₹")
                }
                append(indianNumber(point?.revenue ?: 0.0))
            },
            style = RaginiText.hero.copy(lineHeight = 56.sp, fontFeatureSettings = "tnum"),
            modifier = Modifier.padding(top = 6.dp),
        )
        val before = series.getOrNull(selected - 1)?.revenue ?: 0.0
        if (point != null && before > 0) ChangePill(now = point.revenue, before = before)
        if (series.size >= 2) {
            CandleChart(
                series = series,
                start = start,
                selected = selected,
                onSelect = onSelect,
                modifier = Modifier.padding(top = Spacing.md),
            )
        }
    }
}

/** "▲ 12% vs previous day". [before] must not be zero. */
@Composable
private fun ChangePill(now: Double, before: Double) {
    val up = now >= before
    val percent = (abs(now - before) / before * 100).roundToLong()
    Text(
        text = "${if (up) "▲" else "▼"} ${indianNumber(percent)}% vs previous day",
        color = if (up) RaginiColors.mint else RaginiColors.rose,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .padding(top = 6.dp)
            .background(RaginiColors.bg.copy(alpha = 0.3f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private fun DrawScope.drawGrid() {
    val cell = 24.dp.toPx()
    val line = 1.dp.toPx()
    val color = white(0.06f)
    var x = cell
    while (x < size.width) {
        drawLine(color, Offset(x, 0f), Offset(x, size.height), line)
        x += cell
    }
    var y = cell
    while (y < size.height) {
        drawLine(color, Offset(0f, y), Offset(size.width, y), line)
        y += cell
    }
}
