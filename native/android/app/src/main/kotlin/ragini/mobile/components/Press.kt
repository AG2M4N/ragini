package ragini.mobile.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ragini.mobile.theme.Motion

/**
 * Makes something tappable: the ripple, cut off at [shape], and shrinking a
 * little while it is held. Put it before the background, so that both shrink.
 */
@Composable
fun Modifier.pressable(
    onClick: () -> Unit,
    shape: Shape = RectangleShape,
    enabled: Boolean = true,
    role: Role? = null,
    pressedScale: Float = Motion.PRESSED_SCALE,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressing = this.pressEffect(source, pressedScale)
    return (if (shape == RectangleShape) pressing else pressing.clip(shape)).clickable(
        interactionSource = source,
        indication = LocalIndication.current,
        enabled = enabled,
        role = role,
        onClick = onClick,
    )
}

/** The shrinking alone, for what is selectable or toggleable through [source]. */
fun Modifier.pressEffect(
    source: InteractionSource,
    pressedScale: Float = Motion.PRESSED_SCALE,
): Modifier = this then PressElement(source, pressedScale)

private data class PressElement(
    val source: InteractionSource,
    val pressedScale: Float,
) : ModifierNodeElement<PressNode>() {
    override fun create() = PressNode(source, pressedScale)

    override fun update(node: PressNode) = node.update(source, pressedScale)

    override fun InspectorInfo.inspectableProperties() {
        name = "pressEffect"
    }
}

/** A node of its own, so that pressing a row does not recompose it. */
private class PressNode(
    private var source: InteractionSource,
    private var pressedScale: Float,
) : Modifier.Node(), LayoutModifierNode {
    private val held = Animatable(0f)
    private var watching: Job? = null

    /** False with "Remove animations": then it only dims. */
    private var shrinks = true

    override fun onAttach() = watch()

    fun update(source: InteractionSource, pressedScale: Float) {
        this.pressedScale = pressedScale
        if (source != this.source) {
            this.source = source
            watch()
        }
    }

    private fun watch() {
        watching?.cancel()
        watching = coroutineScope.launch {
            shrinks = coroutineContext[MotionDurationScale]?.scaleFactor != 0f
            held.snapTo(0f)
            var down: Job? = null
            var up: Job? = null
            source.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        up?.cancel()
                        down = launch { held.animateTo(1f, Motion.press) }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel -> {
                        // A quick tap is still seen to go all the way down.
                        val pressing = down
                        up = launch {
                            pressing?.join()
                            held.animateTo(0f, Motion.standard())
                        }
                    }
                }
            }
        }
    }

    override fun MeasureScope.measure(
        measurable: Measurable,
        constraints: Constraints,
    ): MeasureResult {
        val placeable = measurable.measure(constraints)
        return layout(placeable.width, placeable.height) {
            placeable.placeWithLayer(0, 0) {
                val share = held.value
                if (shrinks) {
                    scaleX = 1f - (1f - pressedScale) * share
                    scaleY = scaleX
                }
                alpha = (1f - (1f - Motion.PRESSED_ALPHA) * share).coerceAtMost(1f)
            }
        }
    }
}
