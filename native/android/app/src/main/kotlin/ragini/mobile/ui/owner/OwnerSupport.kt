package ragini.mobile.ui.owner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import java.util.Locale
import ragini.core.UserRole
import ragini.core.parseTimestamp
import ragini.mobile.components.Badge
import ragini.mobile.components.CardSkeletons
import ragini.mobile.components.GhostButton
import ragini.mobile.components.Loaded
import ragini.mobile.components.Modal
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.RevealError
import ragini.mobile.components.Screen
import ragini.mobile.components.Swap
import ragini.mobile.components.Tone
import ragini.mobile.components.WhilePresent
import ragini.mobile.components.entrance
import ragini.mobile.currentUser
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.LoadState

// Small pieces shared by the owner screens and the Account tab.

private const val ONLINE_FOR_MS = 5 * 60 * 1000L

/** Shows [content], and so loads its data, only for owners. */
@Composable
internal fun OwnerOnly(content: @Composable () -> Unit) {
    val user = currentUser() ?: return // signing out
    if (user.role == UserRole.OWNER) {
        content()
    } else {
        Screen { Text(text = "Only owners can open this screen.", style = RaginiText.dim) }
    }
}

/** A message with an OK button. Shows nothing while [message] is null. */
@Composable
internal fun NoticeModal(title: String, message: String?, onClose: () -> Unit) {
    WhilePresent(message) { text, visible ->
        Modal(visible = visible, onClose = onClose, title = title) {
            Text(text = text, color = RaginiColors.paperDim, fontSize = 13.sp)
            PrimaryButton(text = "OK", onClick = onClose, modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * What a list screen shows below its header: the error, if there is one to show,
 * and the list, or grey shapes until it is known.
 */
@Composable
internal fun <T : Any> LoadedList(load: LoadState<T>, content: @Composable (T) -> Unit) {
    Column(Modifier.entrance(2)) {
        RevealError(load.error, Modifier.padding(bottom = Spacing.md), onRetry = load::refresh)
        if (load.value != null || load.loading) {
            Loaded(load.value, skeleton = { CardSkeletons() }, content = content)
        }
    }
}

/** The line above a list. Never empty, because the header goes away without it. */
internal fun <T : Any> LoadState<T>.crumb(describe: (T) -> String): String {
    val loaded = value
    return when {
        loaded != null -> describe(loaded)
        error != null -> "Not loaded"
        else -> "Loading"
    }
}

/** An agent PC counts as online for five minutes after it was last seen. */
internal fun isOnline(lastSeen: String?, now: Long): Boolean {
    val seen = lastSeen?.let { parseTimestamp(it) } ?: return false
    return now - seen < ONLINE_FOR_MS
}

@Composable
internal fun OnlineBadge(online: Boolean) {
    Swap(online) { on ->
        if (on) {
            Badge(text = "Online", tone = Tone.GOOD, dot = true)
        } else {
            Badge(text = "Offline")
        }
    }
}

/** Small grey text. */
@Composable
internal fun Meta(text: String, modifier: Modifier = Modifier, fontSize: TextUnit = 12.sp) {
    Text(
        text = text,
        color = RaginiColors.paperMute,
        fontSize = fontSize,
        modifier = modifier,
    )
}

/** "owner" or "staff", as the server writes it. */
internal val UserRole.serverName: String get() = name.lowercase(Locale.ROOT)

/** Cancel and confirm, side by side at the bottom of a form. */
@Composable
internal fun ModalButtons(
    confirmText: String,
    enabled: Boolean,
    busy: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        GhostButton(
            text = "Cancel",
            onClick = onCancel,
            enabled = !busy,
            modifier = Modifier.weight(1f),
        )
        PrimaryButton(
            text = confirmText,
            onClick = onConfirm,
            enabled = enabled,
            busy = busy,
            modifier = Modifier.weight(1f),
        )
    }
}
