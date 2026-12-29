package com.chose.unheard.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.chose.unheard.core.BrowseDetails
import com.chose.unheard.core.MediaCollectionItem
import com.chose.unheard.core.MediaItemKind
import com.chose.unheard.core.Track
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.themedInteractivePress

fun formatMillisToClock(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}

@Composable
fun TrackRowItem(
    track: Track,
    isActiveTrack: Boolean,
    isFavorite: Boolean,
    onPlayClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val interactionSource = remember { MutableInteractionSource() }
    val thumbShape = RoundedCornerShape(
        when (tokens.style) {
            AppThemeStyle.EXPRESIVO -> 12.dp
            AppThemeStyle.SIMPLE -> 8.dp
            AppThemeStyle.BRUTALISTA -> 0.dp
        }
    )

    val rowShape = RoundedCornerShape(
        when (tokens.style) {
            AppThemeStyle.EXPRESIVO -> 16.dp
            AppThemeStyle.SIMPLE -> 12.dp
            AppThemeStyle.BRUTALISTA -> 0.dp
        }
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .themedInteractivePress(tokens.style, interactionSource, brutalOffset = 3.dp)
            .clip(rowShape)
            .background(
                when {
                    isActiveTrack && tokens.style == AppThemeStyle.EXPRESIVO -> Color(0xFF232329)
                    isActiveTrack && tokens.style == AppThemeStyle.SIMPLE -> Color(0xFF111113)
                    isActiveTrack && isBrutal -> Color(0xFF18181B)
                    else -> Color.Transparent
                },
                rowShape
            )
            .let { mod ->
                if (isActiveTrack) {
                    mod.border(
                        BorderStroke(if (isBrutal) 2.dp else 1.dp, tokens.borderStrong),
                        rowShape
                    )
                } else {
                    mod
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onPlayClick
            )
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(thumbShape)
                .background(Color(0xFF1A1A1E), thumbShape)
                .let { mod ->
                    if (isBrutal) mod.border(BorderStroke(1.6.dp, Color.White), thumbShape) else mod
                }
        ) {
            AsyncImage(
                model = track.bestThumbnailUrl(highRes = false),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.title,
                    color = tokens.textPrimary,
                    fontFamily = if (isBrutal) tokens.headingFont else tokens.bodyFont,
                    fontWeight = if (isActiveTrack) FontWeight.Bold else FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.isExplicit) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .border(BorderStroke(1.dp, tokens.textMuted))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = "E",
                            color = tokens.textMuted,
                            fontFamily = tokens.monoFont,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            val metaLine = buildString {
                append(track.artist)
                if (track.durationText.isNotBlank()) {
                    append(" · ")
                    append(track.durationText)
                }
            }
            Text(
                text = metaLine,
                color = tokens.textSecondary,
                fontFamily = tokens.bodyFont,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(8.dp))

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggleFavorite)
        ) {
            HeartGlyph(
                filled = isFavorite,
                color = if (isFavorite) Color.White else tokens.textMuted,
                size = 18.dp
            )
        }
    }
}

@Composable
fun CollectionCardItem(
    item: MediaCollectionItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val interactionSource = remember { MutableInteractionSource() }
    val isArtist = item.kind == MediaItemKind.Artist

    val artShape = when {
        isBrutal -> RoundedCornerShape(0.dp)
        isArtist -> CircleShape
        tokens.style == AppThemeStyle.EXPRESIVO -> RoundedCornerShape(20.dp)
        else -> RoundedCornerShape(12.dp)
    }

    val thumbUrl = item.thumbnails.maxByOrNull { it.width }?.url
        ?: item.thumbnails.lastOrNull()?.url.orEmpty()

    Column(
        modifier = modifier
            .width(136.dp)
            .themedInteractivePress(tokens.style, interactionSource, brutalOffset = 4.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .padding(end = if (isBrutal) 4.dp else 0.dp, bottom = if (isBrutal) 4.dp else 0.dp)
                .brutalistHardShadow(enabled = isBrutal, shadowColor = Color.White, offset = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(132.dp)
                    .clip(artShape)
                    .background(Color(0xFF1A1A1E), artShape)
                    .border(
                        BorderStroke(
                            width = if (isBrutal) 2.dp else 1.dp,
                            color = if (isBrutal) Color.White else tokens.borderSubtle
                        ),
                        artShape
                    )
            ) {
                AsyncImage(
                    model = thumbUrl,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        Text(
            text = tokens.formatHeading(item.title),
            color = tokens.textPrimary,
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

        if (item.subtitle.isNotBlank()) {
            Text(
                text = item.subtitle,
                color = tokens.textMuted,
                fontFamily = tokens.bodyFont,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun BrowseDetailsContent(
    isLoading: Boolean,
    details: BrowseDetails?,
    activeTrackId: String?,
    favoriteIds: Set<String>,
    onBack: () -> Unit,
    onPlayAll: (List<Track>, Boolean) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    bottomContentPadding: Dp,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA

    if (isLoading) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            ThemedBackButton(onClick = onBack)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.2.dp)
            }
        }
        return
    }

    val data = details ?: return
    val coverUrl = data.thumbnails.maxByOrNull { it.width }?.url
        ?: data.tracks.firstOrNull()?.bestThumbnailUrl(highRes = true).orEmpty()

    LazyColumn(
        contentPadding = PaddingValues(
            start = 18.dp,
            end = 18.dp,
            top = 14.dp,
            bottom = bottomContentPadding + 24.dp
        ),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            ThemedBackButton(onClick = onBack)
            Spacer(Modifier.height(18.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                val artShape = RoundedCornerShape(
                    if (isBrutal) 0.dp else if (tokens.style == AppThemeStyle.EXPRESIVO) 22.dp else 14.dp
                )
                Box(
                    modifier = Modifier
                        .padding(end = if (isBrutal) 4.dp else 0.dp, bottom = if (isBrutal) 4.dp else 0.dp)
                        .brutalistHardShadow(enabled = isBrutal, shadowColor = Color.White, offset = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(116.dp)
                            .clip(artShape)
                            .background(Color(0xFF1A1A1E), artShape)
                            .border(
                                BorderStroke(if (isBrutal) 2.2.dp else 1.dp, if (isBrutal) Color.White else tokens.borderSubtle),
                                artShape
                            )
                    ) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = data.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Spacer(Modifier.width(16.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tokens.formatHeading(data.title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = tokens.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (data.subtitle.isNotBlank()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = data.subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (data.tracks.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ThemedActionPillButton(
                        text = strings.playAllBtn,
                        showArrowUpRight = false,
                        onClick = { onPlayAll(data.tracks, false) }
                    )
                    ThemedActionPillButton(
                        text = strings.shuffleBtn,
                        showArrowUpRight = false,
                        onClick = { onPlayAll(data.tracks, true) }
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
        }

        itemsIndexed(
            items = data.tracks,
            key = { index, track -> "${track.videoId}_$index" }
        ) { _, track ->
            TrackRowItem(
                track = track,
                isActiveTrack = track.videoId == activeTrackId,
                isFavorite = track.videoId in favoriteIds,
                onPlayClick = { onPlayTrack(track, data.tracks) },
                onToggleFavorite = { onToggleFavorite(track) },
            )
            Spacer(Modifier.height(4.dp))
        }
    }
}

// ============================================================================
// Crisp Lightweight Vector Playback Icons (0 KB external font/icon pack bloat)
// ============================================================================

@Composable
fun PlayPauseGlyph(isPlaying: Boolean, color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        if (isPlaying) {
            val bar = (w * 0.16f).coerceAtLeast(2.dp.toPx())
            drawLine(color, Offset(w * 0.30f, h * 0.18f), Offset(w * 0.30f, h * 0.82f), strokeWidth = bar, cap = StrokeCap.Round)
            drawLine(color, Offset(w * 0.70f, h * 0.18f), Offset(w * 0.70f, h * 0.82f), strokeWidth = bar, cap = StrokeCap.Round)
        } else {
            val p = Path().apply {
                moveTo(w * 0.24f, h * 0.16f)
                lineTo(w * 0.86f, h * 0.50f)
                lineTo(w * 0.24f, h * 0.84f)
                close()
            }
            drawPath(p, color)
        }
    }
}

@Composable
fun SkipTrackGlyph(isNext: Boolean, color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val bar = 2.1.dp.toPx()
        if (isNext) {
            val p = Path().apply {
                moveTo(w * 0.16f, h * 0.20f)
                lineTo(w * 0.70f, h * 0.50f)
                lineTo(w * 0.16f, h * 0.80f)
                close()
            }
            drawPath(p, color)
            drawLine(color, Offset(w * 0.82f, h * 0.20f), Offset(w * 0.82f, h * 0.80f), strokeWidth = bar, cap = StrokeCap.Round)
        } else {
            drawLine(color, Offset(w * 0.18f, h * 0.20f), Offset(w * 0.18f, h * 0.80f), strokeWidth = bar, cap = StrokeCap.Round)
            val p = Path().apply {
                moveTo(w * 0.84f, h * 0.20f)
                lineTo(w * 0.30f, h * 0.50f)
                lineTo(w * 0.84f, h * 0.80f)
                close()
            }
            drawPath(p, color)
        }
    }
}

@Composable
fun HeartGlyph(filled: Boolean, color: Color, size: Dp = 20.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.50f, h * 0.86f)
            cubicTo(w * 0.12f, h * 0.60f, w * 0.08f, h * 0.26f, w * 0.30f, h * 0.18f)
            cubicTo(w * 0.42f, h * 0.14f, w * 0.50f, h * 0.24f, w * 0.50f, h * 0.30f)
            cubicTo(w * 0.50f, h * 0.24f, w * 0.58f, h * 0.14f, w * 0.70f, h * 0.18f)
            cubicTo(w * 0.92f, h * 0.26f, w * 0.88f, h * 0.60f, w * 0.50f, h * 0.86f)
            close()
        }
        if (filled) {
            drawPath(path, color)
        } else {
            drawPath(
                path,
                color,
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
fun ChevronDownGlyph(color: Color, size: Dp = 22.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val p = Path().apply {
            moveTo(w * 0.18f, h * 0.34f)
            lineTo(w * 0.50f, h * 0.68f)
            lineTo(w * 0.82f, h * 0.34f)
        }
        drawPath(
            p,
            color,
            style = Stroke(width = 2.1.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
fun ShuffleGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = 1.8.dp.toPx()
        drawLine(color, Offset(w * 0.14f, h * 0.28f), Offset(w * 0.84f, h * 0.72f), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.14f, h * 0.72f), Offset(w * 0.84f, h * 0.28f), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.68f, h * 0.20f), Offset(w * 0.86f, h * 0.28f), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.68f, h * 0.80f), Offset(w * 0.86f, h * 0.72f), strokeWidth = s, cap = StrokeCap.Round)
    }
}

@Composable
fun RepeatGlyph(repeatOne: Boolean, color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val s = 1.8.dp.toPx()
        drawLine(color, Offset(w * 0.20f, h * 0.28f), Offset(w * 0.80f, h * 0.28f), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.80f, h * 0.28f), Offset(w * 0.80f, h * 0.50f), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.80f, h * 0.72f), Offset(w * 0.20f, h * 0.72f), strokeWidth = s, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.20f, h * 0.72f), Offset(w * 0.20f, h * 0.50f), strokeWidth = s, cap = StrokeCap.Round)
        if (repeatOne) {
            drawCircle(color, radius = 2.2.dp.toPx(), center = Offset(w * 0.50f, h * 0.50f))
        }
    }
}
