package ragini.mobile.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import ragini.mobile.theme.Motion
import ragini.mobile.theme.RaginiColors

/** The size the yellow fill grows from when a chip is chosen. */
private const val FILL_FROM = 0.8f

/** A filter or choice that is on or off. */
@Composable
fun Chip(
    text: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val fill = animateFloatAsState(if (on) 1f else 0f, Motion.standard(), label = "fill")
    val border by animateColorAsState(
        targetValue = if (on) Color.Transparent else RaginiColors.border2,
        animationSpec = Motion.standard(),
        label = "border",
    )
    val color by animateColorAsState(
        targetValue = if (on) RaginiColors.onAccent else RaginiColors.paper2,
        animationSpec = Motion.standard(),
        label = "text",
    )
    Box(
        modifier = modifier
            .height(30.dp)
            .pressEffect(source)
            .clip(CircleShape)
            .selectable(
                selected = on,
                interactionSource = source,
                indication = LocalIndication.current,
                onClick = {
                    if (!on) haptics.select()
                    onClick()
                },
            )
            .drawBehind {
                drawRect(RaginiColors.cardAlt)
                val share = fill.value.coerceIn(0f, 1f)
                if (share > 0f) {
                    val grown = size * (FILL_FROM + (1f - FILL_FROM) * share)
                    drawRoundRect(
                        color = RaginiColors.accent,
                        topLeft = center - Offset(grown.width / 2, grown.height / 2),
                        size = grown,
                        cornerRadius = CornerRadius(grown.height / 2),
                        alpha = share,
                    )
                }
            }
            .border(1.dp, border, CircleShape)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = color,
            fontSize = 12.sp,
            fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}
