package com.chose.unheard.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Size
import com.chose.unheard.data.AppThemeStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

@Immutable
data class ShaderPalette(
    val primary: Color,
    val secondary: Color,
    val deepBase: Color,
    /** Light tint of the cover's strongest hue. Always light enough to carry dark text or icons. */
    val accent: Color = lerp(primary, Color.White, 0.80f),
) {
    companion object {
        val DefaultMonochrome = ShaderPalette(
            primary = Color(0xFF2B2C35),
            secondary = Color(0xFF1D1F27),
            deepBase = Color(0xFF070709),
        )
        private val DefaultWarm = ShaderPalette(
            primary = Color(0xFF5A3F29),
            secondary = Color(0xFF33291F),
            deepBase = Color(0xFF12100E),
            accent = Color(0xFFFFDDB8),
        )

        private val DefaultGlass = ShaderPalette(
            primary = Color(0xFF2F5E8C),
            secondary = Color(0xFF6A4BA3),
            deepBase = Color(0xFF070A12),
            accent = Color(0xFFBFDCFF),
        )

        fun defaultFor(style: AppThemeStyle): ShaderPalette =
            when (style) {
                AppThemeStyle.EXPRESIVO -> DefaultWarm
                AppThemeStyle.SIMPLE -> DefaultMonochrome
                AppThemeStyle.LIQUID_GLASS -> DefaultGlass
            }
    }
}

private const val HUE_BINS = 24

/**
 * Strongest hue of the cover, normalised to one lightness. Votes are weighted by saturation, so a small
 * vivid logo beats a large grey background. `null` when the cover has no real colour.
 */
private fun vividAccent(pixels: IntArray): Color? {
    val weight = FloatArray(HUE_BINS)
    val hueSum = FloatArray(HUE_BINS)
    val satSum = FloatArray(HUE_BINS)
    val hsv = FloatArray(3)
    for (px in pixels) {
        android.graphics.Color.colorToHSV(px, hsv)
        if (hsv[2] < 0.15f) continue
        val w = hsv[1] * hsv[1] * hsv[2]
        val bin = (hsv[0] / 360f * HUE_BINS).toInt().coerceIn(0, HUE_BINS - 1)
        weight[bin] += w
        hueSum[bin] += hsv[0] * w
        satSum[bin] += hsv[1] * w
    }
    val best = weight.indices.maxByOrNull { weight[it] } ?: return null
    if (weight[best] < pixels.size * 0.008f) return null
    val hue = (hueSum[best] / weight[best]).coerceIn(0f, 360f)
    val saturation = (0.35f + 0.6f * satSum[best] / weight[best]).coerceIn(0.45f, 0.90f)
    return Color.hsl(hue, saturation, 0.78f)
}

/**
 * Ultra-fast dominant color extractor from album cover thumbnail (downsampled 20x20, zero Palette AAR bloat).
 * `null` when the cover cannot be loaded, so callers can keep the theme's own palette.
 */
suspend fun extractPaletteFromArtworkUrl(
    context: Context,
    artworkUrl: String?,
): ShaderPalette? = withContext(Dispatchers.IO) {
    if (artworkUrl.isNullOrBlank()) return@withContext null
    try {
        val req = ImageRequest.Builder(context)
            .data(artworkUrl)
            .size(Size(64, 64))
            .allowHardware(false)
            .build()
        val drawable = context.imageLoader.execute(req).drawable as? BitmapDrawable
            ?: return@withContext null
        extractPaletteFromBitmap(drawable.bitmap)
    } catch (_: Throwable) {
        null
    }
}

fun extractPaletteFromBitmap(bitmap: Bitmap): ShaderPalette {
    val scaled = Bitmap.createScaledBitmap(bitmap, 20, 20, true)
    var rWarm = 0L
    var gWarm = 0L
    var bWarm = 0L
    var countWarm = 0L

    var rCool = 0L
    var gCool = 0L
    var bCool = 0L
    var countCool = 0L

    val pixels = IntArray(400)
    scaled.getPixels(pixels, 0, 20, 0, 0, 20, 20)

    for (idx in pixels.indices) {
        val px = pixels[idx]
        val r = (px shr 16) and 0xFF
        val g = (px shr 8) and 0xFF
        val b = px and 0xFF
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val luma = (r * 299 + g * 587 + b * 114) / 1000
        if (luma < 18 || luma > 242) continue

        val weight = ((maxC - minC) + 24).toLong()
        if (idx < 200) {
            rWarm += r * weight
            gWarm += g * weight
            bWarm += b * weight
            countWarm += weight
        } else {
            rCool += r * weight
            gCool += g * weight
            bCool += b * weight
            countCool += weight
        }
    }

    if (countWarm == 0L && countCool == 0L) {
        return ShaderPalette.DefaultMonochrome
    }

    fun clampComfortable(r: Long, g: Long, b: Long, total: Long, scale: Float): Color {
        if (total <= 0L) return Color(0xFF25262E)
        val rf = ((r.toFloat() / total) / 255f * scale).coerceIn(0.05f, 0.52f)
        val gf = ((g.toFloat() / total) / 255f * scale).coerceIn(0.05f, 0.50f)
        val bf = ((b.toFloat() / total) / 255f * scale).coerceIn(0.06f, 0.55f)
        return Color(rf, gf, bf, 1f)
    }

    val c1 = clampComfortable(rWarm, gWarm, bWarm, countWarm, 0.72f)
    val c2 = if (countCool > 0L) {
        clampComfortable(rCool, gCool, bCool, countCool, 0.62f)
    } else {
        c1.copy(red = c1.red * 0.7f, green = c1.green * 0.7f, blue = c1.blue * 0.75f)
    }
    val base = Color(
        red = (c1.red * 0.16f).coerceIn(0.02f, 0.09f),
        green = (c1.green * 0.16f).coerceIn(0.02f, 0.09f),
        blue = (c1.blue * 0.18f).coerceIn(0.025f, 0.11f),
        alpha = 1f
    )
    val palette = ShaderPalette(primary = c1, secondary = c2, deepBase = base)
    return vividAccent(pixels)?.let { palette.copy(accent = it) } ?: palette
}
