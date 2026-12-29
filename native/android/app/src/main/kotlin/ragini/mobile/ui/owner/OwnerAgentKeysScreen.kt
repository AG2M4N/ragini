package ragini.mobile.ui.owner

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ragini.core.AgentKey
import ragini.core.CreatedAgentKey
import ragini.core.Endpoints
import ragini.core.relativeTime
import ragini.core.userMessage
import ragini.mobile.components.AnimatedRows
import ragini.mobile.components.Badge
import ragini.mobile.components.Card
import ragini.mobile.components.ConfirmModal
import ragini.mobile.components.DangerButton
import ragini.mobile.components.Field
import ragini.mobile.components.GhostButton
import ragini.mobile.components.Modal
import ragini.mobile.components.NoticeBox
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.RevealError
import ragini.mobile.components.Screen
import ragini.mobile.components.TextInput
import ragini.mobile.components.Tone
import ragini.mobile.components.WhileOpen
import ragini.mobile.components.WhilePresent
import ragini.mobile.components.entrance
import ragini.mobile.components.rememberHaptics
import ragini.mobile.currentApi
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberAction
import ragini.mobile.ui.common.rememberLoad
import ragini.mobile.ui.common.rememberNow

private const val MIN_AGENT_ID = 2

/**
 * Creates a key and holds on to it until the owner has saved it. A ViewModel
 * because the server sends the key only once: it must not be lost when Android
 * recreates the screen, e.g. for a font size change. Never written to disk.
 */
internal class NewAgentKeyModel : ViewModel() {
    var busy: Boolean by mutableStateOf(false)
        private set
    var error: String? by mutableStateOf(null)
        private set
    var created: CreatedAgentKey? by mutableStateOf(null)
        private set

    fun create(api: Endpoints, agentId: String, description: String?) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try {
                created = api.agentKeys.create(agentId, description)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.userMessage()
            } finally {
                busy = false
            }
        }
    }

    fun clearError() {
        error = null
    }

    fun forgetKey() {
        created = null
    }
}

@Composable
fun OwnerAgentKeysScreen() = OwnerOnly { AgentKeysContent() }

@Composable
private fun AgentKeysContent() {
    val api = currentApi()
    val keys = rememberLoad("agent-keys", refreshEveryMs = 30_000) { api.agentKeys.list() }
    val newKey: NewAgentKeyModel = viewModel()
    val revoke = rememberAction()
    val now = rememberNow()
    var showNew by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf<String?>(null) }
    var revoking by remember { mutableStateOf<String?>(null) }

    val created = newKey.created
    LaunchedEffect(created) {
        if (created != null) {
            showNew = false
            keys.refresh()
        }
    }

    Screen(
        crumb = keys.crumb { "${it.size} agents" },
        refreshing = keys.refreshing,
        onRefresh = keys::refresh,
        rightAccessory = {
            PrimaryButton(
                text = "+ New",
                onClick = {
                    newKey.clearError()
                    showNew = true
                },
            )
        },
    ) {
        Text(
            text = buildAnnotatedString {
                append(
                    "Plaintext keys are shown only at creation time. Copy into each agent's ",
                )
                withStyle(
                    SpanStyle(color = RaginiColors.paper2, fontFamily = RaginiText.monoFamily),
                ) {
                    append("config.json")
                }
                append(" immediately.")
            },
            style = RaginiText.dim,
            modifier = Modifier.entrance(1),
        )
        LoadedList(keys) { list ->
            AnimatedRows(list, keyOf = { it.id }, spacing = Spacing.md) { _, key ->
                AgentKeyCard(
                    key = key,
                    now = now,
                    canRevoke = !revoke.busy,
                    revoking = revoke.busy && revoking == key.agentId,
                    onRevoke = { confirming = key.agentId },
                )
            }
        }
    }

    WhilePresent(confirming) { agentId, visible ->
        ConfirmModal(
            visible = visible,
            title = "Revoke this agent key?",
            message = "$agentId will no longer be able to POST records or reports.",
            confirmText = "Revoke",
            onConfirm = {
                revoking = agentId
                revoke.run {
                    api.agentKeys.revoke(agentId)
                    keys.refresh()
                }
            },
            onClose = { confirming = null },
            danger = true,
        )
    }
    NoticeModal(title = "Revoke failed", message = revoke.error, onClose = revoke::clearError)

    WhileOpen(showNew) { visible ->
        NewKeyModal(visible, newKey, onClose = { showNew = false })
    }
    WhilePresent(created) { key, visible ->
        CreatedKeyModal(visible, key, onSaved = newKey::forgetKey)
    }
}

@Composable
private fun AgentKeyCard(
    key: AgentKey,
    now: Long,
    canRevoke: Boolean,
    revoking: Boolean,
    onRevoke: () -> Unit,
) {
    Card {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Column(Modifier.weight(1f)) {
                Text(text = key.agentId, style = RaginiText.h2.copy(fontSize = 16.sp))
                key.description?.takeIf { it.isNotEmpty() }?.let {
                    Meta(it, Modifier.padding(top = 2.dp))
                }
                Row(
                    modifier = Modifier.padding(top = Spacing.sm),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (key.active) {
                        OnlineBadge(isOnline(key.lastSeenAt, now))
                    } else {
                        Badge(text = "Revoked", tone = Tone.BAD)
                    }
                    if (!key.lastSeenAt.isNullOrEmpty()) {
                        Meta("seen ${relativeTime(key.lastSeenAt, now)}")
                    }
                }
                key.lastSeenIp?.takeIf { it.isNotEmpty() }?.let {
                    Text(
                        text = it,
                        style = RaginiText.mono,
                        color = RaginiColors.paperMute,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
            if (key.active) {
                DangerButton(
                    text = "Revoke",
                    onClick = onRevoke,
                    enabled = canRevoke,
                    busy = revoking,
                )
            }
        }
    }
}

@Composable
private fun NewKeyModal(visible: Boolean, model: NewAgentKeyModel, onClose: () -> Unit) {
    val api = currentApi()
    var agentId by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }

    Modal(visible, onClose = { if (!model.busy) onClose() }, title = "New agent key") {
        Field("Agent ID") {
            TextInput(
                value = agentId,
                onValueChange = { agentId = it },
                placeholder = "agent-pc-1",
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                ),
            )
        }
        Field("Description (optional)") {
            TextInput(
                value = description,
                onValueChange = { description = it },
                placeholder = "Reception desk 1",
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                ),
            )
        }
        RevealError(model.error)
        ModalButtons(
            confirmText = "Generate",
            enabled = agentId.length >= MIN_AGENT_ID,
            busy = model.busy,
            onCancel = onClose,
            onConfirm = { model.create(api, agentId, description.ifEmpty { null }) },
        )
    }
}

/** Closes only with its button: a stray tap outside would lose the key for good. */
@Composable
private fun CreatedKeyModal(visible: Boolean, created: CreatedAgentKey, onSaved: () -> Unit) {
    val context = LocalContext.current
    val haptics = rememberHaptics()
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) {
        if (copied) {
            delay(2_000)
            copied = false
        }
    }

    Modal(visible, onClose = {}, title = "Key generated — save it now") {
        NoticeBox("⚠ This is the only time the plaintext key will be shown. Copy it now.")
        Field("Agent ID") { CodeBox(created.agentId) }
        Field("API Key") {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                CodeBox(created.apiKey)
                PrimaryButton(
                    text = if (copied) "✓ Copied" else "Copy API key",
                    onClick = {
                        copySecret(context, created.apiKey)
                        haptics.success()
                        copied = true
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        GhostButton(
            text = "I've saved it",
            onClick = onSaved,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun CodeBox(text: String) {
    val shape = RoundedCornerShape(Radius.sm)
    Text(
        text = text,
        style = RaginiText.mono,
        color = RaginiColors.accent2,
        modifier = Modifier
            .fillMaxWidth()
            .background(Color(0xFF07060A), shape)
            .border(1.dp, RaginiColors.border2, shape)
            .padding(Spacing.md),
    )
}

private fun copySecret(context: Context, secret: String) {
    val clip = ClipData.newPlainText("API key", secret)
    // Keeps Android 13 and later from showing the key in the clipboard preview.
    // The name of ClipDescription.EXTRA_IS_SENSITIVE, which older versions lack.
    clip.description.extras = PersistableBundle().apply {
        putBoolean("android.content.extra.IS_SENSITIVE", true)
    }
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(clip)
}
