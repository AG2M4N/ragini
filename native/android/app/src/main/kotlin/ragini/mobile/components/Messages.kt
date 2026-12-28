package ragini.mobile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Radius
import ragini.mobile.theme.Spacing

/** What went wrong, with "Try again" when [onRetry] is given. */
@Composable
fun ErrorBox(message: String, modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    val shape = RoundedCornerShape(Radius.sm)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(RaginiColors.badSoft, shape)
            .border(1.dp, RaginiColors.badBorder, shape)
            .padding(Spacing.md),
    ) {
        Text(text = message, color = RaginiColors.badText, fontSize = 13.sp)
        if (onRetry != null) TextLink(text = "Try again", onClick = onRetry)
    }
}

/** Something worth noticing that is not an error. */
@Composable
fun NoticeBox(message: String, modifier: Modifier = Modifier) {
    Text(
        text = message,
        color = RaginiColors.warn,
        fontSize = 13.sp,
        modifier = modifier
            .fillMaxWidth()
            .background(RaginiColors.warnSoft, RoundedCornerShape(Radius.sm))
            .padding(Spacing.md),
    )
}

/** Shown in place of content that is on its way. */
@Composable
fun LoadingRow(modifier: Modifier = Modifier, text: String = "Loading…") {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(16.dp),
            color = RaginiColors.accent,
            strokeWidth = 2.dp,
        )
        Text(text = text, style = RaginiText.dim)
    }
}
