package ragini.mobile.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

/** White at [alpha], for everything faint in the charts. */
internal fun white(alpha: Float): Color = RaginiColors.paper.copy(alpha = alpha)

/** The small-caps heading of a card or section. */
@Composable
internal fun CapsLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = RaginiColors.paperMute,
) {
    Text(
        text = text.uppercase(),
        style = RaginiText.mute.copy(letterSpacing = 1.2.sp),
        color = color,
        modifier = modifier,
    )
}

/** A coloured dot, what it stands for, and its amount at the right. */
@Composable
internal fun LegendRow(color: Color, label: String, amount: Number, note: String? = null) {
    Row(
        // Read out as one item.
        modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(text = label, color = RaginiColors.paperDim, fontSize = 12.5.sp)
            if (note != null) Text(text = note, style = RaginiText.mute)
        }
        Text(
            text = rupeeSign(amount),
            color = RaginiColors.paper,
            fontSize = 13.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}
