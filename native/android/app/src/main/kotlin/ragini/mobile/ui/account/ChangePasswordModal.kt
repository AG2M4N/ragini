package ragini.mobile.ui.account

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
import ragini.mobile.components.PasswordInput
import ragini.mobile.components.PrimaryButton
import ragini.mobile.currentApi
import ragini.mobile.theme.RaginiColors
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.owner.ModalButtons

private const val MIN_PASSWORD = 8

/**
 * @param onChanged called once the user has read that the password was changed.
 *   The server has ended all their sessions by then, so sign out here too.
 */
@Composable
internal fun ChangePasswordModal(onClose: () -> Unit, onChanged: () -> Unit) {
    val api = currentApi()
    val change = rememberAction()
    var changed by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    if (changed) {
        Modal(visible = true, onClose = onChanged, title = "Password changed") {
            Text(
                text = "Sign back in with your new password.",
                color = RaginiColors.paperDim,
                fontSize = 13.sp,
            )
            PrimaryButton(text = "OK", onClick = onChanged, modifier = Modifier.fillMaxWidth())
        }
        return
    }

    // Closing would cancel the request with its outcome unknown.
    Modal(visible = true, onClose = { if (!change.busy) onClose() }, title = "Change password") {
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
        change.error?.let { ErrorBox(it) }
        if (next.isNotEmpty() && next != confirm) ErrorBox("Passwords don't match.")
        ModalButtons(
            confirmText = "Change password",
            enabled = current.isNotEmpty() && next.length >= MIN_PASSWORD && next == confirm,
            busy = change.busy,
            onCancel = onClose,
            onConfirm = {
                change.run {
                    api.auth.changePassword(current, next)
                    changed = true
                }
            },
        )
    }
}
