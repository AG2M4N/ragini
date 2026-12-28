package ragini.mobile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.mobile.theme.RaginiColors

/** A circle with the person's initials. */
@Composable
fun Avatar(name: String?, modifier: Modifier = Modifier, size: Dp = 30.dp) {
    Box(
        modifier = modifier
            .size(size)
            .background(RaginiColors.ink3, CircleShape)
            .border(1.dp, RaginiColors.border2, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initials(name),
            color = RaginiColors.paper2,
            fontSize = (size.value * 0.36f).sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

private val HONORIFIC = Regex("""^(Mr\.|Mrs\.|Smt\.|Mst\.|Ms\.|Dr\.)\s*""", RegexOption.IGNORE_CASE)

private fun initials(name: String?): String {
    if (name.isNullOrBlank()) return "—"
    return HONORIFIC.replace(name, "")
        .split(" ")
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.take(1) }
        .uppercase()
}
