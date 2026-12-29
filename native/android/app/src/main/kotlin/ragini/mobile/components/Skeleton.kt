package ragini.mobile.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ragini.mobile.theme.Motion
import ragini.mobile.theme.Radius
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

// Shown while nothing is known yet: the real layout, with grey shapes for what
// is still missing. Never a made-up number.

/** How far the light has moved across the screen, from 0 to 1. */
private val LocalShimmer = compositionLocalOf<State<Float>?> { null }

private val LIGHT_WIDTH = 160.dp

/**
 * False where loading has failed: grey shapes that stay for the time being must
 * not look as if something were on its way.
 */
val LocalLoading = compositionLocalOf { true }

/** Gives the [Bone]s inside a light that sweeps over all of them together. */
@Composable
fun Skeleton(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val loading = LocalLoading.current
    CompositionLocalProvider(LocalShimmer provides if (loading) rememberSweep() else null) {
        Box(
            modifier.clearAndSetSemantics {
                contentDescription = if (loading) "Loading" else "Not available"
            },
        ) {
            content()
        }
    }
}

@Composable
private fun rememberSweep(): State<Float> {
    val transition = rememberInfiniteTransition(label = "shimmer")
    return transition.animateFloat(0f, 1f, Motion.shimmer, label = "sweep")
}

/** A grey shape in place of a text or a picture. Give it a size. */
@Composable
fun Bone(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(Radius.sm),
    color: Color = RaginiColors.ink3,
    light: Color = RaginiColors.ink4,
) {
    val sweep = LocalShimmer.current
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp
    var left by remember { mutableFloatStateOf(0f) }
    Box(
        modifier
            .onPlaced { left = it.positionInRoot().x }
            .clip(shape)
            .drawBehind {
                drawRect(color)
                val share = sweep?.value ?: return@drawBehind
                val width = LIGHT_WIDTH.toPx()
                // From just outside the screen's left edge to just outside its right.
                val start = (screenWidth.toPx() + width) * share - width - left
                if (start < size.width && start + width > 0f) {
                    drawRect(
                        Brush.horizontalGradient(
                            listOf(color, light, color),
                            startX = start,
                            endX = start + width,
                        ),
                    )
                }
            },
    )
}

/** A line of text that is still missing, exactly as high as it will be. */
@Composable
fun BoneText(
    width: Dp,
    style: TextStyle,
    modifier: Modifier = Modifier,
    color: Color = RaginiColors.ink3,
    light: Color = RaginiColors.ink4,
) {
    Box(modifier.width(width)) {
        Text(text = " ", style = style)
        Bone(Modifier.matchParentSize().padding(vertical = 3.dp), color = color, light = light)
    }
}

/**
 * Shows [skeleton] until there is a [value], then fades over to [content]. When
 * there is one from the start, it is simply shown.
 */
@Composable
fun <T : Any> Loaded(
    value: T?,
    skeleton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    val arrived = value != null
    val shown = remember { Animatable(if (arrived) 1f else 0f) }
    LaunchedEffect(arrived) {
        val target = if (arrived) 1f else 0f
        if (shown.value != target) shown.animateTo(target, Motion.fade)
    }
    val finished by remember { derivedStateOf { shown.value == 1f } }
    Box(modifier) {
        if (value != null) {
            Box(Modifier.graphicsLayer { alpha = shown.value }) { content(value) }
        }
        if (!arrived || !finished) {
            // The content decides the height as soon as it is there.
            val place = if (arrived) {
                Modifier
                    .matchParentSize()
                    .clipToBounds()
                    .wrapContentHeight(Alignment.Top, unbounded = true)
            } else {
                Modifier
            }
            Skeleton(place.graphicsLayer { alpha = 1f - shown.value }, skeleton)
        }
    }
}

/** A few cards such as the owner screens list, for when nothing is known yet. */
@Composable
fun CardSkeletons(count: Int = 4) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
        repeat(count) { index ->
            Card {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        BoneText(if (index % 2 == 0) 150.dp else 120.dp, RaginiText.h2)
                        BoneText(if (index % 2 == 0) 90.dp else 110.dp, RaginiText.dim)
                    }
                    Bone(Modifier.size(width = 72.dp, height = 36.dp))
                }
            }
        }
    }
}

/** A round one, for an avatar or a dot. */
@Composable
fun BoneCircle(size: Dp, modifier: Modifier = Modifier) =
    Bone(modifier.size(size), shape = CircleShape)
