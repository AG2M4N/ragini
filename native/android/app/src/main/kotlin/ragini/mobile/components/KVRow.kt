package ragini.mobile.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText

/** A name on the left and its value on the right. [total] sets off a sum. */
@Composable
fun KVRow(
    k: String,
    v: String,
    modifier: Modifier = Modifier,
    total: Boolean = false,
    tone: Tone = Tone.NEUTRAL,
) {
    KVRow(k = k, modifier = modifier, total = total) {
        Text(
            text = v,
            style = if (total) RaginiText.figure(17.sp) else TextStyle(fontSize = 13.sp),
            color = if (tone == Tone.NEUTRAL) RaginiColors.paper else tone.foreground,
            textAlign = TextAlign.End,
        )
    }
}

/** For a value that is more than text, such as a [Badge]. */
@Composable
fun KVRow(
    k: String,
    modifier: Modifier = Modifier,
    total: Boolean = false,
    value: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth()) {
        if (total) {
            HorizontalDivider(
                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
                thickness = Dp.Hairline,
                color = RaginiColors.border,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = k,
                color = RaginiColors.paperMute,
                fontSize = 13.sp,
                modifier = Modifier.weight(1f),
            )
            value()
        }
    }
}
