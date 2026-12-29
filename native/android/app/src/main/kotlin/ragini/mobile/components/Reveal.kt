package ragini.mobile.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ragini.mobile.theme.Motion

// Things that come, go and change in place.

private class Holder<T>(var value: T?)

/**
 * [value], or the last one there was. For what is on its way out: it still has
 * to show what it was about.
 */
@Composable
fun <T : Any> rememberLast(value: T?): T? {
    val last = remember { Holder<T>(null) }
    if (value != null) last.value = value
    return last.value
}

/** Opens and closes in place: its height grows from the top while it fades in. */
@Composable
fun Reveal(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = Motion.expand,
        exit = Motion.collapse,
        label = "reveal",
    ) {
        content()
    }
}

/** Like [Reveal], open while there is a [value]. */
@Composable
fun <T : Any> RevealValue(
    value: T?,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val last = rememberLast(value)
    Reveal(visible = value != null, modifier = modifier) {
        if (last != null) content(last)
    }
}

/** An [ErrorBox] that opens and closes. [modifier] is for the box itself. */
@Composable
fun RevealError(
    message: String?,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
) = RevealValue(message) { ErrorBox(it, modifier, onRetry) }

/** Fades from one to the other when [target] changes. */
@Composable
fun <T> Swap(target: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) =
    Crossfade(target, modifier, Motion.fade, label = "swap", content = content)

/**
 * Like [Swap], for contents of different heights: its own height follows.
 *
 * @param kindOf what has to change for it to fade; otherwise the content is
 *   updated as it is.
 */
@Composable
fun <T> Morph(
    target: T,
    modifier: Modifier = Modifier,
    kindOf: (T) -> Any? = { it },
    content: @Composable (T) -> Unit,
) = AnimatedContent(
    targetState = target,
    modifier = modifier,
    transitionSpec = {
        fadeIn(Motion.fade) togetherWith fadeOut(Motion.fade) using
            SizeTransform { _, _ -> Motion.size }
    },
    label = "morph",
    contentKey = kindOf,
) {
    content(it)
}

private class AnimatedRow<T>(val key: Any, var item: T, visible: Boolean) {
    val visibility = MutableTransitionState(visible)
    val gone: Boolean get() = visibility.isIdle && !visibility.currentState
}

private class AnimatedRowList<T> {
    var current: List<AnimatedRow<T>>? = null
        private set

    fun update(items: List<T>, keyOf: (T) -> Any) {
        val old = current
        val known = old.orEmpty().associateBy { it.key }
        val next = items.mapTo(mutableListOf()) { item ->
            val key = keyOf(item)
            // The first list is simply there; what is added later opens.
            val row = known[key] ?: AnimatedRow(key, item, visible = old == null)
            row.item = item
            row.visibility.targetState = true
            row
        }
        // What was removed closes where it was: after the row it followed.
        val kept = next.mapTo(mutableSetOf()) { it.key }
        old.orEmpty().forEachIndexed { index, row ->
            if (row.key in kept || row.gone) return@forEachIndexed
            row.visibility.targetState = false
            next.add(next.indexOf(old?.getOrNull(index - 1)) + 1, row)
        }
        current = next
    }
}

/**
 * A short list inside a scrolling column, whose rows open and close as they are
 * added and removed. For a long one use a LazyColumn with `animateItem()`.
 *
 * @param keyOf identifies a row; no two may have the same.
 */
@Composable
fun <T> AnimatedRows(
    items: List<T>,
    keyOf: (T) -> Any,
    modifier: Modifier = Modifier,
    spacing: Dp = 0.dp,
    content: @Composable (index: Int, item: T) -> Unit,
) {
    val rows = remember { AnimatedRowList<T>() }
    rows.update(items, keyOf)
    Column(modifier) {
        rows.current.orEmpty().forEachIndexed { index, row ->
            key(row.key) {
                val item = row.item
                AnimatedVisibility(
                    visibleState = row.visibility,
                    enter = Motion.expand,
                    exit = Motion.collapse,
                    label = "row",
                ) {
                    Box(Modifier.padding(top = if (index > 0) spacing else 0.dp)) {
                        content(index, item)
                    }
                }
            }
        }
    }
}

/**
 * Moves an item of a lazy list to its new place, and fades it in and out when
 * it is added or removed. So another day or filter fades from list to list. The
 * item needs a key.
 */
fun Modifier.glide(scope: LazyItemScope): Modifier = with(scope) {
    animateItem(
        fadeInSpec = Motion.fade,
        placementSpec = Motion.offset,
        fadeOutSpec = Motion.fade,
    )
}
