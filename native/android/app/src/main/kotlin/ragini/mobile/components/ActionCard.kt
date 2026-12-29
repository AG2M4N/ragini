package ragini.mobile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.core.indianNumber
import ragini.mobile.theme.Motion
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText

/** A count of things to do, leading to where they are done. */
@Composable
fun ActionCard(
    count: Int,
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    sub: String? = null,
    alert: Boolean = false,
) {
    val shape = RoundedCornerShape(Radius.md)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressable(onClick, shape, pressedScale = Motion.PRESSED_ROW_SCALE)
            .background(RaginiColors.card)
            .border(Dp.Hairline, RaginiColors.border, shape)
            .padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = indianNumber(count),
            style = RaginiText.figure(26.sp),
            color = if (alert) RaginiColors.accent else RaginiColors.paper,
            modifier = Modifier.widthIn(min = 48.dp),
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
        Text(text = "→", color = RaginiColors.paperMute, fontSize = 16.sp)
    }
}
