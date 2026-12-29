package ragini.mobile.ui.dashboard

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlin.math.floor
import ragini.core.RevenuePoint
import ragini.mobile.theme.Motion

/**
 * The revenue per day as drawn: gliding from what was drawn before to what the
 * server says now. Days are told apart by their date, because every midnight
 * they all move up one place. Read it while drawing.
 */
internal class SeriesGlide {
    private var from: Map<String, Double> = emptyMap()
    private var to: List<RevenuePoint> = emptyList()
    private var share = Animatable(1f)

    /** Called while composing, so that the first frame already starts from the old values. */
    fun follow(series: List<RevenuePoint>) {
        if (series == to) return
        val before = to.associate { it.date to valueOf(it) }
        from = before
        to = series
        share = Animatable(if (before.isEmpty()) 1f else 0f)
    }

    suspend fun run() {
        if (share.value < 1f) share.animateTo(1f, Motion.glide)
    }

    fun valueOf(point: RevenuePoint): Double {
        val now = share.value
        val before = from[point.date] ?: return point.revenue
        return if (now >= 1f) point.revenue else before + (point.revenue - before) * now
    }
}

@Composable
internal fun rememberSeriesGlide(series: List<RevenuePoint>): SeriesGlide {
    val glide = remember { SeriesGlide() }
    glide.follow(series)
    LaunchedEffect(series) { glide.run() }
    return glide
}

/** What [valueAt] is between two whole positions, level at both like the trend's curve. */
internal fun between(position: Float, last: Int, valueAt: (Int) -> Float): Float {
    val index = floor(position).toInt().coerceIn(0, last)
    val next = (index + 1).coerceAtMost(last)
    val part = (position - index).coerceIn(0f, 1f)
    val eased = part * part * (3f - 2f * part)
    return valueAt(index) + (valueAt(next) - valueAt(index)) * eased
}
