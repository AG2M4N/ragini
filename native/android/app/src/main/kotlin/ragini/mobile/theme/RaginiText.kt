package ragini.mobile.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Text presets. Change one with `RaginiText.body.copy(...)`. */
object RaginiText {
    val serif: FontFamily = FontFamily.Serif
    val monoFamily: FontFamily = FontFamily.Monospace

    val h1 = TextStyle(
        fontFamily = serif,
        fontSize = 26.sp,
        letterSpacing = (-0.4).sp,
        color = RaginiColors.paper,
    )
    val h2 = TextStyle(fontFamily = serif, fontSize = 18.sp, color = RaginiColors.paper)
    val hero = TextStyle(
        fontFamily = serif,
        fontSize = 48.sp,
        lineHeight = 50.sp,
        letterSpacing = (-1.2).sp,
        color = RaginiColors.paper,
    )

    /** Small caps-style heading. Pass the text through `uppercase()`. */
    val label = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        letterSpacing = 1.1.sp,
        color = RaginiColors.paperMute,
    )
    val body = TextStyle(fontSize = 14.sp, color = RaginiColors.paper)
    val dim = TextStyle(fontSize = 12.sp, color = RaginiColors.paperDim)
    val mute = TextStyle(fontSize = 11.sp, color = RaginiColors.paperMute)
    val mono = TextStyle(
        fontFamily = monoFamily,
        fontSize = 12.sp,
        color = RaginiColors.paper2,
    )
}
