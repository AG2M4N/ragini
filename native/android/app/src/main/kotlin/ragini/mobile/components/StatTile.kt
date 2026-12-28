package ragini.mobile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Radius
import ragini.mobile.theme.Spacing

/**
 * A figure with a label above and an optional hint below. In a Row, pass
 * `Modifier.weight(1f)` so tiles share the width.
 */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    tone: Tone = Tone.NEUTRAL,
) {
    val shape = RoundedCornerShape(Radius.md)
    Column(
        modifier = modifier
            .background(RaginiColors.card, shape)
            .border(Dp.Hairline, RaginiColors.border, shape)
            .padding(Spacing.md),
    ) {
        Text(text = label.uppercase(), style = RaginiText.label.copy(fontSize = 10.5.sp))
        Text(
            text = value,
            style = RaginiText.h1,
            color = if (tone == Tone.NEUTRAL) RaginiColors.paper else tone.foreground,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (hint != null) {
            Text(text = hint, style = RaginiText.mute, modifier = Modifier.padding(top = 2.dp))
        }
    }
}
