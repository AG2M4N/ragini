package ragini.mobile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.mobile.theme.RaginiColors

/** The meaning of a colour, shared by badges, tiles and rows. */
enum class Tone(val foreground: Color, val background: Color) {
    NEUTRAL(RaginiColors.paper2, RaginiColors.cardAlt),
    GHOST(RaginiColors.paperDim, Color.Transparent),
    GOOD(RaginiColors.good, RaginiColors.goodSoft),
    BAD(RaginiColors.bad, RaginiColors.badSoft),
    WARN(RaginiColors.warn, RaginiColors.warnSoft),
    INFO(RaginiColors.info, RaginiColors.infoSoft),
    ACCENT(RaginiColors.accent, RaginiColors.accentSoft),
}

@Composable
fun Badge(
    text: String,
    modifier: Modifier = Modifier,
    tone: Tone = Tone.NEUTRAL,
    dot: Boolean = false,
) {
    Row(
        modifier = modifier
            .background(tone.background, CircleShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot) {
            Box(Modifier.size(6.dp).background(tone.foreground, CircleShape))
        }
        Text(
            text = text,
            color = tone.foreground,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp,
        )
    }
}

/** How far a record's report is. Fades over when that changes. */
@Composable
fun ReportBadge(sent: Boolean, ready: Boolean, modifier: Modifier = Modifier) {
    val state = when {
        sent -> "Sent" to Tone.INFO
        ready -> "Ready" to Tone.ACCENT
        else -> "Pending" to Tone.NEUTRAL
    }
    Swap(state, modifier) { (text, tone) -> Badge(text = text, tone = tone, dot = true) }
}
