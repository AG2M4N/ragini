package ragini.mobile.ui.owner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import ragini.core.RecoveryStatus
import ragini.mobile.components.Badge
import ragini.mobile.components.Card
import ragini.mobile.components.ErrorBox
import ragini.mobile.components.Field
import ragini.mobile.components.GhostButton
import ragini.mobile.components.Morph
import ragini.mobile.components.PasswordInput
import ragini.mobile.components.Reveal
import ragini.mobile.components.RevealError
import ragini.mobile.components.Screen
import ragini.mobile.components.Swap
import ragini.mobile.components.Tone
import ragini.mobile.components.entrance
import ragini.mobile.currentApi
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.LoadState
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.common.rememberLoad

private const val MIN_RECOVERY_PASSWORD = 12

@Composable
fun OwnerConfigScreen() = OwnerOnly { ConfigContent() }

@Composable
private fun ConfigContent() {
    val api = currentApi()
    val status = rememberLoad("recovery-status") { api.auth.recoveryStatus() }
    val config = rememberLoad("config") { api.config.get() }

    Screen(
        crumb = "Server settings + rescue password",
        refreshing = status.refreshing || config.refreshing,
        onRefresh = {
            status.refresh()
            config.refresh()
        },
    ) {
        RecoveryCard(status, Modifier.entrance(1))
        LoadedList(config) { ServerConfigCard(it) }
    }
}

// ── Recovery password ───────────────────────────────────────────────────────

@Composable
private fun RecoveryCard(status: LoadState<RecoveryStatus>, modifier: Modifier = Modifier) {
    var editing by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<String?>(null) }
    val configured = status.value?.configured

    Card(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Column(Modifier.weight(1f)) {
                CardTitle("Recovery password")
                CardText(
                    "A second \"rescue\" password. Any user who forgets their login can " +
                        "reset their own password using this from the Login screen. Store " +
                        "it somewhere safe — sealed envelope, password manager, etc.",
                )
            }
            Swap(configured) { set ->
                when (set) {
                    true -> Badge(text = "✓ Set", tone = Tone.GOOD)
                    false -> Badge(text = "Not set", tone = Tone.WARN)
                    null -> Unit // not known yet
                }
            }
        }
        RevealError(status.error, Modifier.padding(top = Spacing.md), onRetry = status::refresh)
        Morph(editing) { open ->
            if (open) {
                RecoveryForm(
                    onCancel = { editing = false },
                    onSaved = {
                        editing = false
                        saved = "Recovery password saved. Keep it somewhere safe."
                        status.refresh()
                    },
                )
            } else {
                GhostButton(
                    text = if (configured == true) {
                        "Change recovery password"
                    } else {
                        "Set recovery password"
                    },
                    onClick = { editing = true },
                    modifier = Modifier.padding(top = Spacing.md).fillMaxWidth(),
                )
            }
        }
    }
    NoticeModal(title = "Saved", message = saved, onClose = { saved = null })
}

@Composable
private fun RecoveryForm(onCancel: () -> Unit, onSaved: () -> Unit) {
    val api = currentApi()
    val save = rememberAction()
    var current by remember { mutableStateOf("") }
    var recovery by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        HorizontalDivider(
            modifier = Modifier.padding(top = Spacing.md),
            thickness = Dp.Hairline,
            color = RaginiColors.border,
        )
        Field("Your current login password") {
            PasswordInput(value = current, onValueChange = { current = it })
        }
        Field("New recovery password (min $MIN_RECOVERY_PASSWORD chars)") {
            PasswordInput(value = recovery, onValueChange = { recovery = it })
        }
        Field("Confirm") {
            PasswordInput(value = confirm, onValueChange = { confirm = it })
        }
        Reveal(recovery.isNotEmpty() && recovery != confirm) {
            ErrorBox("Recovery passwords don't match.")
        }
        ModalButtons(
            confirmText = "Save",
            enabled = current.isNotEmpty() && recovery.length >= MIN_RECOVERY_PASSWORD &&
                recovery == confirm,
            busy = save.busy,
            onCancel = onCancel,
            onConfirm = {
                save.run {
                    api.auth.setRecovery(current, recovery)
                    onSaved()
                }
            },
        )
    }
    NoticeModal(title = "Failed", message = save.error, onClose = save::clearError)
}

// ── Read-only config view ───────────────────────────────────────────────────

@Composable
private fun ServerConfigCard(config: JsonObject) {
    Card {
        CardTitle("Server config")
        CardText(
            "Read-only here. Edit on the desktop web app for full controls.",
            Modifier.padding(bottom = Spacing.md),
        )
        // The server sends them in no particular order.
        config.entries.sortedBy { it.key }.forEach { (key, value) ->
            HorizontalDivider(thickness = Dp.Hairline, color = RaginiColors.border)
            Column(Modifier.fillMaxWidth().padding(vertical = Spacing.sm)) {
                Text(
                    text = key,
                    style = RaginiText.mono.copy(fontSize = 11.sp),
                    color = RaginiColors.paperMute,
                )
                Text(
                    text = displayText(value),
                    color = RaginiColors.paper2,
                    fontSize = 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

private fun displayText(value: JsonElement): String = when (value) {
    is JsonPrimitive -> value.content
    is JsonArray -> value.joinToString(", ") { displayText(it) }
    // Not spelled out: the report printers' entries contain their tokens.
    is JsonObject -> "{…}"
}

@Composable
private fun CardTitle(text: String) {
    Text(text = text, style = RaginiText.h2.copy(fontSize = 17.sp))
}

@Composable
private fun CardText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = RaginiColors.paperDim,
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        modifier = modifier.padding(top = 4.dp),
    )
}
