package ragini.mobile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.Radius

// Pieces of the hero blocks at the top of the record page and of Account.

/** A solid block of [color] with a faint white grid, like Home's revenue card. */
fun Modifier.gridBlock(color: Color): Modifier = this
    .clip(RoundedCornerShape(Radius.lg))
    .background(color)
    .drawBehind {
        val cell = 24.dp.toPx()
        val line = 1.dp.toPx()
        val white = RaginiColors.paper.copy(alpha = 0.06f)
        var x = cell
        while (x < size.width) {
            drawLine(white, Offset(x, 0f), Offset(x, size.height), line)
            x += cell
        }
        var y = cell
        while (y < size.height) {
            drawLine(white, Offset(0f, y), Offset(size.width, y), line)
            y += cell
        }
    }

/** A short text on a rounded fill. */
@Composable
fun Pill(text: String, fill: Color, color: Color, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = color,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = modifier
            .background(fill, CircleShape)
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

private val TITLE = Regex("""^(Mr\.|Mrs\.|Smt\.|Mst\.|Ms\.|Dr\.)\s*""", RegexOption.IGNORE_CASE)

/** "Mrs. Asha Rao" → "AR", the same letters as in an [Avatar]. */
fun personInitials(name: String?): String {
    if (name.isNullOrBlank()) return "—"
    return TITLE.replace(name, "")
        .split(" ")
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.take(1) }
        .uppercase()
}
