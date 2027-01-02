package com.chose.unheard.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.chose.unheard.core.MediaCollectionItem
import com.chose.unheard.core.MediaItemKind
import com.chose.unheard.core.Track
import com.chose.unheard.data.HomeDensity
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardDesignTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.rememberFrameClock
import com.chose.unheard.ui.theme.themedInteractivePress
import kotlin.math.sin

/** Whether audio is sounding right now. Read it only from frame clocks and draw-phase animations. */
val LocalIsAudioPlaying = staticCompositionLocalOf<() -> Boolean> { { false } }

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

/** Icon-only touch target with the theme's press response. */
@Composable
fun IconTapTarget(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    onClickLabel: String? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .themedInteractivePress(tokens.style, interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClickLabel = onClickLabel,
                role = Role.Button
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        content = content
    )
}

@Composable
fun FavoriteButton(
    isFavorite: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    glyphSize: Dp = 18.dp,
) {
    val tokens = LocalUnheardTokens.current
    IconTapTarget(onClick = onToggle, modifier = modifier, size = size) {
        HeartGlyph(
            filled = isFavorite,
            color = if (isFavorite) tokens.primaryFill else tokens.textMuted,
            size = glyphSize
        )
    }
}

/** Thumbnail that dims and shows the live equalizer while its track is the current one. */
@Composable
private fun TrackThumbnail(track: Track, isActiveTrack: Boolean, size: Dp) {
    val tokens = LocalUnheardTokens.current
    val shape = RoundedCornerShape(tokens.thumbRadius)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(tokens.secondaryFill)
    ) {
        SizedArtworkImage(
            url = track.bestThumbnailUrl(highRes = false),
            targetSize = size,
            contentDescription = null,
            modifier = Modifier.fillMaxSize()
        )
        if (isActiveTrack) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.58f))
            ) {
                EqualizerGlyph(color = tokens.primaryFill, size = 20.dp)
            }
        }
    }
}

/** Four bars driven by one frame clock in the draw phase. They settle flat when audio pauses. */
@Composable
fun EqualizerGlyph(
    color: Color,
    modifier: Modifier = Modifier,
    size: Dp = 18.dp,
    playing: () -> Boolean = LocalIsAudioPlaying.current,
) {
    val clock = rememberFrameClock(running = playing)
    val level = remember { Animatable(if (playing()) 1f else 0f) }
    LaunchedEffect(playing) {
        snapshotFlow { playing() }.collect { on ->
            level.animateTo(if (on) 1f else 0f, UnheardMotion.fade(260))
        }
    }
    Canvas(modifier = modifier.size(size)) {
        val t = clock.floatValue
        val bar = this.size.width / 7f
        for (i in 0 until 4) {
            val wave = 0.5f + 0.5f * sin(t * (5.2f + i * 1.3f) + i * 1.9f)
            val h = this.size.height * lerpFloat(0.14f, 0.28f + 0.68f * wave, level.value)
            drawRoundRect(
                color = color,
                topLeft = Offset(bar * 2f * i, (this.size.height - h)),
                size = Size(bar, h),
                cornerRadius = CornerRadius(bar / 2f)
            )
        }
    }
}

/**
 * Play/pause button. In Expresivo the container itself morphs: circle while paused, squircle while
 * playing. In Simple the container stays a circle and only the glyph snaps between shapes.
 */
@Composable
fun MorphingPlayButton(
    isPlaying: Boolean,
    isBuffering: Boolean,
    onClick: () -> Unit,
    size: Dp,
    modifier: Modifier = Modifier,
    fill: () -> Color = LocalUnheardTokens.current.primaryFill.let { c -> { c } },
) {
    val tokens = LocalUnheardTokens.current
    val haptics = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val squareness = animateFloatAsState(
        targetValue = if (isPlaying && tokens.isMaterial) 1f else 0f,
        animationSpec = UnheardMotion.expand(tokens.style),
        label = "play_container"
    )
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .themedInteractivePress(tokens.style, interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button
            ) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .drawBehind {
                val half = this.size.minDimension / 2f
                drawRoundRect(
                    color = fill(),
                    cornerRadius = CornerRadius(half * lerpFloat(1f, 0.58f, squareness.value).coerceIn(0f, 1f))
                )
            }
    ) {
        if (isBuffering) {
            CircularProgressIndicator(
                color = tokens.onPrimaryFill,
                strokeWidth = 2.2.dp,
                modifier = Modifier.size(size * 0.38f)
            )
        } else {
            PlayPauseGlyph(isPlaying = isPlaying, color = tokens.onPrimaryFill, size = size * 0.40f)
        }
    }
}

private fun rowShape(tokens: UnheardDesignTokens, scale: Float, index: Int, count: Int): Shape {
    if (!tokens.isMaterial) return RoundedCornerShape((if (tokens.isGlass) 20.dp else 10.dp) * scale)
    val top = (if (index == 0) 24.dp else 6.dp) * scale
    val bottom = (if (index == count - 1) 24.dp else 6.dp) * scale
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

/**
 * Track row. [index] and [count] place it inside its group: Expresivo joins consecutive rows into one
 * tonal container with large outer corners and small inner ones; Simple leaves them on pure black and
 * Liquid Glass parts them with a thread of light. A long press opens the song's menu in all of them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRowItem(
    track: Track,
    isActiveTrack: Boolean,
    isFavorite: Boolean,
    onPlayClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
    index: Int = 0,
    count: Int = 1,
    showDuration: Boolean = true,
    /** Takes the place of the heart, in lists the song can be taken out of. */
    onRemove: (() -> Unit)? = null,
) {
    val tokens = LocalUnheardTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val ui = LocalUiSettings.current
    val shape = remember(tokens, ui.cornerScale, index == 0, index == count - 1) {
        rowShape(tokens, ui.cornerScale, index, count)
    }
    val rowPadding = when (ui.density) {
        HomeDensity.COMPACT -> 4.dp
        HomeDensity.NORMAL -> 7.dp
        HomeDensity.AIRY -> 11.dp
    }
    val fill = when {
        isActiveTrack -> tokens.cardSelectedSurface
        tokens.isMaterial -> tokens.cardSurface
        else -> Color.Transparent
    }
    val openMenu = rememberMenuOpener(track)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .themedInteractivePress(tokens.style, interactionSource)
            .background(fill, shape)
            .then(
                when {
                    !tokens.isGlass -> Modifier
                    isActiveTrack -> Modifier.border(0.75.dp, tokens.borderSubtle, shape)
                    index == count - 1 -> Modifier
                    else -> Modifier.drawBehind {
                        val x = 70.dp.toPx()
                        drawRect(tokens.borderSubtle, Offset(x, size.height), Size(size.width - x - 8.dp.toPx(), 0.75.dp.toPx()), alpha = 0.55f)
                    }
                }
            )
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onLongClickLabel = moreOptionsLabel(),
                onLongClick = openMenu,
                onClick = onPlayClick
            )
            .padding(start = 8.dp, top = rowPadding, bottom = rowPadding, end = 4.dp)
    ) {
        TrackThumbnail(track = track, isActiveTrack = isActiveTrack, size = 50.dp)

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = track.title,
                    color = if (isActiveTrack) tokens.primaryFill else tokens.textPrimary,
                    fontFamily = tokens.bodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (track.isExplicit) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "E",
                        color = tokens.textMuted,
                        fontFamily = tokens.monoFont,
                        fontSize = 9.sp,
                        lineHeight = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .border(0.75.dp, tokens.textMuted, RoundedCornerShape(3.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = if (showDuration && track.durationText.isNotBlank()) {
                    "${track.artist} · ${track.durationText}"
                } else {
                    track.artist
                },
                color = tokens.textSecondary,
                fontFamily = tokens.bodyFont,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (onRemove == null) {
            FavoriteButton(isFavorite = isFavorite, onToggle = onToggleFavorite)
        } else {
            val label = tr("Quitar de la lista", "Remove from playlist", "Remover da playlist", "Hapus dari playlist", "Убрать из плейлиста")
            IconTapTarget(onClick = onRemove, size = 44.dp, modifier = Modifier.semantics { contentDescription = label }) {
                Box(Modifier.graphicsLayer { rotationZ = 45f }) { PlusGlyph(tokens.textMuted, 20.dp) }
            }
        }
    }
}

@Composable
fun moreOptionsLabel(): String = tr("Más opciones", "More options", "Mais opções", "Opsi lain", "Ещё")

@Composable
private fun rememberMenuOpener(track: Track): () -> Unit {
    val actions = LocalAppActions.current
    val haptics = LocalHapticFeedback.current
    return remember(track, actions, haptics) {
        {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
            actions.openMenu(track)
        }
    }
}

/** Shadow at the foot of a picture with the caption lying on it: how Liquid Glass labels its covers. */
@Composable
private fun BoxScope.PictureCaption(title: String, subtitle: String, color: Color, endSpace: Dp = 12.dp) {
    val tokens = LocalUnheardTokens.current
    Column(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
            .padding(start = 12.dp, end = endSpace, top = 34.dp, bottom = 11.dp)
    ) {
        Text(
            text = title,
            color = color,
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            lineHeight = 18.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) Text(
            text = subtitle,
            color = Color.White.copy(alpha = 0.78f),
            fontFamily = tokens.bodyFont,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Bright edge of a pane of glass, drawn over its content. */
@Composable
fun Modifier.glassEdge(shape: Shape): Modifier {
    val tokens = LocalUnheardTokens.current
    if (!tokens.isGlass) return this
    return border(
        1.dp,
        Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.08f))),
        shape
    )
}

/** Large cover for the recently played shelf, with the live equalizer while it is the current track. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentTrackCard(
    track: Track,
    isActiveTrack: Boolean,
    isFavorite: Boolean,
    onPlayClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val side = 138.dp * LocalUiSettings.current.cardScale
    val artUrl = remember(track) {
        track.thumbnails.filter { it.width >= 260u }.minByOrNull { it.width }?.url
            ?: track.bestThumbnailUrl(highRes = true)
    }
    Column(
        modifier = modifier
            .width(side)
            .themedInteractivePress(tokens.style, interactionSource)
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onLongClickLabel = moreOptionsLabel(),
                onLongClick = rememberMenuOpener(track),
                onClick = onPlayClick
            )
    ) {
        val coverShape = RoundedCornerShape(scaledCorner(if (tokens.isExpressive) 26.dp else 8.dp))
        Box(
            modifier = Modifier
                .size(side)
                .clip(coverShape)
                .background(tokens.secondaryFill)
                .glassEdge(coverShape)
        ) {
            SizedArtworkImage(
                url = artUrl,
                targetSize = side,
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
            if (isActiveTrack) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.5f))
                ) {
                    EqualizerGlyph(color = tokens.primaryFill, size = 34.dp)
                }
            }
            if (tokens.isGlass) {
                PictureCaption(
                    track.title, track.artist, if (isActiveTrack) tokens.primaryFill else Color.White, endSpace = 50.dp
                )
            }
            FavoriteButton(
                isFavorite = isFavorite,
                onToggle = onToggleFavorite,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = if (tokens.isGlass) 0.22f else 0.5f), CircleShape)
            )
        }
        if (tokens.isGlass) return@Column
        Spacer(Modifier.height(9.dp))
        Text(
            text = track.title,
            color = if (isActiveTrack) tokens.primaryFill else tokens.textPrimary,
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.SemiBold,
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
            lineHeight = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Square shelf card, circular for artists, with a fixed caption height so shelves stay aligned. */
@Composable
fun CollectionCardItem(
    item: MediaCollectionItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** For grids. Shelves use the size the user chose. */
    width: Dp? = null,
) {
    val tokens = LocalUnheardTokens.current
    val interactionSource = remember { MutableInteractionSource() }
    val isArtist = item.kind == MediaItemKind.ARTIST
    val artShape = when {
        isArtist -> CircleShape
        else -> RoundedCornerShape(scaledCorner(if (tokens.isExpressive) 28.dp else 8.dp))
    }

    val thumbUrl = remember(item) {
        item.thumbnails
            .sortedBy { it.width }
            .firstOrNull { it.width >= 260u }?.url
            ?: item.thumbnails.maxByOrNull { it.width }?.url.orEmpty()
    }

    val cardWidth = width ?: (if (tokens.isExpressive) 156.dp else 142.dp) * LocalUiSettings.current.cardScale
    // Follows the text size, or a large one would be cut.
    val captionHeight = with(LocalDensity.current) { 38.sp.toDp() } + 2.dp
    val align = if (isArtist) TextAlign.Center else TextAlign.Start

    if (tokens.isGlass && !isArtist) {
        // Tall panes with the words inside, instead of a picture with a caption under it.
        Box(
            modifier = modifier
                .width(cardWidth)
                .height(cardWidth * 1.24f)
                .themedInteractivePress(tokens.style, interactionSource)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    role = Role.Button,
                    onClick = onClick
                )
                .clip(artShape)
                .background(tokens.secondaryFill)
                .glassEdge(artShape)
        ) {
            SizedArtworkImage(
                url = thumbUrl,
                targetSize = cardWidth * 1.24f,
                contentDescription = null,
                modifier = Modifier.fillMaxSize()
            )
            PictureCaption(item.title, item.subtitle, Color.White)
        }
        return
    }

    Column(
        modifier = modifier
            .width(cardWidth)
            .themedInteractivePress(tokens.style, interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick
            )
    ) {
        SizedArtworkImage(
            url = thumbUrl,
            targetSize = cardWidth,
            contentDescription = null,
            modifier = Modifier
                .size(cardWidth)
                .clip(artShape)
                .background(tokens.secondaryFill)
                .glassEdge(artShape)
        )

        Spacer(Modifier.height(9.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .height(captionHeight)
        ) {
            Text(
                text = item.title,
                color = tokens.textPrimary,
                fontFamily = tokens.headingFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                textAlign = align,
                maxLines = if (item.subtitle.isBlank()) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            if (item.subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.subtitle,
                    color = tokens.textMuted,
                    fontFamily = tokens.bodyFont,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    textAlign = align,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** Skeleton for the first Home load. Only layer alpha changes per frame. */
@Composable
fun HomeSkeletonLoader(modifier: Modifier = Modifier) {
    val tokens = LocalUnheardTokens.current
    val clock = rememberFrameClock(running = { true })
    val tileShape = RoundedCornerShape(tokens.thumbRadius)
    val tile = tokens.secondaryFill

    fun Modifier.shimmer(phase: Float) = graphicsLayer {
        alpha = 0.62f + 0.24f * sin(clock.floatValue * 3.4f - phase)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Box(
            modifier = Modifier
                .width(160.dp)
                .height(22.dp)
                .shimmer(0f)
                .background(tile, tileShape)
        )
        Spacer(Modifier.height(14.dp))
        repeat(4) { idx ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 7.dp)
                    .shimmer(idx * 0.45f)
            ) {
                Box(Modifier.size(50.dp).background(tile, tileShape))
                Spacer(Modifier.width(12.dp))
                Column {
                    Box(Modifier.fillMaxWidth(0.68f).height(14.dp).background(tile, CircleShape))
                    Spacer(Modifier.height(7.dp))
                    Box(Modifier.fillMaxWidth(0.42f).height(11.dp).background(tile, CircleShape))
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(2) { idx ->
                Box(
                    Modifier
                        .weight(1f)
                        .height(156.dp)
                        .shimmer(idx * 0.6f)
                        .background(tile, tileShape)
                )
            }
        }
    }
}

/** Technical diagnostic shown whenever a stream fails, so playback never fails silently. */
@Composable
fun PlaybackErrorBanner(
    errorTag: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val shape = RoundedCornerShape(if (tokens.isExpressive) 20.dp else 10.dp)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .background(Color(0xFF3A1C1C), shape)
            .padding(start = 16.dp)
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
        IconTapTarget(onClick = onRetry, size = 44.dp) {
            Text(text = "↻", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
        }
        IconTapTarget(onClick = onDismiss, size = 44.dp) {
            Text(text = "✕", color = Color(0xFFFFB4AB), fontSize = 14.sp)
        }
    }
}

// ============================================================================
// Vector playback icons
// ============================================================================

/** True morph: the triangle is two quads whose corners travel to the two pause bars. */
@Composable
fun PlayPauseGlyph(isPlaying: Boolean, color: Color, size: Dp = 20.dp) {
    val tokens = LocalUnheardTokens.current
    val morph = animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = UnheardMotion.micro(tokens.style),
        label = "play_pause_morph"
    )
    val path = remember { Path() }

    Canvas(modifier = Modifier.size(size)) {
        val m = morph.value
        val w = this.size.width
        val h = this.size.height
        fun x(play: Float, pause: Float) = w * lerpFloat(play, pause, m)
        fun y(play: Float, pause: Float) = h * lerpFloat(play, pause, m)
        path.rewind()
        path.moveTo(x(0.22f, 0.20f), y(0.12f, 0.14f))
        path.lineTo(x(0.55f, 0.42f), y(0.31f, 0.14f))
        path.lineTo(x(0.55f, 0.42f), y(0.69f, 0.86f))
        path.lineTo(x(0.22f, 0.20f), y(0.88f, 0.86f))
        path.close()
        path.moveTo(x(0.54f, 0.58f), y(0.304f, 0.14f))
        path.lineTo(x(0.88f, 0.80f), y(0.50f, 0.14f))
        path.lineTo(x(0.88f, 0.80f), y(0.50f, 0.86f))
        path.lineTo(x(0.54f, 0.58f), y(0.696f, 0.86f))
        path.close()
        drawPath(path, color)
        drawPath(path, color, style = Stroke(width = w * 0.06f, join = StrokeJoin.Round))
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

/** Heart with an elastic pulse and one expanding ring each time it becomes filled. */
@Composable
fun HeartGlyph(filled: Boolean, color: Color, size: Dp = 20.dp) {
    val tokens = LocalUnheardTokens.current
    val scale = remember { Animatable(1f) }
    val previous = remember { booleanArrayOf(filled) }
    val ring = rememberActivationRing(filled)
    val tint = animateColorAsState(color, UnheardMotion.fade(160), label = "heart_tint")

    LaunchedEffect(filled) {
        if (previous[0] != filled) {
            previous[0] = filled
            scale.snapTo(if (filled) 0.6f else 0.85f)
            scale.animateTo(
                1f,
                if (tokens.isExpressive) {
                    spring(dampingRatio = 0.42f, stiffness = 520f)
                } else {
                    UnheardMotion.micro(tokens.style)
                }
            )
        }
    }

    Canvas(
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
            }
    ) {
        val w = this.size.width
        val h = this.size.height
        drawActivationRing(ring.value, tint.value, w * 0.62f)
        val path = heartPath(w, h)
        if (filled) {
            drawPath(path, tint.value)
        } else {
            drawPath(
                path,
                tint.value,
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
fun SearchGlyph(color: Color, size: Dp = 18.dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val stroke = 1.9.dp.toPx()
        drawCircle(color, radius = w * 0.30f, center = Offset(w * 0.44f, w * 0.44f), style = Stroke(stroke))
        drawLine(color, Offset(w * 0.66f, w * 0.66f), Offset(w * 0.88f, w * 0.88f), stroke, StrokeCap.Round)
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
