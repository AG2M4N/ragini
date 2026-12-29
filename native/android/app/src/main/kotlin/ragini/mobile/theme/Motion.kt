package ragini.mobile.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.InfiniteRepeatableSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

/**
 * How things move, the same as in the iOS app. Every duration and spring in the
 * app comes from here.
 *
 * With "Remove animations" switched on, Compose runs all of these in no time and
 * shows how they end, so nothing here may be needed to make something visible.
 */
object Motion {
    // ── Press ───────────────────────────────────────────────────────────────
    const val PRESSED_SCALE = 0.97f

    /** For rows as wide as the screen, where 0.97 would be a lot. */
    const val PRESSED_ROW_SCALE = 0.985f
    const val PRESSED_ALPHA = 0.85f
    val press: AnimationSpec<Float> = tween(durationMillis = 120, easing = EaseOut)

    // ── Springs ─────────────────────────────────────────────────────────────
    // About 0.35 s with almost no bounce, and about 0.55 s without any.
    private const val STANDARD_DAMPING = 0.9f
    private const val STANDARD_STIFFNESS = 322f
    private const val GENTLE_STIFFNESS = 130f

    fun <T> standard(threshold: T? = null): FiniteAnimationSpec<T> =
        spring(STANDARD_DAMPING, STANDARD_STIFFNESS, threshold)

    fun <T> gentle(threshold: T? = null): FiniteAnimationSpec<T> =
        spring(Spring.DampingRatioNoBouncy, GENTLE_STIFFNESS, threshold)

    /** For something that has earned some attention: a tick, the chosen tab. */
    val bouncy: AnimationSpec<Float> = spring(dampingRatio = 0.5f, stiffness = 420f)

    val offset: FiniteAnimationSpec<IntOffset> = standard(IntOffset.VisibilityThreshold)
    val size: FiniteAnimationSpec<IntSize> = standard(IntSize.VisibilityThreshold)

    // ── Fades ───────────────────────────────────────────────────────────────
    val fade: FiniteAnimationSpec<Float> = tween(durationMillis = 220)
    private val quickFade: FiniteAnimationSpec<Float> = tween(durationMillis = 120)

    // ── Entrance of a screen's sections ─────────────────────────────────────
    const val STAGGER_MS = 45
    const val STAGGER_STEPS = 8
    const val ENTER_MS = 350
    val enterRise: Dp = 14.dp
    val enterEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

    /** The clock all of a screen's sections go by, in milliseconds. */
    const val ENTRANCE_MS = ENTER_MS + STAGGER_STEPS * STAGGER_MS
    val entrance: AnimationSpec<Float> = tween(ENTRANCE_MS, easing = LinearEasing)

    // ── Figures and charts ──────────────────────────────────────────────────
    val number: AnimationSpec<Float> = tween(durationMillis = 600, easing = FastOutSlowInEasing)
    const val CHART_MS = 700

    /** How a chart comes in, from 0 to 1; its parts follow each other within that. */
    val chart: AnimationSpec<Float> = tween(CHART_MS, easing = LinearEasing)
    val chartEasing: Easing = FastOutSlowInEasing

    /** What is on a chart, moving to where new data puts it. */
    val glide: AnimationSpec<Float> = tween(CHART_MS, easing = FastOutSlowInEasing)

    // ── Waiting ─────────────────────────────────────────────────────────────
    val shimmer: InfiniteRepeatableSpec<Float> =
        infiniteRepeatable(tween(durationMillis = 1_200, easing = LinearEasing))
    val pulse: InfiniteRepeatableSpec<Float> =
        infiniteRepeatable(tween(durationMillis = 700), RepeatMode.Reverse)

    /** How long the pull-to-refresh spinner acknowledges a pull there is no connection for. */
    const val ACKNOWLEDGE_MS = 300L

    // ── A refused form ──────────────────────────────────────────────────────
    val shakeDistance: Dp = 8.dp

    /** From side to side once, as a share of [shakeDistance]. */
    val shake: AnimationSpec<Float> = keyframes {
        durationMillis = 360
        0f at 0
        -1f at 60
        1f at 140
        -0.6f at 220
        0.4f at 290
        0f at 360
    }

    // ── Things that open and close in place ─────────────────────────────────
    val expand: EnterTransition = expandVertically(size, Alignment.Top) + fadeIn(fade)
    val collapse: ExitTransition = shrinkVertically(size, Alignment.Top) + fadeOut(quickFade)

    /** A label that is stepped through, such as the day: it moves the way time does. */
    fun stepIn(forward: Boolean): EnterTransition =
        slideInHorizontally(offset) { if (forward) it / 2 else -it / 2 } + fadeIn(fade)

    fun stepOut(forward: Boolean): ExitTransition =
        slideOutHorizontally(offset) { if (forward) -it / 2 else it / 2 } + fadeOut(quickFade)

    // ── Screens ─────────────────────────────────────────────────────────────
    // Material's shared axis for a screen on top of another, and a fade between
    // tabs. Material lets the old screen go before the new one comes, but on a
    // black background that is a black flash: here the two overlap.
    private const val NAV_MS = 300
    private const val NAV_IN_MS = 210
    private const val NAV_SHARE = 0.3f
    private val navOffset: FiniteAnimationSpec<IntOffset> =
        tween(NAV_MS, easing = FastOutSlowInEasing)
    private val navFadeIn: FiniteAnimationSpec<Float> =
        tween(NAV_IN_MS, easing = LinearEasing)
    // Begins once the new screen can be seen.
    private val navFadeOut: FiniteAnimationSpec<Float> =
        tween(NAV_MS - NAV_IN_MS / 2, delayMillis = NAV_IN_MS / 2, easing = LinearEasing)

    val pushIn: EnterTransition =
        slideInHorizontally(navOffset) { (it * NAV_SHARE).toInt() } + fadeIn(navFadeIn)
    val pushOut: ExitTransition =
        slideOutHorizontally(navOffset) { -(it * NAV_SHARE).toInt() } + fadeOut(navFadeOut)
    val popIn: EnterTransition =
        slideInHorizontally(navOffset) { -(it * NAV_SHARE).toInt() } + fadeIn(navFadeIn)
    val popOut: ExitTransition =
        slideOutHorizontally(navOffset) { (it * NAV_SHARE).toInt() } + fadeOut(navFadeOut)

    val tabIn: EnterTransition =
        fadeIn(navFadeIn) + scaleIn(tween(NAV_IN_MS), initialScale = 0.97f)
    val tabOut: ExitTransition = fadeOut(navFadeOut)

    val barIn: EnterTransition = slideInVertically(navOffset) { it }
    val barOut: ExitTransition = slideOutVertically(navOffset) { it }

    /** Between launch, login and the app itself. */
    val rootIn: EnterTransition = fadeIn(gentle()) + scaleIn(gentle(), initialScale = 0.96f)
    val rootOut: ExitTransition = fadeOut(fade) + scaleOut(gentle(), targetScale = 1.03f)

    // ── Dialogs ─────────────────────────────────────────────────────────────
    val panel: AnimationSpec<Float> = standard()
    val panelRise: Dp = 48.dp

    /** Quicker than it came: whoever closes something is done with it. */
    val panelOut: AnimationSpec<Float> = tween(durationMillis = 180, easing = EaseOut)
}
