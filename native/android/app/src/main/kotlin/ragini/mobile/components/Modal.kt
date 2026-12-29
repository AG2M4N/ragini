package ragini.mobile.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ragini.mobile.theme.Motion
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

/** Told when a dialog or sheet has not only been closed but is off the screen. */
internal val LocalOnGone = compositionLocalOf<() -> Unit> { {} }

/**
 * For a dialog or sheet about [value]. [content] is there while there is one,
 * and then a little longer with `visible` false, for the last value to slide
 * away. After that everything it remembered is lost.
 *
 * ```
 * WhilePresent(editing) { user, visible ->
 *     EditUserModal(visible, user, onClose = { editing = null })
 * }
 * ```
 */
@Composable
fun <T : Any> WhilePresent(value: T?, content: @Composable (value: T, visible: Boolean) -> Unit) {
    var leaving by remember { mutableStateOf<T?>(null) }
    if (value != null) SideEffect { leaving = value }
    val shown = value ?: leaving ?: return
    CompositionLocalProvider(LocalOnGone provides { leaving = null }) {
        key(shown) { content(shown, value != null) }
    }
}

/** The same for one that is simply open or not. */
@Composable
fun WhileOpen(open: Boolean, content: @Composable (visible: Boolean) -> Unit) =
    WhilePresent(if (open) Unit else null) { _, visible -> content(visible) }

/**
 * A card over the dimmed screen. Tapping outside or going back calls
 * [onClose]. State remembered inside [content] is lost when it closes.
 *
 * Close it with [visible] and not by leaving it out, so that it can slide away;
 * [WhilePresent] helps with that.
 */
@Composable
fun Modal(
    visible: Boolean,
    onClose: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Still on screen, or on its way out.
    var present by remember { mutableStateOf(false) }
    val onGone by rememberUpdatedState(LocalOnGone.current)
    val shown = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        if (visible) {
            present = true
            shown.animateTo(1f, Motion.panel)
        } else if (present) {
            shown.animateTo(0f, Motion.panelOut)
            present = false
            onGone()
        }
    }
    if (!visible && !present) return

    val shape = RoundedCornerShape(Radius.lg)
    // Android fades the dark background behind it in and out by itself.
    Dialog(onDismissRequest = { if (visible) onClose() }) {
        Column(
            modifier = Modifier
                .graphicsLayer {
                    alpha = shown.value.coerceIn(0f, 1f)
                    translationY = (1f - shown.value) * Motion.panelRise.toPx()
                }
                .ignoreTouches(!visible)
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .clip(shape)
                .background(RaginiColors.card)
                .border(Dp.Hairline, RaginiColors.border2, shape)
                .verticalScroll(rememberScrollState()),
        ) {
            if (title != null || subtitle != null) {
                Column(Modifier.padding(Spacing.lg)) {
                    if (title != null) Text(text = title, style = RaginiText.h2)
                    if (subtitle != null) {
                        Text(
                            text = subtitle,
                            color = RaginiColors.paperDim,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
                HorizontalDivider(thickness = Dp.Hairline, color = RaginiColors.border)
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                content = content,
            )
        }
    }
}

/** While [ignore], nothing inside can be tapped: a second tap on "Delete" would count again. */
private fun Modifier.ignoreTouches(ignore: Boolean): Modifier = pointerInput(ignore) {
    if (!ignore) return@pointerInput
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}

/** Asks before doing something. Both buttons close the dialog. */
@Composable
fun ConfirmModal(
    visible: Boolean,
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onClose: () -> Unit,
    danger: Boolean = false,
) {
    Modal(visible = visible, onClose = onClose, title = title) {
        Text(text = message, color = RaginiColors.paperDim, fontSize = 13.sp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.End),
        ) {
            GhostButton(text = "Cancel", onClick = onClose)
            val confirm = {
                onClose()
                onConfirm()
            }
            if (danger) {
                DangerButton(text = confirmText, onClick = confirm)
            } else {
                PrimaryButton(text = confirmText, onClick = confirm)
            }
        }
    }
}
