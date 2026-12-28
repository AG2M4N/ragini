package ragini.mobile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.Radius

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
) {
    Text(
        text = text,
        color = color,
        fontSize = 13.sp,
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
    )
}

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
    Box(
        modifier = modifier
            .alpha(if (enabled || busy) 1f else 0.4f)
            .clip(shape)
            .background(background)
            .border(Dp.Hairline, border, shape)
            .clickable(enabled = enabled && !busy, role = Role.Button, onClick = onClick)
            .defaultMinSize(minHeight = 44.dp)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                color = foreground,
                strokeWidth = 2.dp,
            )
        } else {
            Text(
                text = text,
                color = foreground,
                fontSize = 14.sp,
                fontWeight = weight,
                textAlign = TextAlign.Center,
            )
        }
    }
}
