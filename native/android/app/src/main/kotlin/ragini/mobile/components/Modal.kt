package ragini.mobile.components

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Radius
import ragini.mobile.theme.Spacing

/**
 * A card over the dimmed screen. Tapping outside or going back calls
 * [onClose]. State remembered inside [content] is lost when it closes.
 */
@Composable
fun Modal(
    visible: Boolean,
    onClose: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!visible) return
    val shape = RoundedCornerShape(Radius.lg)
    Dialog(onDismissRequest = onClose) {
        Column(
            modifier = Modifier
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
