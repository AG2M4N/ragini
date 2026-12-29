package ragini.mobile.components

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import ragini.mobile.theme.Motion

/**
 * The coming in of a screen's sections, one after the other. There is one clock
 * for the whole screen: a section that is only there later, or comes back, finds
 * it finished and is simply visible.
 */
@Stable
class Entrance internal constructor(finished: Boolean) {
    internal val clock = Animatable(if (finished) Motion.ENTRANCE_MS.toFloat() else 0f)

    /** From 0, not there yet, to 1. */
    internal fun share(step: Int): Float {
        val begins = step.coerceIn(0, Motion.STAGGER_STEPS) * Motion.STAGGER_MS
        val share = (clock.value - begins) / Motion.ENTER_MS
        return Motion.enterEasing.transform(share.coerceIn(0f, 1f))
    }
}

/** Null outside a screen: then nothing has to come in. */
private val LocalEntrance = compositionLocalOf<Entrance?> { null }

/** Lets the sections in [content] come in with [entrance]. Every screen has one. */
@Composable
fun WithEntrance(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalEntrance provides rememberEntrance(), content)

/** Runs once per visit: not again after a rotation or on coming back. */
@Composable
private fun rememberEntrance(): Entrance {
    var seen by rememberSaveable { mutableStateOf(false) }
    val entrance = remember { Entrance(finished = seen) }
    LaunchedEffect(entrance) {
        if (seen) return@LaunchedEffect
        seen = true
        entrance.clock.animateTo(Motion.ENTRANCE_MS.toFloat(), Motion.entrance)
    }
    return entrance
}

/** Fades and rises into place with the screen; [step] is its turn, from 0. */
@Composable
fun Modifier.entrance(step: Int): Modifier {
    val entrance = LocalEntrance.current ?: return this
    return graphicsLayer {
        val share = entrance.share(step)
        alpha = share
        translationY = (1f - share) * Motion.enterRise.toPx()
    }
}

/**
 * True when the caller appears for the first time during this visit, so that a
 * chart grows then and not again after a rotation or on coming back.
 */
@Composable
fun rememberFirstShow(): Boolean {
    var shown by rememberSaveable { mutableStateOf(false) }
    val first = remember { !shown }
    LaunchedEffect(Unit) { shown = true }
    return first
}
