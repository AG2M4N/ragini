package ragini.mobile.ui.connection

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import ragini.mobile.components.GhostButton
import ragini.mobile.components.Sheet
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

/** What is wrong with the connection, and everything the user can do about it. */
@Composable
fun ConnectionSheet(visible: Boolean, onClose: () -> Unit) {
    Sheet(visible = visible, onClose = onClose) {
        Text(
            text = "CLINIC NETWORK",
            style = RaginiText.mute.copy(letterSpacing = 2.sp),
            color = RaginiColors.accent,
            modifier = Modifier.padding(bottom = Spacing.sm),
        )
        ConnectionStatus()
        Text(
            text = "CONNECTION",
            style = RaginiText.label,
            modifier = Modifier.padding(top = Spacing.xl, bottom = Spacing.sm),
        )
        ConnectionModePicker()
        ConnectionDetails(Modifier.padding(top = Spacing.lg))
        GhostButton(
            text = "Close",
            onClick = onClose,
            modifier = Modifier.padding(top = Spacing.md).fillMaxWidth(),
        )
    }
}
