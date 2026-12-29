package ragini.mobile.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import ragini.core.Stats
import ragini.mobile.components.Bone
import ragini.mobile.components.BoneCircle
import ragini.mobile.components.Card
import ragini.mobile.components.Loaded
import ragini.mobile.components.growsWhenSeen
import ragini.mobile.components.rememberGrowth
import ragini.mobile.components.rememberRolling
import ragini.mobile.theme.Motion
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

/** Below this share collected, the ring turns to the warning colour. */
private const val GOOD_RATE = 0.75

private val DONUT_SIZE = 96.dp
private val BAR_HEIGHT = 14.dp

/**
 * How much of the month's revenue has been received.
 *
 * @param rate null while it is not known, like the amounts.
 * @param discounts the server only has the total for all time.
 */
@Composable
internal fun CollectionCard(
    rate: Double?,
    collected: Double?,
    outstanding: Double?,
    discounts: Double?,
) {
    Card {
        CapsLabel("Collection rate")
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Loaded(rate, skeleton = { BoneCircle(DONUT_SIZE) }) { Donut(it) }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LegendRow(RaginiColors.mint, "Collected", collected)
                LegendRow(RaginiColors.rose, "Outstanding", outstanding)
                LegendRow(RaginiColors.violet, "Discounts", discounts, note = "all time")
            }
        }
    }
}

@Composable
private fun Donut(rate: Double) {
    val percent = "${(rate * 100).roundToInt()}%"
    val color by animateColorAsState(
        targetValue = if (rate < GOOD_RATE) RaginiColors.warn else RaginiColors.mint,
        animationSpec = Motion.standard(),
        label = "rate",
    )
    val growth = rememberGrowth()
    val filled = animateFloatAsState(rate.toFloat().coerceIn(0f, 1f), Motion.glide, label = "filled")
    Box(
        modifier = Modifier
            .size(DONUT_SIZE)
            .growsWhenSeen(growth)
            .clearAndSetSemantics { contentDescription = "$percent collected" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val width = 14.dp.toPx()
            val topLeft = Offset(width / 2, width / 2)
            val arc = Size(size.width - width, size.height - width)
            drawArc(RaginiColors.ink3, 0f, 360f, false, topLeft, arc, style = Stroke(width))
            val sweep = 360f * filled.value * growth.part()
            // A round cap would show as a dot at zero.
            if (sweep > 0f) {
                val stroke = Stroke(width, cap = StrokeCap.Round)
                drawArc(color, -90f, sweep, false, topLeft, arc, style = stroke)
            }
        }
        val shown by rememberRolling(rate * 100)
        Text(text = "${shown.roundToInt()}%", style = RaginiText.figure(19.sp))
    }
}

/**
 * What is owed, by how long ago the record was made.
 *
 * @param stats null while they are not known.
 */
@Composable
internal fun DuesByAge(stats: Stats?, modifier: Modifier = Modifier) {
    Card(modifier) {
        CapsLabel("Dues by age")
        Loaded(
            value = stats,
            skeleton = {
                Column {
                    Bone(
                        Modifier.padding(top = Spacing.md).fillMaxWidth().height(BAR_HEIGHT),
                        shape = CircleShape,
                    )
                    Legend(dueBuckets(null))
                }
            },
        ) { known ->
            val buckets = dueBuckets(known)
            if (buckets.any { (it.amount ?: 0.0) > 0 }) {
                Column {
                    DuesBar(buckets)
                    Legend(buckets)
                }
            } else {
                Text(
                    text = "No dues outstanding",
                    color = RaginiColors.mint,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = Spacing.md),
                )
            }
        }
    }
}

private class DueBucket(val label: String, val amount: Double?, val color: Color)

private fun dueBuckets(stats: Stats?) = listOf(
    DueBucket("0–7 days", stats?.dues0To7, RaginiColors.accent),
    DueBucket("8–30 days", stats?.dues8To30, RaginiColors.warn),
    DueBucket("30+ days", stats?.dues30Plus, RaginiColors.rose),
)

@Composable
private fun Legend(buckets: List<DueBucket>) {
    Column(
        modifier = Modifier.padding(top = Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        buckets.forEach { LegendRow(it.color, it.label, it.amount) }
    }
}

/** The buckets side by side, each as wide as its share. Grows from the left. */
@Composable
private fun DuesBar(buckets: List<DueBucket>) {
    val total = buckets.sumOf { it.amount ?: 0.0 }
    val shares = buckets.map { bucket ->
        val share = if (total > 0) ((bucket.amount ?: 0.0) / total).toFloat() else 0f
        animateFloatAsState(share, Motion.glide, label = bucket.label)
    }
    val growth = rememberGrowth()
    val description = "Dues by age: " +
        buckets.joinToString { "${it.label} ${rupeeSign(it.amount ?: 0.0)}" }
    Canvas(
        Modifier
            .padding(top = Spacing.md)
            .fillMaxWidth()
            .height(BAR_HEIGHT)
            .clip(CircleShape)
            .growsWhenSeen(growth)
            .semantics { contentDescription = description },
    ) {
        val gap = 2.dp.toPx()
        clipRect(right = size.width * growth.part()) {
            var left = 0f
            buckets.forEachIndexed { index, bucket ->
                val width = size.width * shares[index].value
                if (width > 0f) {
                    // The gap comes off the piece itself, and never off all of it.
                    val drawn = (width - gap).coerceAtLeast(minOf(width, 1f))
                    drawRect(bucket.color, Offset(left, 0f), Size(drawn, size.height))
                }
                left += width
            }
        }
    }
}
