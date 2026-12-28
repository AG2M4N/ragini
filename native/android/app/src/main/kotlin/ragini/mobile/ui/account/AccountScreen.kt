package ragini.mobile.ui.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ragini.core.User
import ragini.core.UserRole
import ragini.mobile.BuildConfig
import ragini.mobile.LocalAppState
import ragini.mobile.components.Card
import ragini.mobile.components.ConfirmModal
import ragini.mobile.components.DangerButton
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.GhostButton
import ragini.mobile.components.Screen
import ragini.mobile.connection.ConnectionState
import ragini.mobile.currentApi
import ragini.mobile.currentUser
import ragini.mobile.navigation.LocalNavigator
import ragini.mobile.navigation.Routes
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.common.rememberLoad
import ragini.mobile.ui.connection.ConnectionDetails
import ragini.mobile.ui.connection.ConnectionModePicker
import ragini.mobile.ui.connection.ConnectionStatus
import ragini.mobile.ui.owner.NoticeModal
import ragini.mobile.ui.owner.serverName

@Composable
fun AccountScreen() {
    val app = LocalAppState.current
    val user = currentUser()
    var confirmingSignOut by remember { mutableStateOf(false) }
    var changingPassword by remember { mutableStateOf(false) }

    // The reply to signing in has no last sign-in time, so ask for it. If that
    // fails, the card simply goes without.
    rememberLoad("me") { app.session.refreshUser() }

    Screen(title = "Account") {
        if (user != null) UserCard(user)
        ConnectionCard()
        if (user?.role == UserRole.OWNER) OwnerCard()
        Card {
            Text(text = "SECURITY", style = RaginiText.label)
            Column(
                modifier = Modifier.padding(top = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                GhostButton(
                    text = "Change password",
                    onClick = { changingPassword = true },
                    modifier = Modifier.fillMaxWidth(),
                )
                DangerButton(
                    text = "Sign out",
                    onClick = { confirmingSignOut = true },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Text(
            text = "Ragini Diagnostic · v${BuildConfig.VERSION_NAME}",
            style = RaginiText.dim.copy(fontSize = 11.sp),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }

    ConfirmModal(
        visible = confirmingSignOut,
        title = "Sign out?",
        message = "You'll need to sign back in to use the app.",
        confirmText = "Sign out",
        onConfirm = { app.logout() },
        onClose = { confirmingSignOut = false },
        danger = true,
    )
    if (changingPassword) {
        ChangePasswordModal(
            onClose = { changingPassword = false },
            onChanged = {
                changingPassword = false
                app.logout()
            },
        )
    }
}

@Composable
private fun UserCard(user: User) {
    Card {
        Text(text = "SIGNED IN AS", style = RaginiText.label)
        Text(
            text = user.displayName,
            style = RaginiText.h2,
            modifier = Modifier.padding(top = Spacing.sm),
        )
        Text(
            text = "@${user.username}  ·  ${user.role.serverName}",
            style = RaginiText.dim,
            modifier = Modifier.padding(top = 2.dp),
        )
        user.lastLoginAt?.takeIf { it.isNotEmpty() }?.let {
            Text(
                text = "Last login: $it",
                style = RaginiText.dim.copy(fontSize = 11.sp),
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

/** Where the server is and how it is reached, with a way to change that. */
@Composable
private fun ConnectionCard() {
    val connection = LocalAppState.current.connection
    val state by connection.state.collectAsStateWithLifecycle()
    Card {
        Text(text = "SERVER", style = RaginiText.label)
        when (val current = state) {
            is ConnectionState.Ready -> {
                Text(
                    text = connection.serverAddress(current.route),
                    style = RaginiText.mono.copy(fontSize = 13.sp),
                    modifier = Modifier.padding(top = Spacing.sm),
                )
                Text(
                    text = "Connected · ${current.route.label}",
                    style = RaginiText.dim.copy(fontSize = 11.sp),
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            else -> ConnectionStatus(Modifier.padding(top = Spacing.sm))
        }
        Text(
            text = "CONNECTION",
            style = RaginiText.label,
            modifier = Modifier.padding(top = Spacing.lg, bottom = Spacing.sm),
        )
        ConnectionModePicker()
        ConnectionDetails(Modifier.padding(top = Spacing.sm))
        TailscaleSignOut(Modifier.padding(top = Spacing.md))
    }
}

/** Removes this phone from the clinic's Tailscale network, after asking. */
@Composable
private fun TailscaleSignOut(modifier: Modifier = Modifier) {
    val connection = LocalAppState.current.connection
    val signOut = rememberAction()
    var confirm by remember { mutableStateOf(false) }

    Column(modifier = modifier) {
        GhostButton(
            text = "Sign this phone out of Tailscale",
            onClick = { confirm = true },
            enabled = !signOut.busy,
            busy = signOut.busy,
        )
        val error = signOut.error
        if (error != null) {
            ErrorBox(error, modifier = Modifier.padding(top = Spacing.sm))
        }
    }
    ConfirmModal(
        visible = confirm,
        title = "Sign out of Tailscale?",
        message = "This phone will be removed from the clinic's Tailscale network. " +
            "Using Tailscale again needs a new sign-in.",
        confirmText = "Sign out",
        onConfirm = {
            confirm = false
            signOut.run { connection.signOutOfTailscale() }
        },
        onClose = { confirm = false },
        danger = true,
    )
}

@Composable
private fun OwnerCard() {
    val api = currentApi()
    val navigator = LocalNavigator.current
    val backup = rememberAction()
    var done by remember { mutableStateOf<String?>(null) }
    Card {
        Text(text = "OWNER ACTIONS", style = RaginiText.label)
        Column(
            modifier = Modifier.padding(top = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            GhostButton(
                text = "↓ Backup database now",
                onClick = {
                    backup.run {
                        api.backups.run()
                        done = "Backup completed."
                    }
                },
                busy = backup.busy,
                modifier = Modifier.fillMaxWidth(),
            )
            GhostButton(
                text = "⚠ Agent sync & failures",
                onClick = { navigator.open(Routes.OWNER_AGENTS) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                text = "Restore, user management and the audit log are in the owner tools " +
                    "menu on Home.",
                style = RaginiText.dim.copy(fontSize = 11.sp),
            )
        }
    }
    NoticeModal(title = "Backup", message = done, onClose = { done = null })
    NoticeModal(title = "Backup failed", message = backup.error, onClose = backup::clearError)
}
