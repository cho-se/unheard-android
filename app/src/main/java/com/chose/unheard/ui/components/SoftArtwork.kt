package com.chose.unheard.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.imageLoader
import coil.request.ImageRequest
import com.chose.unheard.ui.theme.UnheardMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val SOFT_SIDE = 48
private const val SOFT_RADIUS = 4

/**
 * The cover as a wash of colour behind everything. It is blurred once, at 48 pixels, and then only
 * stretched, so it costs the GPU no more than any other picture and works on every Android version.
 */
@Composable
fun SoftArtwork(url: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var soft by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(url) {
        // On failure the previous wash stays, which looks better than a hole.
        soft = withContext(Dispatchers.Default) {
            try {
                val request = ImageRequest.Builder(context).data(url).size(SOFT_SIDE * 2).allowHardware(false).build()
                (context.imageLoader.execute(request).drawable as? BitmapDrawable)?.bitmap?.let(::soften)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        } ?: soft
    }
    Crossfade(soft, modifier, UnheardMotion.fade(700), label = "soft_artwork") { image ->
        if (image == null) {
            Box(Modifier.fillMaxSize())
        } else {
            Image(
                bitmap = image,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                filterQuality = FilterQuality.Medium,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/** Three box blurs in a row are close enough to a Gaussian one. */
private fun soften(source: Bitmap): ImageBitmap {
    val small = Bitmap.createScaledBitmap(source, SOFT_SIDE, SOFT_SIDE, true)
    val from = IntArray(SOFT_SIDE * SOFT_SIDE)
    small.getPixels(from, 0, SOFT_SIDE, 0, 0, SOFT_SIDE, SOFT_SIDE)
    val to = IntArray(from.size)
    repeat(3) {
        boxBlur(from, to, step = 1, line = SOFT_SIDE)
        boxBlur(to, from, step = SOFT_SIDE, line = 1)
    }
    return Bitmap.createBitmap(from, SOFT_SIDE, SOFT_SIDE, Bitmap.Config.ARGB_8888).asImageBitmap()
}

/** Blurs along lines whose pixels are [step] apart, one line every [line] pixels. Edges repeat. */
private fun boxBlur(from: IntArray, to: IntArray, step: Int, line: Int) {
    val window = SOFT_RADIUS * 2 + 1
    for (l in 0 until SOFT_SIDE) {
        for (i in 0 until SOFT_SIDE) {
            var r = 0
            var g = 0
            var b = 0
            for (k in -SOFT_RADIUS..SOFT_RADIUS) {
                val px = from[l * line + (i + k).coerceIn(0, SOFT_SIDE - 1) * step]
                r += (px shr 16) and 0xFF
                g += (px shr 8) and 0xFF
                b += px and 0xFF
            }
            to[l * line + i * step] = (0xFF shl 24) or ((r / window) shl 16) or ((g / window) shl 8) or (b / window)
        }
    }
}
