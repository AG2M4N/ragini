package ragini.mobile.ui.account

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ragini.core.User
import ragini.core.UserRole
import ragini.mobile.BuildConfig
import ragini.mobile.LocalAppState
import ragini.mobile.components.Card
import ragini.mobile.components.ConfirmModal
import ragini.mobile.components.DangerButton
import ragini.mobile.components.GhostButton
import ragini.mobile.components.LineIcon
import ragini.mobile.components.LineIconKind
import ragini.mobile.components.Pill
import ragini.mobile.components.RevealError
import ragini.mobile.components.RevealValue
import ragini.mobile.components.Screen
import ragini.mobile.components.Swap
import ragini.mobile.components.TextLink
import ragini.mobile.components.WhileOpen
import ragini.mobile.components.entrance
import ragini.mobile.components.gridBlock
import ragini.mobile.components.personInitials
import ragini.mobile.components.pressable
import ragini.mobile.connection.ConnectionMode
import ragini.mobile.connection.ConnectionRoute
import ragini.mobile.connection.ConnectionState
import ragini.mobile.currentApi
import ragini.mobile.currentUser
import ragini.mobile.navigation.LocalNavigator
import ragini.mobile.navigation.Routes
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.common.rememberLoad
import ragini.mobile.ui.connection.ConnectionModePicker
import ragini.mobile.ui.owner.NoticeModal
import ragini.mobile.ui.owner.serverName

@Composable
fun AccountScreen() {
    val app = LocalAppState.current
    val user = currentUser()
    var confirmingSignOut by remember { mutableStateOf(false) }
    var changingPassword by remember { mutableStateOf(false) }
    // The server is told first, which can take a few seconds without a connection.
    var signingOut by remember { mutableStateOf(false) }
    fun signOut() {
        signingOut = true
        app.logout()
    }

    // The reply to signing in has no last sign-in time, so ask for it. If that
    // fails, the card simply goes without.
    rememberLoad("me") { app.session.refreshUser() }

    Screen(title = "Account") {
        if (user != null) ProfileHero(user, Modifier.entrance(1))
        ConnectionCard(Modifier.entrance(2))
        if (user?.role == UserRole.OWNER) OwnerTools(Modifier.entrance(3))
        Card(Modifier.entrance(4)) {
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
                    busy = signingOut,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Text(
            text = "Ragini Diagnostic · v${BuildConfig.VERSION_NAME}",
            style = RaginiText.dim.copy(fontSize = 11.sp),
            textAlign = TextAlign.Center,
            modifier = Modifier.entrance(5).fillMaxWidth(),
        )
    }

    ConfirmModal(
        visible = confirmingSignOut,
        title = "Sign out?",
        message = "You'll need to sign back in to use the app.",
        confirmText = "Sign out",
        onConfirm = ::signOut,
        onClose = { confirmingSignOut = false },
        danger = true,
    )
    WhileOpen(changingPassword) { visible ->
        ChangePasswordModal(
            visible = visible,
            onClose = { changingPassword = false },
            onChanged = {
                changingPassword = false
                signOut()
            },
        )
    }
}

/** Who is signed in. */
@Composable
private fun ProfileHero(user: User, modifier: Modifier = Modifier) {
    val owner = user.role == UserRole.OWNER
    Row(
        modifier = modifier.fillMaxWidth().gridBlock(RaginiColors.violet).padding(18.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(RaginiColors.bg.copy(alpha = 0.25f), CircleShape)
                // The name is right beside it.
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = personInitials(user.displayName),
                style = RaginiText.h2.copy(fontSize = 22.sp),
                maxLines = 1,
            )
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = user.displayName,
                style = RaginiText.h1.copy(fontSize = 24.sp, lineHeight = 30.sp),
            )
            Text(
                text = "@${user.username}",
                style = RaginiText.mono.copy(fontSize = 13.sp),
                color = RaginiColors.paper.copy(alpha = 0.9f),
                modifier = Modifier.padding(top = 2.dp),
            )
            Pill(
                text = user.role.serverName.uppercase(),
                fill = if (owner) RaginiColors.accent else RaginiColors.paper.copy(alpha = 0.2f),
                color = if (owner) RaginiColors.onAccent else RaginiColors.paper,
                modifier = Modifier.padding(top = 10.dp),
            )
            RevealValue(user.lastLoginAt?.takeIf { it.isNotEmpty() }) {
                Text(
                    text = "Last login: $it",
                    color = RaginiColors.paper.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 10.dp),
                )
            }
        }
    }
}

/**
 * Where the server is and how it is reached, with a way to change that. What to
 * do without a connection is in the sheet that the connection bar opens.
 */
@Composable
private fun ConnectionCard(modifier: Modifier = Modifier) {
    val connection = LocalAppState.current.connection
    val state by connection.state.collectAsStateWithLifecycle()
    val mode by connection.mode.collectAsStateWithLifecycle()
    Card(modifier) {
        Text(text = "CONNECTION", style = RaginiText.label)
        val status = when (val current = state) {
            is ConnectionState.Ready ->
                "Connected · ${current.route.label}" to RaginiColors.mint
            ConnectionState.Connecting -> "Connecting…" to RaginiColors.warn
            is ConnectionState.NeedsSignIn -> "Sign this phone in" to RaginiColors.warn
            ConnectionState.NeedsApproval -> "Waiting for approval" to RaginiColors.warn
            is ConnectionState.Failed -> "Could not connect" to RaginiColors.bad
        }
        Swap(status, Modifier.fillMaxWidth().padding(top = 14.dp)) { (text, dot) ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(9.dp).background(dot, CircleShape))
                Text(
                    text = text,
                    color = RaginiColors.paper,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        // Without a connection, the address the chosen mode tries first.
        val route = (state as? ConnectionState.Ready)?.route
            ?: if (mode == ConnectionMode.TAILSCALE_ONLY) {
                ConnectionRoute.TAILSCALE
            } else {
                ConnectionRoute.LAN
            }
        Text(
            text = connection.serverAddress(route),
            style = RaginiText.mono,
            color = RaginiColors.paperDim,
            modifier = Modifier.padding(top = 6.dp),
        )
        ConnectionModePicker(Modifier.padding(top = Spacing.lg))
        ConnectionLog(Modifier.padding(top = Spacing.sm))
        TailscaleSignOut(Modifier.padding(top = Spacing.sm))
    }
}

/** Shows and hides the embedded Tailscale node's recent log lines. */
@Composable
private fun ConnectionLog(modifier: Modifier = Modifier) {
    val connection = LocalAppState.current.connection
    val scope = rememberCoroutineScope()
    var log by remember { mutableStateOf<String?>(null) }
    Column(modifier) {
        TextLink(
            text = if (log == null) "Show connection details" else "Hide connection details",
            onClick = {
                if (log == null) scope.launch { log = connection.logTail() } else log = null
            },
            color = RaginiColors.paperDim,
        )
        RevealValue(log) {
            Text(
                text = it,
                style = RaginiText.mono.copy(fontSize = 10.sp, lineHeight = 14.sp),
                color = RaginiColors.paperDim,
            )
        }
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
            modifier = Modifier.fillMaxWidth(),
        )
        RevealError(signOut.error, Modifier.padding(top = Spacing.sm))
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

// ── Owner tools ─────────────────────────────────────────────────────────────

/** What only owners can do, two to a row. */
@Composable
private fun OwnerTools(modifier: Modifier = Modifier) {
    val api = currentApi()
    val navigator = LocalNavigator.current
    val backup = rememberAction()
    var done by remember { mutableStateOf<String?>(null) }

    Column(
        // A little more room, because this section has no card around it.
        modifier = modifier.padding(vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(text = "OWNER TOOLS", style = RaginiText.label)
        ToolRow {
            Tool(
                title = "Backup now",
                caption = "Save a snapshot",
                color = RaginiColors.mint,
                onClick = {
                    backup.run {
                        api.backups.run()
                        done = "Backup completed."
                    }
                },
                busy = backup.busy,
            ) { ToolGlyph("↓") }
            Tool(
                title = "Agents",
                caption = "Sync and failures",
                color = RaginiColors.violet,
                onClick = { navigator.open(Routes.OWNER_AGENTS) },
            ) { ToolGlyph("⇅") }
        }
        ToolRow {
            Tool(
                title = "Users",
                caption = "Staff and owners",
                color = RaginiColors.indigo,
                onClick = { navigator.open(Routes.OWNER_USERS) },
            ) { LineIcon(LineIconKind.PERSON, RaginiColors.paper, size = 22.dp) }
            Tool(
                title = "Agent keys",
                caption = "Reception PC keys",
                color = RaginiColors.accent,
                onClick = { navigator.open(Routes.OWNER_AGENT_KEYS) },
            ) { LineIcon(LineIconKind.KEY, RaginiColors.onAccent, size = 22.dp) }
        }
        ToolRow {
            Tool(
                title = "Audit log",
                caption = "Who did what",
                color = RaginiColors.rose,
                onClick = { navigator.open(Routes.OWNER_AUDIT) },
            ) { ToolGlyph("≡") }
            Tool(
                title = "Backups",
                caption = "View and restore",
                color = RaginiColors.mint,
                onClick = { navigator.open(Routes.OWNER_BACKUPS) },
            ) { ToolGlyph("▤") }
        }
        ToolRow {
            Tool(
                title = "Config",
                caption = "Server settings",
                color = RaginiColors.violet,
                onClick = { navigator.open(Routes.OWNER_CONFIG) },
            ) { ToolGlyph("✱") }
            Spacer(Modifier.weight(1f))
        }
    }
    NoticeModal(title = "Backup", message = done, onClose = { done = null })
    NoticeModal(title = "Backup failed", message = backup.error, onClose = backup::clearError)
}

@Composable
private fun ToolRow(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

/** While [busy] it shows a spinner and cannot be pressed. */
@Composable
private fun RowScope.Tool(
    title: String,
    caption: String,
    color: Color,
    onClick: () -> Unit,
    busy: Boolean = false,
    icon: @Composable () -> Unit,
) {
    val shape = RoundedCornerShape(Radius.lg)
    Row(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .pressable(onClick, shape, enabled = !busy, role = Role.Button)
            .background(RaginiColors.card)
            .border(Dp.Hairline, RaginiColors.border, shape)
            .heightIn(min = 88.dp)
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            // Decoration: the title says what the tile is for.
            modifier = Modifier
                .size(36.dp)
                .background(color, RoundedCornerShape(Radius.sm))
                .clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Swap(busy) { working ->
                Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                    if (working) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = RaginiColors.onAccent,
                            strokeWidth = 2.dp,
                        )
                    } else {
                        icon()
                    }
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = RaginiColors.paper,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = caption,
                color = RaginiColors.paperDim,
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun ToolGlyph(glyph: String) {
    Text(
        text = glyph,
        color = RaginiColors.onAccent,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
    )
}
