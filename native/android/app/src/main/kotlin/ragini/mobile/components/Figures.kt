package ragini.mobile.components

import androidx.compose.animation.core.Animatable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.TextUnit
import kotlin.math.round
import kotlin.math.roundToInt
import ragini.mobile.theme.Motion

/** Counts from what is shown to a new value, in whole numbers until the end. */
private class Rolling(start: Double) {
    private val share = Animatable(1f)
    private var from by mutableDoubleStateOf(start)
    private var to by mutableDoubleStateOf(start)

    val shown: State<Double> = derivedStateOf {
        if (share.value >= 1f) to else round(from + (to - from) * share.value)
    }

    suspend fun rollTo(target: Double) {
        if (target == to) return
        // Both ends on what is shown now, so that no step here can be seen.
        from = shown.value
        to = from
        share.snapTo(0f)
        to = target
        share.animateTo(1f, Motion.number)
    }
}

/**
 * [value], counting to a new one when it changes, and ending on exactly it.
 *
 * @param fromZero counts up from zero the first time.
 */
@Composable
fun rememberRolling(value: Double, fromZero: Boolean = false): State<Double> {
    val rolling = remember { Rolling(if (fromZero) 0.0 else value) }
    LaunchedEffect(value) { rolling.rollTo(value) }
    return rolling.shown
}

/**
 * A figure on one line that counts to its new value, and is a little smaller
 * where it would not fit. Only the final one is read out.
 */
@Composable
fun RollingText(
    value: Double,
    format: (Double) -> String,
    modifier: Modifier = Modifier,
    style: TextStyle = TextStyle.Default,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
) {
    val shown by rememberRolling(value)
    Text(
        text = format(shown),
        // Digits of one width, so that nothing shakes while it counts.
        style = style.copy(fontFeatureSettings = "tnum"),
        color = color,
        fontSize = fontSize,
        maxLines = 1,
        softWrap = false,
        modifier = modifier.finalText(format(value)).shrinkToFit(),
    )
}

/**
 * Lets a text of one line be as wide as it wants and scales it down to the
 * width there is. Its height stays the same, so that nothing below it moves.
 */
fun Modifier.shrinkToFit(): Modifier = layout { measurable, constraints ->
    val whole = measurable.measure(constraints.copy(minWidth = 0, maxWidth = Constraints.Infinity))
    val fit = if (whole.width > constraints.maxWidth) {
        constraints.maxWidth.toFloat() / whole.width
    } else {
        1f
    }
    val width = (whole.width * fit).roundToInt().coerceAtLeast(constraints.minWidth)
    layout(width, whole.height) {
        whole.placeWithLayer(0, 0) {
            scaleX = fit
            scaleY = fit
            transformOrigin = TransformOrigin(0f, 0.5f)
        }
    }
}

/** Tells the screen reader the figure it ends on instead of every step. */
fun Modifier.finalText(final: String): Modifier =
    clearAndSetSemantics { text = AnnotatedString(final) }
