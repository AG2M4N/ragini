package ragini.mobile.ui.account

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import ragini.mobile.LocalAppState
import ragini.mobile.components.Card
import ragini.mobile.components.ConfirmModal
import ragini.mobile.components.DangerButton
import ragini.mobile.components.Screen
import ragini.mobile.currentUser
import ragini.mobile.theme.RaginiText

/**
 * PLACEHOLDER — port of mobile/src/screens/Account.tsx. Only signing out works.
 * Replace the body; keep the name and signature, which navigation/AppNav.kt
 * uses.
 */
@Composable
fun AccountScreen() {
    val app = LocalAppState.current
    val user = currentUser()
    var confirming by remember { mutableStateOf(false) }

    Screen(title = "Account") {
        Card {
            Text(text = "SIGNED IN AS", style = RaginiText.label)
            Text(text = user?.displayName.orEmpty(), style = RaginiText.h2)
        }
        DangerButton(
            text = "Sign out",
            onClick = { confirming = true },
            modifier = Modifier.fillMaxWidth(),
        )
    }
    ConfirmModal(
        visible = confirming,
        title = "Sign out?",
        message = "You'll need to sign back in to use the app.",
        confirmText = "Sign out",
        onConfirm = { app.logout() },
        onClose = { confirming = false },
        danger = true,
    )
}
