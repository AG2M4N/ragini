package ragini.mobile.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.sp
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.Field
import ragini.mobile.components.GhostButton
import ragini.mobile.components.Modal
import ragini.mobile.components.Morph
import ragini.mobile.components.PasswordInput
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.Reveal
import ragini.mobile.components.RevealError
import ragini.mobile.components.TextInput
import ragini.mobile.currentApi
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberAction

private const val MIN_PASSWORD = 8

/** Sets a new password using the clinic's recovery password. */
@Composable
fun ForgotPasswordModal(visible: Boolean, initialUsername: String, onClose: () -> Unit) {
    var done by remember { mutableStateOf(false) }
    Modal(
        visible = visible,
        onClose = onClose,
        title = if (done) "✓ Password reset" else "Reset your password",
        subtitle = if (done) {
            null
        } else {
            "Enter your username, the recovery password from your safe, and a new password."
        },
    ) {
        Morph(done) { finished ->
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                if (finished) {
                    Text(
                        text = "Your password has been reset. Please sign in with your new " +
                            "password.",
                        color = RaginiColors.paperDim,
                        fontSize = 13.sp,
                    )
                    PrimaryButton(
                        text = "OK",
                        onClick = onClose,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    ForgotPasswordForm(
                        initialUsername,
                        onDone = { done = true },
                        onCancel = onClose,
                    )
                }
            }
        }
    }
}

@Composable
private fun ForgotPasswordForm(
    initialUsername: String,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val api = currentApi()
    val reset = rememberAction()
    var username by remember { mutableStateOf(initialUsername) }
    var recovery by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    val canSubmit = username.isNotEmpty() && recovery.isNotEmpty() &&
        newPassword.length >= MIN_PASSWORD && newPassword == confirm

    Field("Your username") {
        TextInput(
            value = username,
            onValueChange = { username = it },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
            ),
        )
    }
    Field("Recovery password") {
        PasswordInput(value = recovery, onValueChange = { recovery = it })
    }
    Field("New password (min $MIN_PASSWORD chars)") {
        PasswordInput(value = newPassword, onValueChange = { newPassword = it })
    }
    Field("Confirm new password") {
        PasswordInput(value = confirm, onValueChange = { confirm = it })
    }
    Reveal(newPassword.isNotEmpty() && newPassword != confirm) {
        ErrorBox("Passwords don't match.")
    }
    RevealError(reset.error)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        GhostButton(text = "Cancel", onClick = onCancel, modifier = Modifier.weight(1f))
        PrimaryButton(
            text = "Reset password",
            onClick = {
                reset.run {
                    api.auth.recover(username, recovery, newPassword)
                    onDone()
                }
            },
            enabled = canSubmit,
            busy = reset.busy,
            modifier = Modifier.weight(1f),
        )
    }
}
