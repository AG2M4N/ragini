package ragini.mobile.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.mobile.theme.Motion
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors

// Buttons are as wide as their text. Pass Modifier.fillMaxWidth() for a
// full-width one, or Modifier.weight(1f) to share a row.

/** The main action. While [busy] it shows a spinner and cannot be pressed. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
) = BaseButton(
    text, onClick, modifier, enabled, busy,
    background = RaginiColors.accent,
    foreground = RaginiColors.onAccent,
    border = Color.Transparent,
    weight = FontWeight.SemiBold,
)

/** Any other action. */
@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
) = BaseButton(
    text, onClick, modifier, enabled, busy,
    background = RaginiColors.cardAlt,
    foreground = RaginiColors.paper,
    border = RaginiColors.border2,
    weight = FontWeight.Normal,
)

/** An action that deletes something or signs out. */
@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
) = BaseButton(
    text, onClick, modifier, enabled, busy,
    background = RaginiColors.badSoft,
    foreground = RaginiColors.bad,
    border = Color.Transparent,
    weight = FontWeight.SemiBold,
)

/** Text that can be tapped. */
@Composable
fun TextLink(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = RaginiColors.accent,
    enabled: Boolean = true,
) {
    val strength = animateFloatAsState(if (enabled) 1f else DISABLED_ALPHA, Motion.fade, label = "link")
    Text(
        text = text,
        color = color,
        fontSize = 13.sp,
        modifier = modifier
            .graphicsLayer { alpha = strength.value }
            .pressable(onClick = onClick, enabled = enabled, role = Role.Button)
            .padding(vertical = 8.dp),
    )
}

private const val DISABLED_ALPHA = 0.4f

@Composable
private fun BaseButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    busy: Boolean,
    background: Color,
    foreground: Color,
    border: Color,
    weight: FontWeight,
) {
    val shape = RoundedCornerShape(Radius.sm)
    val strength = animateFloatAsState(
        targetValue = if (enabled || busy) 1f else DISABLED_ALPHA,
        animationSpec = Motion.fade,
        label = "enabled",
    )
    // From the text, at 0, to the spinner. The text keeps its place, so that
    // the button does not change its size.
    val spinner = animateFloatAsState(if (busy) 1f else 0f, Motion.fade, label = "busy")
    val spinning by remember { derivedStateOf { spinner.value > 0f } }
    Box(
        modifier = modifier
            .graphicsLayer { alpha = strength.value }
            .pressable(
                onClick = onClick,
                shape = shape,
                enabled = enabled && !busy,
                role = Role.Button,
            )
            .background(background)
            .border(Dp.Hairline, border, shape)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = foreground,
            fontSize = 14.sp,
            fontWeight = weight,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer { alpha = 1f - spinner.value },
        )
        if (spinning) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp).graphicsLayer { alpha = spinner.value },
                color = foreground,
                strokeWidth = 2.dp,
            )
        }
    }
}
