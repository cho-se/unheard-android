package com.chose.unheard.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.segment
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.delay

private const val BLUR_STEPS = 4

/**
 * Blur in a few cached steps instead of a new radius per frame, so a whole gesture costs the GPU a
 * handful of blur passes. Devices below Android 12 ignore render effects and only see the fade.
 */
@Stable
class FocusBlur(maxRadiusPx: Float, edge: TileMode, enabled: Boolean) {
    private val steps: List<RenderEffect?> = List(BLUR_STEPS + 1) { i ->
        if (i == 0 || !enabled) null else (maxRadiusPx * i / BLUR_STEPS).let { BlurEffect(it, it, edge) }
    }

    fun at(amount: Float): RenderEffect? = steps[(amount.coerceIn(0f, 1f) * BLUR_STEPS).roundToInt()]
}

@Composable
fun rememberFocusBlur(maxRadius: Dp, edge: TileMode): FocusBlur {
    val density = LocalDensity.current
    val enabled = LocalUiSettings.current.blur
    return remember(density, maxRadius, edge, enabled) {
        FocusBlur(with(density) { maxRadius.toPx() }, edge, enabled)
    }
}

fun heartPath(w: Float, h: Float): Path = Path().apply {
    moveTo(w * 0.50f, h * 0.86f)
    cubicTo(w * 0.12f, h * 0.60f, w * 0.08f, h * 0.26f, w * 0.30f, h * 0.18f)
    cubicTo(w * 0.42f, h * 0.14f, w * 0.50f, h * 0.24f, w * 0.50f, h * 0.30f)
    cubicTo(w * 0.50f, h * 0.24f, w * 0.58f, h * 0.14f, w * 0.70f, h * 0.18f)
    cubicTo(w * 0.92f, h * 0.26f, w * 0.88f, h * 0.60f, w * 0.50f, h * 0.86f)
    close()
}

private const val SPARKS = 8

/** Heart that pops at [at], throws a ring of small hearts and floats away. [t] runs `0..1`; `1` is idle. */
fun DrawScope.drawHeartBurst(t: Float, at: Offset, color: Color) {
    if (t >= 1f) return
    val side = 112.dp.toPx()
    val heart = heartPath(side, side)
    val pop = segment(t, 0f, 0.38f)
    // Back-out curve: overshoots to about 1.1 and settles at 1.
    val k = pop - 1f
    val popScale = 1f + 2.7f * k * k * k + 1.7f * k * k
    val leave = segment(t, 0.62f, 1f)
    val rise = leave * 46.dp.toPx()
    val alpha = 1f - leave

    val spread = UnheardMotion.Editorial.transform(segment(t, 0.08f, 0.85f))
    val sparkAlpha = (1f - segment(t, 0.40f, 0.85f)) * segment(t, 0.08f, 0.16f)
    if (sparkAlpha > 0f) {
        for (i in 0 until SPARKS) {
            val angle = (2.0 * PI * i / SPARKS).toFloat() + 0.3f
            val reach = (if (i % 2 == 0) 104.dp else 78.dp).toPx() * spread
            val sparkScale = (if (i % 2 == 0) 0.20f else 0.13f) * (1f - 0.4f * spread)
            withTransform({
                translate(at.x + cos(angle) * reach - side / 2f, at.y + sin(angle) * reach - side / 2f)
                scale(sparkScale, sparkScale, Offset(side / 2f, side / 2f))
            }) { drawPath(heart, color, alpha = sparkAlpha) }
        }
    }

    withTransform({
        translate(at.x - side / 2f, at.y - side / 2f - rise)
        rotate(lerpFloat(-16f, 0f, pop) + leave * 8f, Offset(side / 2f, side / 2f))
        val s = (popScale + leave * 0.15f).coerceAtLeast(0.01f)
        scale(s, s, Offset(side / 2f, side / 2f))
    }) {
        // The dark copy keeps the heart readable over a cover of the same colour.
        withTransform({ scale(1.10f, 1.10f, Offset(side / 2f, side / 2f)) }) {
            drawPath(heart, Color.Black, alpha = 0.30f * alpha)
        }
        drawPath(heart, color, alpha = alpha)
    }
}

/**
 * Entrance for content that shows up in a list: it rises while coming into focus, once per [key].
 * It waits to be placed, because lazy lists compose items ahead of time while they are off screen.
 * [blurred] can be turned off for children of something that is already blurring as a whole.
 */
@Composable
fun Modifier.focusIn(key: Any, seen: MutableSet<Any>, order: Int = 0, blurred: Boolean = true): Modifier {
    val fresh = remember(key) { key !in seen }
    if (!fresh) return this
    val style = LocalUnheardTokens.current.style
    val blur = rememberFocusBlur(maxRadius = 9.dp, edge = TileMode.Decal)
    val withBlur = remember(key) { blurred }
    val focus = remember(key) { Animatable(0f) }
    var placed by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key, placed) {
        if (!placed) return@LaunchedEffect
        delay(order * 45L)
        focus.animateTo(1f, UnheardMotion.expand(style))
    }
    return this
        .onPlaced {
            placed = true
            seen.add(key)
        }
        .graphicsLayer {
            val t = focus.value
            val s = lerpFloat(0.92f, 1f, t)
            alpha = segment(t, 0f, 0.6f)
            scaleX = s
            scaleY = s
            translationY = (1f - t) * 20.dp.toPx()
            renderEffect = if (withBlur) blur.at(1f - t) else null
        }
}
