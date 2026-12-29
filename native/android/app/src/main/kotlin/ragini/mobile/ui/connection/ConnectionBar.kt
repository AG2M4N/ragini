package ragini.mobile.ui.connection

import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import ragini.mobile.LocalAppState
import ragini.mobile.components.Reveal
import ragini.mobile.components.Swap
import ragini.mobile.components.pressable
import ragini.mobile.connection.ConnectionState
import ragini.mobile.theme.Motion
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.Spacing

/** Most connections are there sooner than this, and need no mention. */
private const val PATIENCE_MS = 600L
private const val CONNECTED_FOR_MS = 1_200L

private enum class BarState(
    val text: String,
    val dot: Color,
    val action: String? = null,
    val pulsing: Boolean = false,
) {
    CONNECTING("Connecting to the clinic…", RaginiColors.accent, pulsing = true),
    FAILED("Not connected", RaginiColors.bad, action = "Details"),
    SIGN_IN("This phone needs a Tailscale sign-in", RaginiColors.accent, action = "Open"),
    APPROVAL("Waiting for approval in Tailscale", RaginiColors.accent, action = "Details"),
    CONNECTED("Connected", RaginiColors.good),
}

private fun barState(state: ConnectionState): BarState = when (state) {
    ConnectionState.Connecting -> BarState.CONNECTING
    is ConnectionState.Failed -> BarState.FAILED
    is ConnectionState.NeedsSignIn -> BarState.SIGN_IN
    ConnectionState.NeedsApproval -> BarState.APPROVAL
    is ConnectionState.Ready -> BarState.CONNECTED
}

/**
 * A slim bar above every screen while there is no way to the server, and for a
 * moment after there is again. It opens the sheet with the details, which also
 * opens by itself when the user has to do something.
 */
@Composable
fun ConnectionBar(modifier: Modifier = Modifier) {
    val state by LocalAppState.current.connection.state.collectAsStateWithLifecycle()
    val ready = state is ConnectionState.Ready
    val needsUser = state is ConnectionState.NeedsSignIn || state is ConnectionState.NeedsApproval

    var showing by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ready) {
        if (!ready) {
            if (!showing) delay(PATIENCE_MS)
            showing = true
        } else if (showing) {
            delay(CONNECTED_FOR_MS)
            showing = false
        }
    }

    var sheet by rememberSaveable { mutableStateOf(false) }
    // Once, until there has been a connection again: closing it is an answer.
    var offered by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(ready, needsUser) {
        if (ready) {
            sheet = false
            offered = false
        } else if (needsUser && !offered) {
            offered = true
            sheet = true
        }
    }

    Reveal(visible = showing, modifier = modifier) {
        Bar(barState(state), onClick = { sheet = true })
    }
    ConnectionSheet(visible = sheet, onClose = { sheet = false })
}

@Composable
private fun Bar(state: BarState, onClick: () -> Unit) {
    Swap(
        target = state,
        modifier = Modifier
            .fillMaxWidth()
            .pressable(onClick, role = Role.Button, pressedScale = Motion.PRESSED_ROW_SCALE)
            .background(RaginiColors.cardAlt)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) { shown ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 36.dp)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (shown.pulsing) PulsingDot(shown.dot) else Dot(shown.dot)
            Text(
                text = shown.text,
                color = RaginiColors.paper2,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (shown.action != null) {
                Text(
                    text = shown.action,
                    color = RaginiColors.accent,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

@Composable
private fun Dot(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.size(8.dp).background(color, CircleShape))
}

@Composable
private fun PulsingDot(color: Color) {
    val transition = rememberInfiniteTransition(label = "connecting")
    val pulse = transition.animateFloat(1f, 0.35f, Motion.pulse, label = "dot")
    Dot(
        color,
        Modifier.graphicsLayer {
            alpha = pulse.value
            scaleX = 0.7f + 0.3f * pulse.value
            scaleY = scaleX
        },
    )
}
