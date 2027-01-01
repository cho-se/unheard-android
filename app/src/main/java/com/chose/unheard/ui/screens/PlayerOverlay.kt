package com.chose.unheard.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.chose.unheard.core.LyricSourceProvider
import com.chose.unheard.core.Track
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.playback.PlaybackUiState
import com.chose.unheard.ui.LyricsUiState
import com.chose.unheard.ui.components.AmbientShaderBackground
import com.chose.unheard.ui.components.ChevronDownGlyph
import com.chose.unheard.ui.components.FavoriteButton
import com.chose.unheard.ui.components.IconTapTarget
import com.chose.unheard.ui.components.MorphingPlayButton
import com.chose.unheard.ui.components.RepeatGlyph
import com.chose.unheard.ui.components.ShaderPalette
import com.chose.unheard.ui.components.ShuffleGlyph
import com.chose.unheard.ui.components.SizedArtworkImage
import com.chose.unheard.ui.components.SkipTrackGlyph
import com.chose.unheard.ui.components.SlidingSegmentedControl
import com.chose.unheard.ui.components.TrackRowItem
import com.chose.unheard.ui.components.artworkMemoryKey
import com.chose.unheard.ui.components.extractPaletteFromArtworkUrl
import com.chose.unheard.ui.components.formatMillisToClock
import com.chose.unheard.ui.components.softAccent
import com.chose.unheard.ui.components.themedSurface
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.rememberElapsedTick
import com.chose.unheard.ui.theme.segment
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs

private enum class FullPlayerPane { COVER, LYRICS, QUEUE }

private fun PlaybackUiState.totalMs(): Long =
    durationMs.takeIf { it > 0L } ?: ((currentTrack?.durationSeconds?.toLong() ?: 0L) * 1000L)

private fun PlaybackUiState.fractionAt(nowElapsedMs: Long): Float {
    val total = totalMs()
    if (total <= 0L) return 0f
    return (interpolatedPositionMs(nowElapsedMs).toFloat() / total).coerceIn(0f, 1f)
}

/**
 * Docked mini player. It rides the sheet's top edge upwards while its content fades out over the
 * first quarter of the gesture. The drag detector sits outside the moving layer so that finger
 * deltas are measured against a surface that does not move.
 */
@Composable
internal fun PersistentMiniPlayerBar(
    playback: PlaybackUiState,
    livePlayback: () -> PlaybackUiState,
    sheet: PlayerSheetState,
    isFavorite: Boolean,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    val track = playback.currentTrack ?: return
    val tokens = LocalUnheardTokens.current
    val interaction = remember { MutableInteractionSource() }
    val tick = rememberElapsedTick { livePlayback().isPlaying && !sheet.isFullyOpen }
    val lineColor = tokens.primaryFill
    val lineTrack = tokens.borderSubtle

    Box(
        modifier = Modifier
            .padding(horizontal = miniPlayerMargin(tokens.style))
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            .playerSheetDrag(sheet)
            .graphicsLayer {
                val p = sheet.progress()
                compositingStrategy = CompositingStrategy.ModulateAlpha
                translationY = -p * sheet.travelPx
                alpha = 1f - segment(p, 0f, 0.25f)
            }
            .background(
                if (tokens.isExpressive) tokens.cardSelectedSurface else tokens.navSurface,
                RoundedCornerShape(if (tokens.isExpressive) 24.dp else 0.dp)
            )
            .drawBehind {
                // Position is read here, so playback never recomposes the bar.
                val f = livePlayback().fractionAt(tick.longValue)
                val inset = if (tokens.isExpressive) 24.dp.toPx() else 0f
                val h = if (tokens.isExpressive) 2.5.dp.toPx() else 1.5.dp.toPx()
                val y = if (tokens.isExpressive) size.height - h - 2.dp.toPx() else 0f
                val w = size.width - inset * 2f
                val r = CornerRadius(if (tokens.isExpressive) h / 2f else 0f)
                drawRoundRect(lineTrack, Offset(inset, y), Size(w, h), r)
                if (f > 0f) drawRoundRect(lineColor, Offset(inset, y), Size(w * f, h), r)
            }
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button
            ) { if (sheet.progress() < 0.25f) sheet.expand() }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize()
                .padding(start = MiniThumbInset, end = 8.dp)
        ) {
            SizedArtworkImage(
                url = track.bestThumbnailUrl(highRes = false),
                targetSize = MiniThumbSize,
                contentDescription = null,
                modifier = Modifier
                    .size(MiniThumbSize)
                    .graphicsLayer { alpha = if (sheet.coverIsShared()) 0f else 1f }
                    .clip(RoundedCornerShape(tokens.thumbRadius))
                    .background(tokens.secondaryFill)
            )

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = tokens.textPrimary,
                    fontFamily = tokens.headingFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    lineHeight = 19.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    color = tokens.textSecondary,
                    fontFamily = tokens.bodyFont,
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            FavoriteButton(isFavorite = isFavorite, onToggle = { onToggleFavorite(track) })
            MorphingPlayButton(
                isPlaying = playback.isPlaying,
                isBuffering = playback.isBuffering,
                onClick = onTogglePlayPause,
                size = 42.dp
            )
            IconTapTarget(onClick = onSkipNext, size = 44.dp) {
                SkipTrackGlyph(isNext = true, color = tokens.textPrimary, size = 18.dp)
            }
        }
    }
}

/**
 * Full player. It stays composed while a track exists, so opening it costs no composition, and the
 * shell only places it while [PlayerSheetState.isVisible].
 */
@Composable
internal fun FullScreenPlayerOverlay(
    sheet: PlayerSheetState,
    shaderEnabled: Boolean,
    playback: PlaybackUiState,
    livePlayback: () -> PlaybackUiState,
    lyricsState: LyricsUiState,
    favoriteIds: Set<String>,
    onTogglePlayPause: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onJumpToQueueIndex: (Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onToggleLyricVote: () -> Unit,
    onSelectLyricProvider: (LyricSourceProvider) -> Unit,
) {
    val track = playback.currentTrack ?: return
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val hiArtUrl = track.bestThumbnailUrl(highRes = true)

    BackHandler(enabled = sheet.isExpanded) { sheet.collapse() }

    var palette by remember(tokens.style) { mutableStateOf(ShaderPalette.defaultFor(tokens.style)) }
    LaunchedEffect(hiArtUrl, tokens.style) {
        palette = extractPaletteFromArtworkUrl(context, hiArtUrl)
    }
    val accentState = animateColorAsState(
        targetValue = if (tokens.isExpressive) palette.softAccent() else tokens.primaryFill,
        animationSpec = UnheardMotion.fade(600),
        label = "cover_accent"
    )
    val accent = remember(accentState) { { accentState.value } }

    var activePane by rememberSaveable { mutableStateOf(FullPlayerPane.COVER) }
    SideEffect { sheet.coverPaneActive = activePane == FullPlayerPane.COVER }
    LaunchedEffect(sheet) {
        // Every opening starts from the cover, so the thumbnail always has a cover to grow into.
        snapshotFlow { sheet.isVisible }.collect { if (!it) activePane = FullPlayerPane.COVER }
    }

    val anchor = remember { CoverAnchor() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .playerSheetDrag(sheet)
            .drawBehind { drawRect(Color.Black, alpha = 0.55f * sheet.progress()) }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = sheet.progress()
                    translationY = (1f - p) * sheet.travelPx
                    val corner = (1f - segment(p, 0.55f, 1f)) * tokens.cardRadius.toPx()
                    clip = corner > 0.5f
                    if (clip) shape = RoundedCornerShape(topStart = corner, topEnd = corner, bottomEnd = 0f, bottomStart = 0f)
                }
                .drawBehind { drawRect(tokens.background, alpha = segment(sheet.progress(), 0f, 0.12f)) }
                .onGloballyPositioned { anchor.sheetContent = it }
        ) {
            AnimatedVisibility(
                visible = shaderEnabled,
                enter = fadeIn(UnheardMotion.fade(360)),
                exit = fadeOut(UnheardMotion.fade(240)),
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = segment(sheet.progress(), 0.1f, 0.85f) }
            ) {
                AmbientShaderBackground(
                    style = tokens.style,
                    palette = palette,
                    running = { sheet.progress() > 0.1f && !sheet.isDragging },
                    modifier = Modifier.fillMaxSize()
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = segment(sheet.progress(), 0.35f, 0.85f) }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    IconTapTarget(onClick = { sheet.collapse() }, onClickLabel = strings.backContentDesc) {
                        ChevronDownGlyph(color = tokens.textPrimary, size = 24.dp)
                    }
                    SlidingSegmentedControl(
                        labels = listOf(strings.playerTabCover, strings.playerTabLyrics, strings.playerTabQueue),
                        selectedIndex = activePane.ordinal,
                        onSelect = {
                            val next = FullPlayerPane.entries[it]
                            if (next != activePane) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activePane = next
                            }
                        },
                        container = Color.Black.copy(alpha = 0.34f),
                        indicator = accent,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                    )
                    Spacer(Modifier.size(48.dp))
                }

                AnimatedContent(
                    targetState = activePane,
                    transitionSpec = {
                        UnheardMotion.directional(tokens.style, forward = targetState > initialState)
                    },
                    label = "full_player_pane",
                    modifier = Modifier
                        .weight(1f)
                        .onGloballyPositioned { anchor.paneRegion = it }
                ) { pane ->
                    when (pane) {
                        FullPlayerPane.COVER -> FullPlayerCoverPane(
                            track = track,
                            artUrl = hiArtUrl,
                            sheet = sheet,
                            anchor = anchor,
                            playback = playback,
                            livePlayback = livePlayback,
                            accent = accent,
                            isFavorite = track.videoId in favoriteIds,
                            onToggleFavorite = { onToggleFavorite(track) },
                            onSeekToMs = onSeekToMs,
                            onTogglePlayPause = onTogglePlayPause,
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                            onToggleShuffle = onToggleShuffle,
                            onCycleRepeat = onCycleRepeat,
                        )

                        FullPlayerPane.LYRICS -> Column(modifier = Modifier.fillMaxSize()) {
                            LyricsView(
                                lyricsState = lyricsState,
                                livePlayback = livePlayback,
                                onSeekToMs = onSeekToMs,
                                onToggleVote = onToggleLyricVote,
                                onSelectProvider = onSelectLyricProvider,
                                modifier = Modifier.weight(1f)
                            )
                            CompactTransportFooter(playback, accent, onTogglePlayPause, onSkipPrevious, onSkipNext)
                        }

                        FullPlayerPane.QUEUE -> Column(modifier = Modifier.fillMaxSize()) {
                            QueueList(
                                playback = playback,
                                favoriteIds = favoriteIds,
                                onJumpToQueueIndex = onJumpToQueueIndex,
                                onToggleFavorite = onToggleFavorite,
                                modifier = Modifier.weight(1f)
                            )
                            CompactTransportFooter(playback, accent, onTogglePlayPause, onSkipPrevious, onSkipNext)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueList(
    playback: PlaybackUiState,
    favoriteIds: Set<String>,
    onJumpToQueueIndex: (Int) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (playback.queue.isEmpty()) {
        Box(contentAlignment = Alignment.Center, modifier = modifier.fillMaxWidth()) {
            Text(
                text = LocalStrings.current.queueEmpty,
                style = MaterialTheme.typography.bodyLarge,
                color = LocalUnheardTokens.current.textSecondary
            )
        }
        return
    }
    LazyColumn(
        state = rememberLazyListState(
            initialFirstVisibleItemIndex = (playback.currentIndex - 1).coerceIn(0, playback.queue.lastIndex)
        ),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier
    ) {
        itemsIndexed(
            items = playback.queue,
            key = { index, item -> "${item.videoId}_$index" }
        ) { index, item ->
            TrackRowItem(
                track = item,
                isActiveTrack = index == playback.currentIndex,
                isFavorite = item.videoId in favoriteIds,
                onPlayClick = { onJumpToQueueIndex(index) },
                onToggleFavorite = { onToggleFavorite(item) },
                index = index,
                count = playback.queue.size
            )
        }
    }
}

/**
 * The big cover. One layer carries it continuously from the mini player's thumbnail to its slot
 * (position, size and corner radius), plus the play/pause scale and the finger-bound track swipe.
 */
@Composable
private fun ConnectedCover(
    track: Track,
    artUrl: String,
    sheet: PlayerSheetState,
    anchor: CoverAnchor,
    isPlaying: Boolean,
    queueIndex: Int,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val style = tokens.style

    val playScale = animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.92f,
        animationSpec = UnheardMotion.expand(style),
        label = "cover_play_scale"
    )
    val swipe = remember { Animatable(0f) }
    val settleJob = remember { arrayOfNulls<Job>(1) }
    val trackId = rememberUpdatedState(track.videoId)
    val previousClick = rememberUpdatedState(onSkipPrevious)
    val nextClick = rememberUpdatedState(onSkipNext)

    // Skips that did not come from a swipe (buttons, queue end, headset) still arrive directionally.
    val lastSeen = remember { arrayOf<Any>(track.videoId, queueIndex) }
    LaunchedEffect(track.videoId) {
        if (lastSeen[0] == track.videoId) return@LaunchedEffect
        val direction = if (queueIndex >= lastSeen[1] as Int) 1f else -1f
        lastSeen[0] = track.videoId
        lastSeen[1] = queueIndex
        if (settleJob[0]?.isActive == true || !sheet.isVisible) return@LaunchedEffect
        swipe.snapTo(direction * sheet.coverSlot.width * 0.22f)
        swipe.animateTo(0f, UnheardMotion.expand(style))
    }

    fun settleSwipe(velocityX: Float) {
        val width = sheet.coverSlot.width.coerceAtLeast(1f)
        val flingPx = with(density) { 520.dp.toPx() }
        val moved = swipe.value
        val towards = when {
            abs(velocityX) > flingPx && velocityX * moved > 0f -> if (velocityX < 0f) 1 else -1
            abs(moved) > width * 0.30f -> if (moved < 0f) 1 else -1
            else -> 0
        }
        settleJob[0]?.cancel()
        settleJob[0] = scope.launch {
            if (towards != 0) {
                val before = trackId.value
                swipe.animateTo(-towards * width * 1.05f, UnheardMotion.fade(150), velocityX)
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (towards > 0) nextClick.value() else previousClick.value()
                swipe.snapTo(towards * width * 0.6f)
                // "Previous" may only restart the track, and the queue can end: do not wait forever.
                withTimeoutOrNull(350L) { snapshotFlow { trackId.value }.first { it != before } }
            }
            swipe.animateTo(0f, UnheardMotion.expand(style))
        }
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.pointerInput(style) {
            var tracker = VelocityTracker()
            detectHorizontalDragGestures(
                onDragStart = {
                    tracker = VelocityTracker()
                    settleJob[0]?.cancel()
                },
                onDragEnd = { settleSwipe(tracker.calculateVelocity().x) },
                onDragCancel = { settleSwipe(0f) },
                onHorizontalDrag = { change, delta ->
                    tracker.addPointerInputChange(change)
                    change.consume()
                    scope.launch { swipe.snapTo(swipe.value + delta) }
                }
            )
        }
    ) {
        val coverSize = (LocalConfiguration.current.screenWidthDp.dp - 48.dp).coerceIn(220.dp, 400.dp)
        val lowUrl = track.bestThumbnailUrl(highRes = false)
        val miniKey = remember(lowUrl, density) {
            artworkMemoryKey(lowUrl, with(density) { MiniThumbSize.roundToPx().coerceAtLeast(64) })
        }
        SizedArtworkImage(
            url = artUrl,
            targetSize = coverSize,
            contentDescription = track.title,
            placeholderKey = miniKey,
            modifier = Modifier
                .aspectRatio(1f)
                .onGloballyPositioned { coords -> anchor.resolve(coords)?.let { sheet.coverSlot = it } }
                .graphicsLayer {
                    val slot = sheet.coverSlot
                    if (slot.isEmpty) {
                        alpha = 0f
                        return@graphicsLayer
                    }
                    val raw = sheet.rawProgress()
                    val p = raw.coerceIn(0f, 1f)
                    val mini = MiniThumbSize.toPx()
                    val inset = MiniThumbInset.toPx()
                    val miniX = miniPlayerMargin(style).toPx() + inset + mini / 2f
                    val miniY = sheet.travelPx + inset + mini / 2f

                    val scale = lerpFloat(mini, slot.width, raw) / slot.width * lerpFloat(1f, playScale.value, p)
                    scaleX = scale
                    scaleY = scale
                    translationX = lerpFloat(miniX, slot.center.x, raw) - slot.center.x + swipe.value
                    // The sheet around the cover is itself offset, so take that offset back out.
                    translationY = lerpFloat(miniY, slot.center.y, raw) - slot.center.y - (1f - p) * sheet.travelPx
                    alpha = 1f - (abs(swipe.value) / (slot.width * 1.05f)).coerceIn(0f, 1f)
                    shape = RoundedCornerShape(
                        lerpFloat(tokens.thumbRadius.toPx(), tokens.coverRadius.toPx(), p) / scale
                    )
                    clip = true
                }
                .background(tokens.secondaryFill)
        )
    }
}

@Composable
private fun FullPlayerCoverPane(
    track: Track,
    artUrl: String,
    sheet: PlayerSheetState,
    anchor: CoverAnchor,
    playback: PlaybackUiState,
    livePlayback: () -> PlaybackUiState,
    accent: () -> Color,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current

    /** Later rows start later and travel further: the vertical parallax of the opening. */
    fun Modifier.staged(from: Float, travel: Int): Modifier = graphicsLayer {
        val t = segment(sheet.progress(), from, 0.98f)
        alpha = t
        translationY = (1f - t) * travel.dp.toPx()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { anchor.pane = it }
            .padding(horizontal = 24.dp)
    ) {
        ConnectedCover(
            track = track,
            artUrl = artUrl,
            sheet = sheet,
            anchor = anchor,
            isPlaying = playback.isPlaying || playback.isBuffering,
            queueIndex = playback.currentIndex,
            onSkipPrevious = onSkipPrevious,
            onSkipNext = onSkipNext,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(vertical = 12.dp)
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .staged(from = 0.40f, travel = 24)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = tokens.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = tokens.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(12.dp))
            FavoriteButton(
                isFavorite = isFavorite,
                onToggle = onToggleFavorite,
                size = 52.dp,
                glyphSize = 26.dp
            )
        }

        Box(
            modifier = Modifier
                .padding(top = 14.dp)
                .staged(from = 0.46f, travel = 36)
        ) {
            PlayerScrubber(
                livePlayback = livePlayback,
                sheet = sheet,
                accent = accent,
                onSeekToMs = onSeekToMs
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .staged(from = 0.52f, travel = 48)
                .padding(top = 10.dp, bottom = 18.dp)
        ) {
            ToggleTransport(active = playback.shuffleEnabled, accent = accent, onClick = onToggleShuffle) { color ->
                ShuffleGlyph(color = color, size = 20.dp)
            }
            SkipTransport(isNext = false, onClick = onSkipPrevious)
            MorphingPlayButton(
                isPlaying = playback.isPlaying,
                isBuffering = playback.isBuffering,
                onClick = onTogglePlayPause,
                size = if (tokens.isExpressive) 84.dp else 72.dp,
                fill = accent
            )
            SkipTransport(isNext = true, onClick = onSkipNext)
            ToggleTransport(
                active = playback.repeatMode != Player.REPEAT_MODE_OFF,
                accent = accent,
                onClick = onCycleRepeat
            ) { color ->
                RepeatGlyph(
                    repeatOne = playback.repeatMode == Player.REPEAT_MODE_ONE,
                    color = color,
                    size = 20.dp
                )
            }
        }
    }
}

@Composable
private fun SkipTransport(isNext: Boolean, onClick: () -> Unit) {
    val tokens = LocalUnheardTokens.current
    IconTapTarget(onClick = onClick, size = 58.dp) {
        if (tokens.isExpressive) {
            Box(
                Modifier
                    .fillMaxSize()
                    .themedSurface(fill = Color.White.copy(alpha = 0.10f), radius = 22.dp)
            )
        }
        SkipTrackGlyph(isNext = isNext, color = tokens.textPrimary, size = 24.dp)
    }
}

/** Active state is shown by tint and by a dot, so it does not depend on colour alone. */
@Composable
private fun ToggleTransport(
    active: Boolean,
    accent: () -> Color,
    onClick: () -> Unit,
    glyph: @Composable (Color) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val dot = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = UnheardMotion.micro(tokens.style),
        label = "toggle_dot"
    )
    IconTapTarget(
        onClick = onClick,
        modifier = Modifier.drawBehind {
            val r = 2.2.dp.toPx() * dot.value
            if (r > 0f) drawCircle(accent(), r, Offset(size.width / 2f, size.height - 5.dp.toPx()))
        }
    ) {
        glyph(if (active) tokens.textPrimary else tokens.textMuted)
    }
}

/**
 * Seek bar that swells under the finger. Position, drag and swell are all read in the draw phase;
 * only the elapsed label recomposes, once per second.
 */
@Composable
private fun PlayerScrubber(
    livePlayback: () -> PlaybackUiState,
    sheet: PlayerSheetState,
    accent: () -> Color,
    onSeekToMs: (Long) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val tick = rememberElapsedTick { livePlayback().isPlaying && sheet.isVisible }
    val scrubbing = remember { mutableStateOf(false) }
    val scrubFraction = remember { mutableFloatStateOf(0f) }
    val seek = rememberUpdatedState(onSeekToMs)

    val swell = animateFloatAsState(
        targetValue = if (scrubbing.value) 1f else 0f,
        animationSpec = UnheardMotion.micro(tokens.style),
        label = "scrubber_swell"
    )

    fun fraction(): Float =
        if (scrubbing.value) scrubFraction.floatValue else livePlayback().fractionAt(tick.longValue)

    fun seekToFraction(f: Float) = seek.value((f * livePlayback().totalMs()).toLong())

    val elapsed = remember {
        derivedStateOf {
            val live = livePlayback()
            formatMillisToClock(
                if (scrubbing.value) {
                    (scrubFraction.floatValue * live.totalMs()).toLong()
                } else {
                    live.interpolatedPositionMs(tick.longValue)
                }
            )
        }
    }
    val total = remember { derivedStateOf { formatMillisToClock(livePlayback().totalMs()) } }
    val status = remember(strings) {
        derivedStateOf {
            val live = livePlayback()
            when {
                live.errorMessage != null -> "! ${live.errorMessage}"
                live.isBuffering && live.totalMs() <= 0L -> strings.playerResolvingStream
                else -> null
            }
        }
    }
    val rail = if (tokens.isExpressive) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.24f)

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction(), 0f..1f)
                    setProgress { target ->
                        seekToFraction(target.coerceIn(0f, 1f))
                        true
                    }
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        scrubFraction.floatValue = (down.position.x / size.width).coerceIn(0f, 1f)
                        scrubbing.value = true
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        try {
                            while (true) {
                                val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                                if (change.changedToUpIgnoreConsumed()) {
                                    change.consume()
                                    seekToFraction(scrubFraction.floatValue)
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    break
                                }
                                scrubFraction.floatValue = (change.position.x / size.width).coerceIn(0f, 1f)
                                change.consume()
                            }
                        } finally {
                            scrubbing.value = false
                        }
                    }
                }
        ) {
            val s = swell.value
            val x = size.width * fraction()
            val midY = size.height / 2f
            val color = accent()
            if (tokens.isExpressive) {
                // M3 Expressive slider: a pill handle floating in a gap between two rails.
                val h = lerpFloat(7.dp.toPx(), 14.dp.toPx(), s).coerceAtLeast(1f)
                val handleW = 4.5.dp.toPx()
                val handleH = lerpFloat(24.dp.toPx(), 36.dp.toPx(), s)
                val gap = 5.dp.toPx() + handleW / 2f
                val r = CornerRadius(h / 2f)
                val hx = x.coerceIn(handleW / 2f, size.width - handleW / 2f)
                if (hx - gap > 0f) drawRoundRect(color, Offset(0f, midY - h / 2f), Size(hx - gap, h), r)
                val right = hx + gap
                if (right < size.width) {
                    drawRoundRect(rail, Offset(right, midY - h / 2f), Size(size.width - right, h), r)
                }
                drawRoundRect(
                    color,
                    Offset(hx - handleW / 2f, midY - handleH / 2f),
                    Size(handleW, handleH),
                    CornerRadius(handleW / 2f)
                )
            } else {
                val h = lerpFloat(2.5.dp.toPx(), 6.dp.toPx(), s)
                val r = CornerRadius(h / 2f)
                drawRoundRect(rail, Offset(0f, midY - h / 2f), Size(size.width, h), r)
                drawRoundRect(color, Offset(0f, midY - h / 2f), Size(x, h), r)
                drawCircle(color, lerpFloat(4.dp.toPx(), 8.dp.toPx(), s), Offset(x, midY))
            }
        }

        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = status.value ?: elapsed.value,
                color = if (status.value?.startsWith("!") == true) Color(0xFFFFB4AB) else tokens.textSecondary,
                fontFamily = tokens.monoFont,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = total.value,
                color = tokens.textSecondary,
                fontFamily = tokens.monoFont,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun CompactTransportFooter(
    playback: PlaybackUiState,
    accent: () -> Color,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val track = playback.currentTrack ?: return

    Column(modifier = Modifier.fillMaxWidth()) {
        if (!tokens.isExpressive) {
            HorizontalDivider(thickness = tokens.borderWidth, color = tokens.borderSubtle)
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 22.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = tokens.textPrimary,
                    fontFamily = tokens.headingFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    color = tokens.textSecondary,
                    fontFamily = tokens.bodyFont,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconTapTarget(onClick = onSkipPrevious) {
                SkipTrackGlyph(isNext = false, color = tokens.textPrimary, size = 18.dp)
            }
            MorphingPlayButton(
                isPlaying = playback.isPlaying,
                isBuffering = playback.isBuffering,
                onClick = onTogglePlayPause,
                size = 50.dp,
                fill = accent
            )
            IconTapTarget(onClick = onSkipNext) {
                SkipTrackGlyph(isNext = true, color = tokens.textPrimary, size = 18.dp)
            }
        }
    }
}
