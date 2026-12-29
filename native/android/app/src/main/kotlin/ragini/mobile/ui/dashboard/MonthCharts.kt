package ragini.mobile.ui.dashboard

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import ragini.core.Stats
import ragini.mobile.components.Card
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

/** Below this share collected, the ring turns to the warning colour. */
private const val GOOD_RATE = 0.75

/**
 * How much of the month's revenue has been received.
 *
 * @param discounts the server only has the total for all time; null until loaded.
 */
@Composable
internal fun CollectionCard(
    rate: Double,
    collected: Double,
    outstanding: Double,
    discounts: Double?,
) {
    Card {
        CapsLabel("Collection rate")
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Donut(rate)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LegendRow(RaginiColors.mint, "Collected", collected)
                LegendRow(RaginiColors.rose, "Outstanding", outstanding)
                LegendRow(RaginiColors.violet, "Discounts", discounts ?: 0.0, note = "all time")
            }
        }
    }
}

@Composable
private fun Donut(rate: Double) {
    val percent = "${(rate * 100).roundToInt()}%"
    val color = if (rate < GOOD_RATE) RaginiColors.warn else RaginiColors.mint
    Box(
        modifier = Modifier
            .size(96.dp)
            .clearAndSetSemantics { contentDescription = "$percent collected" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val width = 14.dp.toPx()
            val topLeft = Offset(width / 2, width / 2)
            val arc = Size(size.width - width, size.height - width)
            drawArc(RaginiColors.ink3, 0f, 360f, false, topLeft, arc, style = Stroke(width))
            val sweep = 360f * rate.toFloat().coerceIn(0f, 1f)
            // A round cap would show as a dot at zero.
            if (sweep > 0f) {
                val stroke = Stroke(width, cap = StrokeCap.Round)
                drawArc(color, -90f, sweep, false, topLeft, arc, style = stroke)
            }
        }
        Text(text = percent, style = RaginiText.h2.copy(fontSize = 20.sp))
    }
}

/** What is owed, by how long ago the record was made. */
@Composable
internal fun DuesByAge(stats: Stats) {
    val buckets = listOf(
        Triple("0–7 days", stats.dues0To7, RaginiColors.accent),
        Triple("8–30 days", stats.dues8To30, RaginiColors.warn),
        Triple("30+ days", stats.dues30Plus, RaginiColors.rose),
    )
    val owed = buckets.filter { it.second > 0 }
    Card {
        CapsLabel("Dues by age")
        if (owed.isEmpty()) {
            Text(
                text = "No dues outstanding",
                color = RaginiColors.mint,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = Spacing.md),
            )
            return@Card
        }
        val description = "Dues by age: " +
            buckets.joinToString { (label, amount, _) -> "$label ${rupeeSign(amount)}" }
        Row(
            modifier = Modifier
                .padding(top = Spacing.md)
                .fillMaxWidth()
                .height(14.dp)
                .clip(CircleShape)
                .semantics { contentDescription = description },
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            owed.forEach { (_, amount, color) ->
                Box(Modifier.weight(amount.toFloat()).fillMaxHeight().background(color))
            }
        }
        Column(
            modifier = Modifier.padding(top = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            buckets.forEach { (label, amount, color) -> LegendRow(color, label, amount) }
        }
    }
}
