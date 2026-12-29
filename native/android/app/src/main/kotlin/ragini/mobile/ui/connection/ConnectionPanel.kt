package ragini.mobile.ui.connection

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import ragini.mobile.LocalAppState
import ragini.mobile.components.Chip
import ragini.mobile.components.Morph
import ragini.mobile.components.PrimaryButton
import ragini.mobile.components.RevealValue
import ragini.mobile.components.TextLink
import ragini.mobile.connection.ConnectionMode
import ragini.mobile.connection.ConnectionState
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

/**
 * What stands between the app and the server, and what the user can do about
 * it.
 */
@Composable
fun ConnectionStatus(modifier: Modifier = Modifier) {
    val connection = LocalAppState.current.connection
    val state by connection.state.collectAsStateWithLifecycle()
    val mode by connection.mode.collectAsStateWithLifecycle()

    Morph(target = state, modifier = modifier.fillMaxWidth(), kindOf = { it.javaClass }) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            StatusText(it, mode, onRetry = connection::retry)
        }
    }
}

@Composable
private fun StatusText(state: ConnectionState, mode: ConnectionMode, onRetry: () -> Unit) {
    val context = LocalContext.current
    when (state) {
        // Only seen for a moment, while whatever shows this goes away.
        is ConnectionState.Ready ->
            Text(text = "Connected", style = RaginiText.h2, color = RaginiColors.good)

        ConnectionState.Connecting -> {
            Text(text = "Connecting…", style = RaginiText.h2)
            Copy(
                when (mode) {
                    ConnectionMode.AUTOMATIC -> "Looking for the clinic server."
                    ConnectionMode.LAN_ONLY ->
                        "Looking for the clinic server on this Wi-Fi network."
                    ConnectionMode.TAILSCALE_ONLY ->
                        "Reaching the clinic server over Tailscale."
                },
            )
            Spinner()
        }

        is ConnectionState.NeedsSignIn -> {
            Text(text = "Sign this phone in", style = RaginiText.h2)
            Copy(
                "Away from the clinic Wi-Fi, this phone reaches the server through the " +
                    "clinic's Tailscale network, which it has to join once. Sign in with " +
                    "the clinic's Tailscale account, then come back to this app.",
            )
            PrimaryButton(
                text = "Sign in with Tailscale",
                onClick = { openInBrowser(context, state.authUrl) },
                modifier = Modifier.fillMaxWidth(),
            )
            Text(text = "Waiting for the sign-in to finish…", style = RaginiText.dim)
        }

        ConnectionState.NeedsApproval -> {
            Text(text = "Waiting for approval", style = RaginiText.h2)
            Copy(
                "This phone is signed in, but an admin still has to approve it on the " +
                    "Machines page of the Tailscale admin console.",
            )
            Spinner()
        }

        is ConnectionState.Failed -> {
            Text(text = "Could not connect", style = RaginiText.h2)
            Text(text = state.message, color = RaginiColors.badText, fontSize = 13.sp)
            PrimaryButton(
                text = "Try again",
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Chooses between automatic, clinic Wi-Fi only and Tailscale only. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConnectionModePicker(modifier: Modifier = Modifier) {
    val connection = LocalAppState.current.connection
    val mode by connection.mode.collectAsStateWithLifecycle()
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        ConnectionMode.entries.forEach { option ->
            Chip(
                text = option.label,
                on = option == mode,
                onClick = { connection.setMode(option) },
            )
        }
    }
}

/** A link that shows the embedded Tailscale node's recent log lines. */
@Composable
fun ConnectionDetails(modifier: Modifier = Modifier) {
    val connection = LocalAppState.current.connection
    val scope = rememberCoroutineScope()
    var details by remember { mutableStateOf<String?>(null) }
    Column(modifier) {
        TextLink(
            text = "Show connection details",
            color = RaginiColors.paperMute,
            onClick = { scope.launch { details = connection.logTail() } },
        )
        RevealValue(details) {
            Text(text = it, style = RaginiText.mono.copy(fontSize = 10.sp, lineHeight = 14.sp))
        }
    }
}

@Composable
private fun Copy(text: String) {
    Text(text = text, color = RaginiColors.paper2, fontSize = 13.sp, lineHeight = 19.sp)
}

@Composable
private fun Spinner() {
    CircularProgressIndicator(
        modifier = Modifier.padding(top = Spacing.xs).size(20.dp),
        color = RaginiColors.accent,
        strokeWidth = 2.dp,
    )
}

private fun openInBrowser(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (e: ActivityNotFoundException) {
        // No browser on this phone. The screen keeps waiting; nothing to open.
    }
}
