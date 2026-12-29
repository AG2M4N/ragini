package ragini.mobile.ui.owner

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import ragini.core.NewUser
import ragini.core.User
import ragini.core.UserRole
import ragini.core.UserUpdate
import ragini.mobile.LocalAppState
import ragini.mobile.components.AnimatedRows
import ragini.mobile.components.Badge
import ragini.mobile.components.Card
import ragini.mobile.components.Chip
import ragini.mobile.components.Field
import ragini.mobile.components.GhostButton
import ragini.mobile.components.Modal
import ragini.mobile.components.PasswordInput
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.RevealError
import ragini.mobile.components.Screen
import ragini.mobile.components.TextInput
import ragini.mobile.components.Tone
import ragini.mobile.components.WhileOpen
import ragini.mobile.components.WhilePresent
import ragini.mobile.components.pressEffect
import ragini.mobile.currentApi
import ragini.mobile.currentUser
import ragini.mobile.theme.Motion
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.common.rememberLoad

private const val MIN_PASSWORD = 8

@Composable
fun OwnerUsersScreen() = OwnerOnly { UsersContent() }

@Composable
private fun UsersContent() {
    val api = currentApi()
    val users = rememberLoad("users") { api.users.list() }
    var showNew by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<User?>(null) }

    Screen(
        crumb = users.crumb { "${it.size} accounts" },
        refreshing = users.refreshing,
        onRefresh = users::refresh,
        rightAccessory = { PrimaryButton(text = "+ New", onClick = { showNew = true }) },
    ) {
        LoadedList(users) { list ->
            AnimatedRows(list, keyOf = { it.id }, spacing = Spacing.md) { _, user ->
                UserCard(user, onEdit = { editing = user })
            }
        }
    }

    WhileOpen(showNew) { visible ->
        NewUserModal(
            visible = visible,
            onClose = { showNew = false },
            onCreated = {
                showNew = false
                users.refresh()
            },
        )
    }
    WhilePresent(editing) { user, visible ->
        EditUserModal(
            visible = visible,
            user = user,
            onClose = { editing = null },
            onSaved = {
                editing = null
                users.refresh()
            },
        )
    }
}

@Composable
private fun UserCard(user: User, onEdit: () -> Unit) {
    Card {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(text = user.displayName, style = RaginiText.h2.copy(fontSize = 17.sp))
                Meta("@${user.username}", Modifier.padding(top = 2.dp))
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Badge(
                    text = user.role.serverName,
                    tone = if (user.role == UserRole.OWNER) Tone.ACCENT else Tone.NEUTRAL,
                )
                if (!user.active) Badge(text = "inactive", tone = Tone.BAD)
            }
        }
        Row(
            modifier = Modifier.padding(top = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val lastLogin = user.lastLoginAt
            Meta(
                text = if (lastLogin.isNullOrEmpty()) "" else "Last login: $lastLogin",
                modifier = Modifier.weight(1f),
            )
            GhostButton(text = "Edit", onClick = onEdit)
        }
    }
}

@Composable
private fun NewUserModal(visible: Boolean, onClose: () -> Unit, onCreated: () -> Unit) {
    val api = currentApi()
    val create = rememberAction()
    var username by remember { mutableStateOf("") }
    var fullName by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var role by remember { mutableStateOf(UserRole.STAFF) }

    // Closing would cancel the request with its outcome unknown.
    Modal(visible, onClose = { if (!create.busy) onClose() }, title = "New user") {
        Field("Username") {
            TextInput(
                value = username,
                onValueChange = { username = it },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                ),
            )
        }
        FullNameField(fullName, onValueChange = { fullName = it })
        Field("Password (min $MIN_PASSWORD chars)") {
            PasswordInput(value = password, onValueChange = { password = it })
        }
        RoleField(role, onSelect = { role = it })
        RevealError(create.error)
        ModalButtons(
            confirmText = "Create",
            enabled = username.isNotEmpty() && password.length >= MIN_PASSWORD,
            busy = create.busy,
            onCancel = onClose,
            onConfirm = {
                create.run {
                    api.users.create(
                        NewUser(username, password, role, fullName.ifEmpty { null }),
                    )
                    onCreated()
                }
            },
        )
    }
}

/**
 * The Expo app could only list and create users. The wording and rules here are
 * those of the web app's Users page.
 */
@Composable
private fun EditUserModal(
    visible: Boolean,
    user: User,
    onClose: () -> Unit,
    onSaved: () -> Unit,
) {
    val api = currentApi()
    val session = LocalAppState.current.session
    val isSelf = currentUser()?.id == user.id
    val save = rememberAction()
    var fullName by remember { mutableStateOf(user.fullName.orEmpty()) }
    var role by remember { mutableStateOf(user.role) }
    var active by remember { mutableStateOf(user.active) }
    var newPassword by remember { mutableStateOf("") }
    val toggle = remember { MutableInteractionSource() }

    Modal(
        visible = visible,
        onClose = { if (!save.busy) onClose() },
        title = "Edit user — ${user.username}",
    ) {
        FullNameField(fullName, onValueChange = { fullName = it })
        RoleField(role, onSelect = { role = it })
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .pressEffect(toggle, Motion.PRESSED_ROW_SCALE)
                .toggleable(
                    value = active,
                    interactionSource = toggle,
                    indication = LocalIndication.current,
                    role = Role.Switch,
                    onValueChange = { active = it },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = "Active", style = RaginiText.body, modifier = Modifier.weight(1f))
            Switch(checked = active, onCheckedChange = null)
        }
        Field("Reset password (leave blank to keep)") {
            PasswordInput(
                value = newPassword,
                onValueChange = { newPassword = it },
                placeholder = "New password (min $MIN_PASSWORD chars)",
            )
        }
        RevealError(save.error)
        ModalButtons(
            confirmText = "Save",
            enabled = newPassword.isEmpty() || newPassword.length >= MIN_PASSWORD,
            busy = save.busy,
            onCancel = onClose,
            onConfirm = {
                save.run {
                    api.users.update(
                        user.id,
                        UserUpdate(role, fullName, active, newPassword.ifEmpty { null }),
                    )
                    if (isSelf) {
                        // This phone keeps its own copy of the signed-in user.
                        try {
                            session.refreshUser()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // The change itself was saved.
                        }
                    }
                    onSaved()
                }
            },
        )
    }
}

@Composable
private fun FullNameField(value: String, onValueChange: (String) -> Unit) {
    Field("Full name") {
        TextInput(
            value = value,
            onValueChange = onValueChange,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        )
    }
}

@Composable
private fun RoleField(role: UserRole, onSelect: (UserRole) -> Unit) {
    Field("Role") {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Chip(
                text = "Staff",
                on = role == UserRole.STAFF,
                onClick = { onSelect(UserRole.STAFF) },
                modifier = Modifier.weight(1f),
            )
            Chip(
                text = "Owner",
                on = role == UserRole.OWNER,
                onClick = { onSelect(UserRole.OWNER) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
