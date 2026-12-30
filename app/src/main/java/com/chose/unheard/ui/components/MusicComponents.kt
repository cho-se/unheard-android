package com.chose.unheard.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.chose.unheard.core.BrowseDetails
import com.chose.unheard.core.MediaCollectionItem
import com.chose.unheard.core.MediaItemKind
import com.chose.unheard.core.Track
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.themedInteractivePress
import kotlin.math.sin

fun formatMillisToClock(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return "%d:%02d".format(mins, secs)
}

fun artworkMemoryKey(url: String, sizePx: Int): String = "$url@$sizePx"

/**
 * Decodes album/track artwork at the exact pixel dimensions of the target container (`Precision.INEXACT`)
 * instead of full source resolution, eliminating bitmap decode spikes and GC jank on low-RAM SoCs (Unisoc T606).
 */
@Composable
fun SizedArtworkImage(
    url: String,
    targetSize: Dp,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    placeholderKey: String? = null,
    crossfadeMs: Int = 180,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val sizePx = remember(targetSize, density) {
        with(density) { targetSize.roundToPx().coerceAtLeast(64) }
    }
    val request = remember(context, url, sizePx, placeholderKey, crossfadeMs) {
        val key = artworkMemoryKey(url, sizePx)
        ImageRequest.Builder(context)
            .data(url.takeIf { it.isNotBlank() })
            .size(sizePx, sizePx)
            .precision(Precision.INEXACT)
            .memoryCacheKey(key)
            .apply {
                if (!placeholderKey.isNullOrBlank()) {
                    placeholderMemoryCacheKey(placeholderKey)
                }
                if (crossfadeMs > 0 && placeholderKey.isNullOrBlank()) {
                    crossfade(crossfadeMs)
                } else {
                    crossfade(false)
                }
            }
            .build()
    }

    AsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier
    )
}

/**
 * Compact 52dp YouTube-Music-style Quick Pick row designed for 4-row horizontal columns on 720x1612 screens.
 */
@Composable
fun QuickPickCompactRow(
    track: Track,
    isActiveTrack: Boolean,
    isFavorite: Boolean,
    onPlayClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val haptics = LocalHapticFeedback.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val interactionSource = remember { MutableInteractionSource() }

    val thumbShape = RoundedCornerShape(
        when (tokens.style) {
            AppThemeStyle.EXPRESIVO -> 10.dp
            AppThemeStyle.SIMPLE -> 6.dp
            AppThemeStyle.BRUTALISTA -> 0.dp
        }
    )
    val rowShape = RoundedCornerShape(
        when (tokens.style) {
            AppThemeStyle.EXPRESIVO -> 14.dp
            AppThemeStyle.SIMPLE -> 10.dp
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
                    mod.border(BorderStroke(if (isBrutal) 1.8.dp else 1.dp, tokens.borderStrong), rowShape)
                } else {
                    mod
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onPlayClick
            )
            .padding(horizontal = 6.dp, vertical = 5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(thumbShape)
                .background(Color(0xFF18181C), thumbShape)
                .let { mod ->
                    if (isBrutal) mod.border(BorderStroke(1.5.dp, Color.White), thumbShape) else mod
                }
        ) {
            SizedArtworkImage(
                url = track.bestThumbnailUrl(highRes = false),
                targetSize = 52.dp,
                contentDescription = track.title,
                modifier = Modifier.fillMaxSize()
            )
        }

        Spacer(Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                color = tokens.textPrimary,
                fontFamily = if (isBrutal) tokens.headingFont else tokens.bodyFont,
                fontWeight = if (isActiveTrack) FontWeight.Bold else FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = track.artist,
                color = tokens.textSecondary,
                fontFamily = tokens.bodyFont,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(32.dp)
                .clip(CircleShape)
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleFavorite()
                }
        ) {
            HeartGlyph(
                filled = isFavorite,
                color = if (isFavorite) Color.White else tokens.textMuted,
                size = 16.dp
            )
        }
    }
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
    val haptics = LocalHapticFeedback.current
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
                    mod.border(BorderStroke(if (isBrutal) 2.dp else 1.dp, tokens.borderStrong), rowShape)
                } else {
                    mod
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onPlayClick
            )
            .padding(horizontal = 10.dp, vertical = 7.dp)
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
            SizedArtworkImage(
                url = track.bestThumbnailUrl(highRes = false),
                targetSize = 50.dp,
                contentDescription = track.title,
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
                .size(34.dp)
                .clip(CircleShape)
                .clickable {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleFavorite()
                }
        ) {
            HeartGlyph(
                filled = isFavorite,
                color = if (isFavorite) Color.White else tokens.textMuted,
                size = 17.dp
            )
        }
    }
}

/**
 * Uniform 142dp 1:1 square shelf card (circular for Artists) with fixed 2-line caption height
 * so horizontal LazyRows never clip or leave ragged gaps.
 */
@Composable
fun CollectionCardItem(
    item: MediaCollectionItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val interactionSource = remember { MutableInteractionSource() }
    val isArtist = item.kind == MediaItemKind.ARTIST

    val artShape = when {
        isBrutal -> RoundedCornerShape(0.dp)
        isArtist -> CircleShape
        tokens.style == AppThemeStyle.EXPRESIVO -> RoundedCornerShape(18.dp)
        else -> RoundedCornerShape(12.dp)
    }

    val thumbUrl = item.thumbnails
        .sortedBy { it.width }
        .firstOrNull { it.width >= 260u }?.url
        ?: item.thumbnails.maxByOrNull { it.width }?.url
        ?: item.thumbnails.lastOrNull()?.url.orEmpty()

    val cardWidth = 142.dp

    Column(
        horizontalAlignment = if (isArtist && !isBrutal) Alignment.CenterHorizontally else Alignment.Start,
        modifier = modifier
            .width(cardWidth)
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
                    .size(if (isBrutal) 138.dp else cardWidth)
                    .clip(artShape)
                    .background(Color(0xFF19191D), artShape)
                    .border(
                        BorderStroke(
                            width = if (isBrutal) 2.dp else 1.dp,
                            color = if (isBrutal) Color.White else tokens.borderSubtle
                        ),
                        artShape
                    )
            ) {
                SizedArtworkImage(
                    url = thumbUrl,
                    targetSize = cardWidth,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        Spacer(Modifier.height(7.dp))

        // Uniform 38dp 2-line caption block so every shelf item aligns cleanly
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
        ) {
            Text(
                text = tokens.formatHeading(item.title),
                color = tokens.textPrimary,
                fontFamily = tokens.headingFont,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                maxLines = if (item.subtitle.isBlank()) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (item.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    color = tokens.textMuted,
                    fontFamily = tokens.bodyFont,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Lightweight GPU-only shimmer skeleton for initial Home load (modifies only graphicsLayer alpha, zero relayout).
 */
@Composable
fun HomeSkeletonLoader(modifier: Modifier = Modifier) {
    val tokens = LocalUnheardTokens.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    var clock by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var last = 0L
            while (true) {
                withFrameNanos { now ->
                    if (last != 0L) {
                        clock = (clock + ((now - last).coerceAtMost(64_000_000L)) / 1_000_000_000f) % 60f
                    }
                    last = now
                }
            }
        }
    }

    val tileShape = RoundedCornerShape(
        when (tokens.style) {
            AppThemeStyle.EXPRESIVO -> 14.dp
            AppThemeStyle.SIMPLE -> 10.dp
            AppThemeStyle.BRUTALISTA -> 0.dp
        }
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(140.dp)
                .height(18.dp)
                .graphicsLayer { alpha = 0.35f + 0.20f * sin(clock * 3.4f) }
                .clip(tileShape)
                .background(Color(0xFF28282F))
        )
        Spacer(Modifier.height(12.dp))

        repeat(4) { idx ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 5.dp)
                    .graphicsLayer {
                        alpha = 0.30f + 0.22f * sin(clock * 3.4f - idx * 0.45f)
                    }
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(tileShape)
                        .background(Color(0xFF232329))
                        .let { m -> if (isBrutal) m.border(BorderStroke(1.5.dp, Color(0xFF484850))) else m }
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(14.dp)
                            .clip(tileShape)
                            .background(Color(0xFF26262D))
                    )
                    Spacer(Modifier.height(6.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.42f)
                            .height(11.dp)
                            .clip(tileShape)
                            .background(Color(0xFF1F1F25))
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(3) { idx ->
                Column(
                    modifier = Modifier
                        .width(142.dp)
                        .graphicsLayer {
                            alpha = 0.28f + 0.20f * sin(clock * 3.2f - idx * 0.6f)
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .size(142.dp)
                            .clip(tileShape)
                            .background(Color(0xFF232329))
                            .let { m -> if (isBrutal) m.border(BorderStroke(1.5.dp, Color(0xFF484850))) else m }
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(
                        modifier = Modifier
                            .width(104.dp)
                            .height(13.dp)
                            .clip(tileShape)
                            .background(Color(0xFF26262D))
                    )
                }
            }
        }
    }
}

/**
 * Compact technical diagnostic banner displayed whenever a stream fails (403, UNPLAYABLE, Sin red).
 */
@Composable
fun PlaybackErrorBanner(
    errorTag: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val shape = RoundedCornerShape(
        when (tokens.style) {
            AppThemeStyle.EXPRESIVO -> 14.dp
            AppThemeStyle.SIMPLE -> 10.dp
            AppThemeStyle.BRUTALISTA -> 0.dp
        }
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clip(shape)
            .background(Color(0xFF241416), shape)
            .border(
                BorderStroke(if (isBrutal) 2.dp else 1.dp, Color(0xFFFF8A80)),
                shape
            )
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Text(
            text = "! Audio: $errorTag",
            color = Color(0xFFFFB4AB),
            fontFamily = tokens.monoFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        Spacer(Modifier.width(8.dp))

        Text(
            text = "↻",
            color = Color.White,
            fontFamily = tokens.monoFont,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            modifier = Modifier
                .clickable(onClick = onRetry)
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )

        Text(
            text = "✕",
            color = Color(0xFFFFB4AB),
            fontFamily = tokens.monoFont,
            fontSize = 13.sp,
            modifier = Modifier
                .clickable(onClick = onDismiss)
                .padding(horizontal = 6.dp, vertical = 2.dp)
        )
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
                .padding(horizontal = 16.dp, vertical = 12.dp)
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
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = bottomContentPadding + 16.dp
        ),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            ThemedBackButton(onClick = onBack)
            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                val artShape = RoundedCornerShape(
                    if (isBrutal) 0.dp else if (tokens.style == AppThemeStyle.EXPRESIVO) 20.dp else 12.dp
                )
                Box(
                    modifier = Modifier
                        .padding(end = if (isBrutal) 4.dp else 0.dp, bottom = if (isBrutal) 4.dp else 0.dp)
                        .brutalistHardShadow(enabled = isBrutal, shadowColor = Color.White, offset = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(108.dp)
                            .clip(artShape)
                            .background(Color(0xFF1A1A1E), artShape)
                            .border(
                                BorderStroke(if (isBrutal) 2.2.dp else 1.dp, if (isBrutal) Color.White else tokens.borderSubtle),
                                artShape
                            )
                    ) {
                        SizedArtworkImage(
                            url = coverUrl,
                            targetSize = 108.dp,
                            contentDescription = data.title,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }

                Spacer(Modifier.width(14.dp))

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
                Spacer(Modifier.height(14.dp))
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

            Spacer(Modifier.height(14.dp))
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
            Spacer(Modifier.height(2.dp))
        }
    }
}

// ============================================================================
// Crisp Lightweight Vector Playback Icons with GPU Play/Pause Morph
// ============================================================================

@Composable
fun PlayPauseGlyph(isPlaying: Boolean, color: Color, size: Dp = 20.dp) {
    val tokens = LocalUnheardTokens.current
    val morph by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = when (tokens.style) {
            AppThemeStyle.EXPRESIVO -> spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium)
            AppThemeStyle.SIMPLE -> tween(140, easing = FastOutSlowInEasing)
            AppThemeStyle.BRUTALISTA -> tween(60)
        },
        label = "play_pause_morph"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                val pulse = 1f - 0.14f * (morph * (1f - morph) * 4f)
                scaleX = pulse
                scaleY = pulse
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            if (morph >= 0.5f) {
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
    val popScale by animateFloatAsState(
        targetValue = if (filled) 1.08f else 1f,
        animationSpec = spring(dampingRatio = 0.52f, stiffness = Spring.StiffnessMedium),
        label = "heart_pop"
    )
    Canvas(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = popScale
                scaleY = popScale
            }
    ) {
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
