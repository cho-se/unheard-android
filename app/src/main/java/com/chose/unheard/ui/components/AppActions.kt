package com.chose.unheard.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chose.unheard.core.Track

/** What can be done with a song from any row, card or player, without threading it through every screen. */
@Immutable
class AppActions(
    val openMenu: (Track) -> Unit = {},
    val openArtist: (Track) -> Unit = {},
    val addToPlaylist: (Track) -> Unit = {},
)

val LocalAppActions = staticCompositionLocalOf { AppActions() }

@Composable
fun MoreGlyph(color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        for (i in 0 until 3) drawCircle(color, w * 0.085f, Offset(w * (0.2f + i * 0.3f), w * 0.5f))
    }
}

@Composable
fun PlusGlyph(color: Color, size: Dp = 22.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val stroke = 2.dp.toPx()
        drawLine(color, Offset(w * 0.5f, w * 0.18f), Offset(w * 0.5f, w * 0.82f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.18f, w * 0.5f), Offset(w * 0.82f, w * 0.5f), stroke, StrokeCap.Round)
    }
}

/** Text lines of uneven length. */
@Composable
fun LyricsGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val stroke = 2.dp.toPx()
        listOf(0.72f, 0.88f, 0.52f).forEachIndexed { i, end ->
            val y = w * (0.22f + i * 0.28f)
            drawLine(color, Offset(w * 0.14f, y), Offset(w * end, y), stroke, StrokeCap.Round)
        }
    }
}

/** A list whose first line is being played. */
@Composable
fun QueueGlyph(color: Color, size: Dp = 20.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val stroke = 2.dp.toPx()
        drawCircle(color, w * 0.10f, Offset(w * 0.20f, w * 0.22f))
        drawLine(color, Offset(w * 0.44f, w * 0.22f), Offset(w * 0.88f, w * 0.22f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.12f, w * 0.52f), Offset(w * 0.88f, w * 0.52f), stroke, StrokeCap.Round)
        drawLine(color, Offset(w * 0.12f, w * 0.80f), Offset(w * 0.64f, w * 0.80f), stroke, StrokeCap.Round)
    }
}
