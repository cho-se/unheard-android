package com.chose.unheard.ui.theme

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import android.os.SystemClock
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.MotionLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

private const val SHEET_THRESHOLD = 0.0004f

/**
 * Single source of motion tokens for every theme.
 * - SIMPLE: fast editorial curve, never bounces.
 * - EXPRESIVO and LIQUID_GLASS: real springs, one for spatial expansion and a livelier one for
 *   micro-interactions. Glass settles a little slower, as a heavier material would.
 */
object UnheardMotion {
    val Editorial = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** Leaves rest gently and lands gently. For changes that take over the whole screen. */
    private val Emphasized = CubicBezierEasing(0.32f, 0f, 0.12f, 1f)

    /** Chosen in Settings. A change recomposes the whole app, so specs built later see the new value. */
    var level: MotionLevel = MotionLevel.FULL

    private fun millis(base: Int): Int = when (level) {
        MotionLevel.FULL -> base
        MotionLevel.FAST -> base * 3 / 5
        MotionLevel.MINIMAL -> base.coerceAtMost(90)
    }

    private fun <T> springy(damping: Float, stiffness: Float, threshold: T?): FiniteAnimationSpec<T> = when (level) {
        MotionLevel.FULL -> spring(damping, stiffness, threshold)
        MotionLevel.FAST -> spring(0.85f, stiffness * 2.2f, threshold)
        MotionLevel.MINIMAL -> tween(90, easing = Editorial)
    }

    /** Large movement: sheets, covers, page slides, size changes. */
    fun <T> expand(style: AppThemeStyle, threshold: T? = null): FiniteAnimationSpec<T> = when (style) {
        AppThemeStyle.EXPRESIVO -> springy(0.72f, 380f, threshold)
        AppThemeStyle.LIQUID_GLASS -> springy(0.78f, 320f, threshold)
        AppThemeStyle.SIMPLE -> tween(millis(250), easing = Editorial)
    }

    /** Small movement: presses, indicators, icon and shape morphs. */
    fun <T> micro(style: AppThemeStyle, threshold: T? = null): FiniteAnimationSpec<T> = when (style) {
        AppThemeStyle.EXPRESIVO, AppThemeStyle.LIQUID_GLASS -> springy(0.62f, 520f, threshold)
        AppThemeStyle.SIMPLE -> tween(millis(200), easing = Editorial)
    }

    /** Colour and opacity never overshoot, in either theme. */
    fun <T> fade(durationMs: Int = 220): FiniteAnimationSpec<T> = tween(millis(durationMs), easing = Editorial)

    fun emphasized(durationMs: Int): FiniteAnimationSpec<Float> = tween(millis(durationMs), easing = Emphasized)

    /** Stiffness of the closing player, also needed to work out how fast it may be thrown. */
    val sheetCloseStiffness: Float get() = if (level == MotionLevel.FULL) 210f else 520f

    /**
     * Player sheet. Always a spring, so it takes over from the finger at its own speed. Only opening may
     * overshoot: past the docked end there is nowhere to go, and a bounce would be cut off as a hard stop.
     * The threshold is a fraction of a pixel, because the default one jumps the last 1% of the screen.
     */
    fun sheet(style: AppThemeStyle, open: Boolean): AnimationSpec<Float> = when {
        level == MotionLevel.MINIMAL -> tween(90, easing = Editorial)
        !open -> spring(1f, sheetCloseStiffness, SHEET_THRESHOLD)
        style == AppThemeStyle.SIMPLE -> spring(1f, if (level == MotionLevel.FULL) 300f else 620f, SHEET_THRESHOLD)
        else -> spring(0.84f, if (level == MotionLevel.FULL) 280f else 620f, SHEET_THRESHOLD)
    }

    fun pressedScale(style: AppThemeStyle): Float = when (style) {
        AppThemeStyle.EXPRESIVO, AppThemeStyle.LIQUID_GLASS -> 0.94f
        AppThemeStyle.SIMPLE -> 0.97f
    }

    fun enter(style: AppThemeStyle, forward: Boolean): EnterTransition {
        val dir = if (forward) 1 else -1
        val slide = slideInHorizontally(expand(style, IntOffset.VisibilityThreshold)) { (it * 0.20f * dir).toInt() } +
            fadeIn(fade(220))
        return if (style != AppThemeStyle.SIMPLE) slide + scaleIn(expand(style), initialScale = 0.95f) else slide
    }

    fun exit(style: AppThemeStyle, forward: Boolean): ExitTransition {
        val dir = if (forward) -1 else 1
        return slideOutHorizontally(expand(style, IntOffset.VisibilityThreshold)) { (it * 0.14f * dir).toInt() } +
            fadeOut(fade(140))
    }

    fun directional(style: AppThemeStyle, forward: Boolean): ContentTransform =
        ContentTransform(enter(style, forward), exit(style, forward), sizeTransform = SizeTransform(clip = false))

    /** Song title rolling like a counter. It snaps to its new height so the cover is not remeasured. */
    fun titleRoll(style: AppThemeStyle, forward: Boolean): ContentTransform {
        val dir = if (forward) 1 else -1
        return ContentTransform(
            slideInVertically(expand(style, IntOffset.VisibilityThreshold)) { it * dir / 2 } + fadeIn(fade(260)),
            slideOutVertically(fade(200)) { -it * dir / 2 } + fadeOut(fade(140)),
            sizeTransform = null
        )
    }

    /** Leaving onboarding is an arrival, not one more step sideways. */
    fun shellEnter(style: AppThemeStyle): EnterTransition =
        fadeIn(fade(250)) + scaleIn(expand(style), initialScale = 0.96f)

    fun shellExit(): ExitTransition = fadeOut(fade(200)) + scaleOut(fade(200), targetScale = 1.03f)
}

fun lerpFloat(start: Float, stop: Float, fraction: Float): Float = start + (stop - start) * fraction

/** Maps [value] inside `from..to` onto `0..1`, clamped. Used to stagger choreography off one progress. */
fun segment(value: Float, from: Float, to: Float): Float = ((value - from) / (to - from)).coerceIn(0f, 1f)

/** Tactile press response applied on the RenderNode only: no relayout, no redraw of the content. */
fun Modifier.themedInteractivePress(
    style: AppThemeStyle,
    interactionSource: InteractionSource,
    enabled: Boolean = true,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val progress = animateFloatAsState(
        targetValue = if (pressed && enabled) 1f else 0f,
        animationSpec = UnheardMotion.micro(style),
        label = "press"
    )
    graphicsLayer {
        val s = lerpFloat(1f, UnheardMotion.pressedScale(style), progress.value)
        scaleX = s
        scaleY = s
    }
}

// Every frequency multiplied by this clock has at most two decimals, so wrapping at 200π is seamless.
private const val CLOCK_WRAP = 628.31854f

/**
 * Seconds clock that only requests frames while [running] and the app is visible.
 * Read the result inside draw or graphicsLayer blocks, never in composition.
 */
@Composable
fun rememberFrameClock(speed: Float = 1f, running: () -> Boolean): FloatState {
    val owner = LocalLifecycleOwner.current
    val clock = remember { mutableFloatStateOf(0f) }
    val isRunning by rememberUpdatedState(running)
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow { isRunning() }.collectLatest { on ->
                var last = 0L
                while (on) {
                    withFrameNanos { now ->
                        if (last != 0L) {
                            val dt = (now - last).coerceAtMost(64_000_000L) / 1_000_000_000f
                            clock.floatValue = (clock.floatValue + dt * speed) % CLOCK_WRAP
                        }
                        last = now
                    }
                }
            }
        }
    }
    return clock
}

/** `elapsedRealtime` sampled four times a second while [running]: enough for progress bars and clocks. */
@Composable
fun rememberElapsedTick(running: () -> Boolean): LongState {
    val owner = LocalLifecycleOwner.current
    val tick = remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val isRunning by rememberUpdatedState(running)
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            snapshotFlow { isRunning() }.collectLatest { on ->
                while (on) {
                    tick.longValue = SystemClock.elapsedRealtime()
                    delay(250L)
                }
            }
        }
    }
    return tick
}
