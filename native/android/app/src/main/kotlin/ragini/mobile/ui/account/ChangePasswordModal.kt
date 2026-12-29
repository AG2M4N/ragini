package ragini.mobile.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.Field
import ragini.mobile.components.Modal
import ragini.mobile.components.Morph
import ragini.mobile.components.PasswordInput
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.Reveal
import ragini.mobile.components.RevealError
import ragini.mobile.currentApi
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.ActionState
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.owner.ModalButtons

private const val MIN_PASSWORD = 8

/**
 * @param onChanged called once the user has read that the password was changed.
 *   The server has ended all their sessions by then, so sign out here too.
 */
@Composable
internal fun ChangePasswordModal(visible: Boolean, onClose: () -> Unit, onChanged: () -> Unit) {
    val change = rememberAction()
    var changed by remember { mutableStateOf(false) }

    Modal(
        visible = visible,
        onClose = {
            if (changed) {
                onChanged()
            } else if (!change.busy) {
                // Closing would cancel the request with its outcome unknown.
                onClose()
            }
        },
        title = if (changed) "Password changed" else "Change password",
    ) {
        Morph(changed) { done ->
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                if (done) {
                    Text(
                        text = "Sign back in with your new password.",
                        color = RaginiColors.paperDim,
                        fontSize = 13.sp,
                    )
                    PrimaryButton(
                        text = "OK",
                        onClick = onChanged,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    ChangePasswordForm(change, onCancel = onClose, onDone = { changed = true })
                }
            }
        }
    }
}

@Composable
private fun ChangePasswordForm(change: ActionState, onCancel: () -> Unit, onDone: () -> Unit) {
    val api = currentApi()
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    Field("Current password") {
        PasswordInput(
            value = current,
            onValueChange = { current = it },
            placeholder = "••••••••",
        )
    }
    Field("New password (min $MIN_PASSWORD chars)") {
        PasswordInput(value = next, onValueChange = { next = it })
    }
    Field("Confirm new password") {
        PasswordInput(value = confirm, onValueChange = { confirm = it })
    }
    RevealError(change.error)
    Reveal(next.isNotEmpty() && next != confirm) { ErrorBox("Passwords don't match.") }
    ModalButtons(
        confirmText = "Change password",
        enabled = current.isNotEmpty() && next.length >= MIN_PASSWORD && next == confirm,
        busy = change.busy,
        onCancel = onCancel,
        onConfirm = {
            change.run {
                api.auth.changePassword(current, next)
                onDone()
            }
        },
    )
}
