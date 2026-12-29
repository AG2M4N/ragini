package ragini.mobile.components

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import ragini.mobile.theme.Motion

/** How much of a chart has to be on screen for it to start growing. */
private const val SEEN_SHARE = 0.3f

/**
 * The growing of a chart the first time it is seen. Read it while drawing, not
 * while composing. Get it from [rememberGrowth] and pass it to [growsWhenSeen].
 */
@Stable
class Growth internal constructor(finished: Boolean) {
    internal val clock = Animatable(if (finished) 1f else 0f)
    internal var seen: Boolean by mutableStateOf(finished)

    /**
     * How far the part has come that has its turn between [from] and [to], both
     * shares of the whole. From 0 to 1, eased.
     */
    fun part(from: Float = 0f, to: Float = 1f): Float =
        Motion.chartEasing.transform(((clock.value - from) / (to - from)).coerceIn(0f, 1f))

    /** The same for one of several parts, each starting a little after the one before. */
    fun staggered(index: Int, count: Int): Float {
        val step = Motion.STAGGER_MS.toFloat() / Motion.CHART_MS
        val from = step * index.coerceIn(0, Motion.STAGGER_STEPS)
        val last = step * (count - 1).coerceIn(0, Motion.STAGGER_STEPS)
        return part(from, from + (1f - last))
    }
}

@Composable
fun rememberGrowth(): Growth {
    val first = rememberFirstShow()
    val growth = remember { Growth(finished = !first) }
    LaunchedEffect(growth.seen) {
        if (growth.seen && growth.clock.value < 1f) growth.clock.animateTo(1f, Motion.chart)
    }
    return growth
}

/** Starts [growth] as soon as this is on screen, and not while it is further down. */
fun Modifier.growsWhenSeen(growth: Growth): Modifier =
    if (growth.seen) {
        this
    } else {
        onGloballyPositioned { place ->
            val visible = place.boundsInWindow().height
            if (visible > 0f && visible >= place.size.height * SEEN_SHARE) growth.seen = true
        }
    }
