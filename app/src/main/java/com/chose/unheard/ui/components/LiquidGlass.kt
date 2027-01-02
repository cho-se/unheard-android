package com.chose.unheard.ui.components

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.chose.unheard.data.GlassQuality
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardDesignTokens
import kotlin.math.ceil

/**
 * One recording of the screen shared by every glass surface. Nothing is copied: the surfaces replay the
 * same GPU layer, each one cropped to its own bounds and at a fraction of the resolution.
 */
@Stable
class GlassBackdrop(val layer: GraphicsLayer) : NestedScrollConnection {
    private var epoch by mutableIntStateOf(0)

    /** Where the recording was made, so a surface can tell which part of it lies behind. */
    internal var source: LayoutCoordinates? = null

    /** Makes the glass draw again. It is also called from draw blocks, which must not observe [epoch]. */
    fun refresh() = Snapshot.withoutReadObservation { epoch++ }

    fun observe(): Int = epoch

    // Scrolling only moves layers, which does not redraw whatever replays them.
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
        if (consumed != Offset.Zero) refresh()
        return Offset.Zero
    }
}

/** `null` while nothing is worth sampling: another theme, or a device without render effects. */
val LocalGlassBackdrop = staticCompositionLocalOf<GlassBackdrop?> { null }

@Composable
fun rememberGlassBackdrop(): GlassBackdrop? {
    if (!LocalUnheardTokens.current.isGlass || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val layer = rememberGraphicsLayer()
    return remember(layer) { GlassBackdrop(layer) }
}

/** Marks the content that glass surfaces can see. It must fill the window and contain none of them. */
fun Modifier.glassSource(backdrop: GlassBackdrop?): Modifier = if (backdrop == null) {
    this
} else {
    nestedScroll(backdrop).onPlaced { backdrop.source = it }.drawWithContent {
        backdrop.layer.record { this@drawWithContent.drawContent() }
        drawLayer(backdrop.layer)
        backdrop.refresh()
    }
}

/** Still pools of colour behind the glass theme, so its translucent sheets have something to tint. */
fun Modifier.glassAmbient(tokens: UnheardDesignTokens, palette: ShaderPalette): Modifier = drawWithCache {
    fun pool(color: Color, alpha: Float, x: Float, y: Float, r: Float): Brush = Brush.radialGradient(
        listOf(color.copy(alpha = alpha), color.copy(alpha = 0f)),
        center = Offset(size.width * x, size.height * y),
        radius = size.width * r
    )
    val pools = listOf(
        pool(tokens.primaryFill, 0.20f, 0.05f, 0.02f, 1.05f),
        pool(palette.secondary, 0.55f, 1.05f, 0.42f, 0.95f),
        pool(palette.primary, 0.60f, 0.10f, 0.95f, 1.10f),
    )
    onDrawBehind {
        drawRect(tokens.background)
        pools.forEach { drawRect(it) }
    }
}

/**
 * Floating glass surface: blurred and refracted backdrop, tint, and a rim lit from above. It turns
 * opaque as [solidness] goes `0..1`, and then it samples nothing. That is meant for surfaces in motion.
 */
@Composable
fun Modifier.liquidGlass(radius: Dp, solidness: () -> Float = { 0f }): Modifier {
    val tokens = LocalUnheardTokens.current
    val backdrop = LocalGlassBackdrop.current
    val quality = LocalUiSettings.current.glassQuality

    fun DrawScope.finish(solid: Float) {
        val r = radius.toPx().coerceAtMost(size.minDimension / 2f)
        if (solid > 0f) drawRoundRect(tokens.navSurface, cornerRadius = CornerRadius(r), alpha = solid)
        val w = 1.dp.toPx()
        drawRoundRect(
            brush = glassRim(tokens.borderSubtle.copy(alpha = 0.34f), size.height),
            topLeft = Offset(w / 2f, w / 2f),
            size = Size(size.width - w, size.height - w),
            cornerRadius = CornerRadius((r - w / 2f).coerceAtLeast(0f)),
            style = Stroke(w)
        )
    }

    if (backdrop == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return drawBehind { finish(0.97f) }
    }
    val layer = rememberGraphicsLayer()
    val lens = remember(quality) { GlassLens(refracts = quality == GlassQuality.FULL) }
    val self = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return this
        .onPlaced { self[0] = it }
        .drawBehind {
            val solid = solidness().coerceIn(0f, 1f)
            if (solid < 1f) {
                backdrop.observe()
                val from = backdrop.source?.takeIf { it.isAttached }
                val own = self[0]?.takeIf { it.isAttached }
                // Measured while drawing, because layers move without placing anything again.
                val origin = if (from != null && own != null) from.localPositionOf(own, Offset.Zero) else Offset.Zero
                with(lens) {
                    drawGlass(backdrop.layer, layer, origin, radius.toPx(), tokens.navSurface)
                }
            }
            finish(solid)
        }
}

@RequiresApi(Build.VERSION_CODES.S)
private class GlassLens(refracts: Boolean) {
    // Created here so that a driver that rejects the shader only loses the refraction.
    private val shader: RuntimeShader? =
        if (refracts && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(GLASS_LENS_SRC) }.getOrNull()
        } else {
            null
        }

    /** Fraction of the real resolution. What is behind is blurred, so the missing pixels do not show. */
    private val resolution = if (shader != null) 0.5f else 0.25f
    private val shape = Path()
    private var effect: RenderEffect? = null
    private var effectSize = Size.Unspecified
    private var effectRadius = -1f

    fun DrawScope.drawGlass(source: GraphicsLayer, layer: GraphicsLayer, origin: Offset, radius: Float, tint: Color) {
        if (size.minDimension < 1f) return
        val r = radius.coerceAtMost(size.minDimension / 2f)
        // The layer is larger than the glass, or the blur would smear the edges inwards.
        val pad = 18.dp.toPx()
        if (effect == null || effectSize != size || effectRadius != r) {
            effect = buildEffect(size, r, pad, density)
            effectSize = size
            effectRadius = r
            shape.rewind()
            shape.addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
        }
        layer.renderEffect = effect
        layer.record(
            size = IntSize(
                ceil((size.width + pad * 2f) * resolution).toInt(),
                ceil((size.height + pad * 2f) * resolution).toInt()
            )
        ) {
            scale(resolution, resolution, Offset.Zero) {
                translate(pad - origin.x, pad - origin.y) { drawLayer(source) }
            }
        }
        clipPath(shape) {
            translate(-pad, -pad) {
                scale(1f / resolution, 1f / resolution, Offset.Zero) { drawLayer(layer) }
            }
            // Text on the glass has to stay readable over a white cover.
            drawRect(tint, alpha = if (shader != null) 0.42f else 0.58f)
        }
    }

    private fun buildEffect(glass: Size, radius: Float, pad: Float, density: Float): RenderEffect {
        val blur = (if (shader != null) 5f else 14f) * density * resolution
        val blurred = AndroidRenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP)
        if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shader.setFloatUniform("uSize", glass.width * resolution, glass.height * resolution)
            shader.setFloatUniform("uPad", pad * resolution)
            shader.setFloatUniform("uRadius", radius * resolution)
            shader.setFloatUniform("uBevel", 20f * density * resolution)
            shader.setFloatUniform("uLens", 30f * density * resolution)
            return AndroidRenderEffect.createChainEffect(
                AndroidRenderEffect.createRuntimeShaderEffect(shader, "content"),
                blurred
            ).asComposeRenderEffect()
        }
        val vivid = ColorMatrix().apply { setSaturation(1.5f) }
        return AndroidRenderEffect.createColorFilterEffect(ColorMatrixColorFilter(vivid), blurred)
            .asComposeRenderEffect()
    }
}

/**
 * Convex slab: flat in the middle and curved along the rim, where it bends the light towards the centre,
 * a little more for red than for blue. It also lifts saturation and holds back highlights.
 */
private const val GLASS_LENS_SRC = """
uniform shader content;
uniform float2 uSize;
uniform float uPad;
uniform float uRadius;
uniform float uBevel;
uniform float uLens;

float slab(float2 p, float2 b, float r) {
    float2 q = abs(p) - b + float2(r, r);
    return length(max(q, float2(0.0, 0.0))) + min(max(q.x, q.y), 0.0) - r;
}

half4 main(float2 xy) {
    float2 b = uSize * 0.5;
    float2 p = xy - float2(uPad, uPad) - b;
    float d = slab(p, b, uRadius);
    float edge = clamp(1.0 + d / uBevel, 0.0, 1.0);
    float bend = 1.0 - sqrt(max(0.0, 1.0 - edge * edge));
    float2 n = float2(
        slab(p + float2(1.0, 0.0), b, uRadius) - slab(p - float2(1.0, 0.0), b, uRadius),
        slab(p + float2(0.0, 1.0), b, uRadius) - slab(p - float2(0.0, 1.0), b, uRadius)
    );
    n = n / max(length(n), 0.001);
    float2 shift = n * (-bend * uLens);

    float red = float(content.eval(xy + shift * 1.14).r);
    float green = float(content.eval(xy + shift).g);
    float blue = float(content.eval(xy + shift * 0.86).b);
    float3 c = float3(red, green, blue);

    float luma = dot(c, float3(0.299, 0.587, 0.114));
    c = clamp(mix(float3(luma, luma, luma), c, 1.45), 0.0, 1.0);
    c = c * (min(luma, 0.55 + (luma - 0.55) * 0.35) / max(luma, 0.001));

    float lit = max(0.0, dot(n, float2(-0.45, -0.89)));
    float glow = edge * edge * edge * (0.05 + 0.24 * lit);
    return half4(half3(clamp(c + float3(glow, glow, glow), 0.0, 1.0)), 1.0);
}
"""
