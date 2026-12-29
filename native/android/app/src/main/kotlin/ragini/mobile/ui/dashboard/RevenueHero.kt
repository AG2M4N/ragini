package ragini.mobile.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.roundToLong
import ragini.core.RevenuePoint
import ragini.core.indianNumber
import ragini.mobile.components.Bone
import ragini.mobile.components.BoneText
import ragini.mobile.components.Loaded
import ragini.mobile.components.finalText
import ragini.mobile.components.pressable
import ragini.mobile.components.rememberRolling
import ragini.mobile.components.shrinkToFit
import ragini.mobile.theme.Motion
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

/**
 * The selected day's revenue on a solid block, with the week around it. Plain,
 * because lines behind a chart look like part of it.
 *
 * @param series null while it is not known.
 * @param isToday the selected day really is today, by this phone's calendar.
 * @param endsToday the same for the last day there are figures for.
 */
@Composable
internal fun RevenueHero(
    series: List<RevenuePoint>?,
    start: Int,
    selected: Int,
    isToday: Boolean,
    endsToday: Boolean,
    onSelect: (Int) -> Unit,
    onPage: (Int) -> Unit,
    onLatest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Counts up once, when it takes the place of the grey shapes.
    var counted by rememberSaveable { mutableStateOf(series != null) }
    Box(
        modifier
            .fillMaxWidth()
            .background(RaginiColors.indigo, RoundedCornerShape(Radius.lg))
            .padding(18.dp),
    ) {
        Loaded(series, skeleton = { HeroSkeleton() }) { known ->
            val point = known.getOrNull(selected)
            LaunchedEffect(Unit) { counted = true }
            Column {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    CapsLabel(
                        text = if (isToday) "Today's revenue" else dayLabel(point?.date),
                        color = white(0.7f),
                        modifier = Modifier.weight(1f),
                    )
                    LatestLink(
                        text = if (endsToday) "Today ›" else "Latest ›",
                        visible = selected < known.lastIndex,
                        onClick = onLatest,
                    )
                }
                HeroFigure(
                    amount = point?.revenue ?: 0.0,
                    countUp = !counted,
                    modifier = Modifier.padding(top = 6.dp),
                )
                if (point != null) {
                    ChangePill(
                        now = point.revenue,
                        before = known.getOrNull(selected - 1)?.revenue,
                        than = if (isToday) "yesterday" else "the day before",
                        modifier = Modifier.padding(top = Spacing.sm),
                    )
                }
                if (known.size >= 2) {
                    WeekChart(
                        series = known,
                        start = start,
                        selected = selected,
                        endsToday = endsToday,
                        onSelect = onSelect,
                        onPage = onPage,
                        modifier = Modifier.padding(top = Spacing.lg),
                    )
                }
            }
        }
    }
}

/** Keeps its place while there is no use for it, so that nothing below it moves. */
@Composable
private fun LatestLink(text: String, visible: Boolean, onClick: () -> Unit) {
    val shown = animateFloatAsState(if (visible) 1f else 0f, Motion.fade, label = "latest")
    val link = if (visible) {
        Modifier.pressable(onClick, role = Role.Button)
    } else {
        Modifier.clearAndSetSemantics {}
    }
    Text(
        text = text,
        color = RaginiColors.accent,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .graphicsLayer { alpha = shown.value }
            .then(link)
            .padding(start = Spacing.sm, top = 4.dp, bottom = 4.dp),
    )
}

/** How high the stand-ins for the bars are. They are no figures. */
private val SKELETON_BARS = listOf(0.45f, 0.7f, 0.35f, 0.85f, 0.6f, 0.5f, 0.75f)

@Composable
private fun HeroSkeleton() {
    Column {
        HeroBone(110.dp, RaginiText.mute)
        HeroBone(180.dp, RaginiText.hero, Modifier.padding(top = 6.dp))
        HeroBone(170.dp, RaginiText.body, Modifier.padding(top = Spacing.sm, bottom = 5.dp))
        HeroBone(90.dp, RaginiText.body, Modifier.padding(top = 28.dp, bottom = 12.dp))
        Row(
            modifier = Modifier.padding(top = Spacing.md).fillMaxWidth().height(WEEK_CHART_HEIGHT),
            verticalAlignment = Alignment.Bottom,
        ) {
            SKELETON_BARS.forEach { share ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.BottomCenter) {
                    Bone(
                        Modifier
                            .padding(bottom = 40.dp)
                            .size(width = WEEK_BAR_WIDTH, height = 118.dp * share),
                        color = white(BONE),
                        light = white(BONE_LIGHT),
                    )
                }
            }
        }
        Row(Modifier.padding(top = 29.dp).fillMaxWidth()) {
            repeat(2) {
                Column(Modifier.weight(1f)) {
                    HeroBone(90.dp, RaginiText.dim)
                    HeroBone(80.dp, RaginiText.figure(17.sp), Modifier.padding(top = 3.dp))
                }
            }
        }
    }
}

private const val BONE = 0.12f
private const val BONE_LIGHT = 0.22f

@Composable
private fun HeroBone(width: Dp, style: TextStyle, modifier: Modifier = Modifier) =
    BoneText(width, style, modifier, color = white(BONE), light = white(BONE_LIGHT))

@Composable
private fun HeroFigure(amount: Double, countUp: Boolean, modifier: Modifier = Modifier) {
    val shown by rememberRolling(amount, fromZero = countUp)
    Text(
        text = rupeeSign(shown),
        style = RaginiText.hero,
        maxLines = 1,
        softWrap = false,
        modifier = modifier.finalText(rupeeSign(amount)).shrinkToFit(),
    )
}

/**
 * "▲ 12% more than yesterday". Always there and always as high, or the chart
 * under it would jump while days are being tapped.
 *
 * @param before null when it is not known.
 * @param than "yesterday" or "the day before".
 */
@Composable
private fun ChangePill(now: Double, before: Double?, than: String, modifier: Modifier = Modifier) {
    val percent = if (before == null || before <= 0) {
        0
    } else {
        (abs(now - before) / before * 100).roundToLong()
    }
    val more = before != null && now > before
    val compared = "${indianNumber(percent)}% ${if (more) "more" else "less"} than $than"
    val quiet = white(0.8f)
    val (text, tint) = when {
        before == null -> "No earlier day to compare" to quiet
        before == now -> "Same as $than" to quiet
        before <= 0 -> "No revenue $than" to quiet
        more -> "▲ $compared" to RaginiColors.good
        else -> "▼ $compared" to RaginiColors.roseText
    }
    val color by animateColorAsState(tint, Motion.standard(), label = "change")
    Text(
        text = text,
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        style = TextStyle(fontFeatureSettings = "tnum"),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .background(RaginiColors.bg.copy(alpha = 0.3f), CircleShape)
            .padding(horizontal = 10.dp, vertical = 5.dp)
            // The arrow would be read out as well.
            .semantics { contentDescription = text.trimStart('▲', '▼', ' ') },
    )
}
