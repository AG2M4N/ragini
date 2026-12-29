package ragini.mobile.ui.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.core.indianNumber
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Radius

/** The shared ActionCard, with [glyph] on a block of [color] in front. */
@Composable
internal fun AttentionCard(
    glyph: String,
    color: Color,
    count: Int,
    title: String,
    sub: String?,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(Radius.md)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(RaginiColors.card)
            .border(Dp.Hairline, RaginiColors.border, shape)
            .clickable(onClick = onClick)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            // Decoration: the title says what the card is about.
            modifier = Modifier.size(48.dp).background(color, shape).clearAndSetSemantics {},
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = glyph,
                color = RaginiColors.onAccent,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        Text(
            text = indianNumber(count),
            style = RaginiText.h1.copy(fontSize = 30.sp, letterSpacing = (-0.6).sp),
            color = if (count > 0) RaginiColors.accent else RaginiColors.paper,
            modifier = Modifier.widthIn(min = 28.dp),
        )
        Column(Modifier.weight(1f)) {
            Text(text = title, color = RaginiColors.paper, fontSize = 13.5.sp)
            if (sub != null) {
                Text(
                    text = sub,
                    color = RaginiColors.paperMute,
                    fontSize = 11.5.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Text(text = "→", color = RaginiColors.accent, fontSize = 16.sp)
    }
}
