package ragini.mobile.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.Spacing

/**
 * A sheet from the bottom. Like [Modal]: keep it in the composition and close
 * it with [visible], so that it can slide back down.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(visible: Boolean, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var present by remember { mutableStateOf(false) }
    val onGone by rememberUpdatedState(LocalOnGone.current)
    LaunchedEffect(visible) {
        if (visible) {
            // The first time, the sheet opens by itself.
            if (present) state.show()
            present = true
        } else if (present) {
            state.hide()
            present = false
            onGone()
        }
    }
    if (!visible && !present) return

    ModalBottomSheet(
        onDismissRequest = onClose,
        sheetState = state,
        shape = RoundedCornerShape(topStart = Radius.lg, topEnd = Radius.lg),
        containerColor = RaginiColors.card,
        contentColor = RaginiColors.paper,
        scrimColor = RaginiColors.scrim,
        dragHandle = { BottomSheetDefaults.DragHandle(color = RaginiColors.border2) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xl),
            content = content,
        )
    }
}
