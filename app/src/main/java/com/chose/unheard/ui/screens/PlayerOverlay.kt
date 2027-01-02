package com.chose.unheard.ui.screens

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.chose.unheard.core.LyricSourceProvider
import com.chose.unheard.core.Track
import com.chose.unheard.data.AccentMode
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.CoverShape
import com.chose.unheard.data.SliderStyle
import com.chose.unheard.data.UiSettings
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.playback.PlaybackUiState
import com.chose.unheard.ui.LyricsUiState
import com.chose.unheard.ui.components.AmbientShaderBackground
import com.chose.unheard.ui.components.FavoriteButton
import com.chose.unheard.ui.components.IconTapTarget
import com.chose.unheard.ui.components.LocalGlassBackdrop
import com.chose.unheard.ui.components.MorphingPlayButton
import com.chose.unheard.ui.components.PlayPauseGlyph
import com.chose.unheard.ui.components.RepeatGlyph
import com.chose.unheard.ui.components.ShaderPalette
import com.chose.unheard.ui.components.ShuffleGlyph
import com.chose.unheard.ui.components.SizedArtworkImage
import com.chose.unheard.ui.components.SkipTrackGlyph
import com.chose.unheard.ui.components.TrackRowItem
import com.chose.unheard.ui.components.artworkMemoryKey
import com.chose.unheard.ui.components.drawHeartBurst
import com.chose.unheard.ui.components.formatMillisToClock
import com.chose.unheard.ui.components.glassRim
import com.chose.unheard.ui.components.liquidGlass
import com.chose.unheard.ui.components.rememberGlassBackdrop
import com.chose.unheard.ui.components.scaledCorner
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardDesignTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.rememberElapsedTick
import com.chose.unheard.ui.theme.rememberFrameClock
import com.chose.unheard.ui.theme.segment
import com.chose.unheard.ui.theme.themedInteractivePress
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val TWO_PI = (2.0 * PI).toFloat()

internal enum class FullPlayerPane { COVER, LYRICS, QUEUE }

private fun PlaybackUiState.totalMs(): Long =
    durationMs.takeIf { it > 0L } ?: ((currentTrack?.durationSeconds?.toLong() ?: 0L) * 1000L)

private fun PlaybackUiState.fractionAt(nowElapsedMs: Long): Float {
    val total = totalMs()
    if (total <= 0L) return 0f
    return (interpolatedPositionMs(nowElapsedMs).toFloat() / total).coerceIn(0f, 1f)
}

/** The mini player rides the sheet's top edge upwards. Its plate and its content share this movement. */
private fun Modifier.ridesSheet(sheet: PlayerSheetState, goneAt: Float): Modifier = graphicsLayer {
    val p = sheet.progress()
    compositingStrategy = CompositingStrategy.ModulateAlpha
    translationY = -p * sheet.travelPx
    alpha = 1f - segment(p, 0f, goneAt)
}

/**
 * Background and progress line of the mini player. The shell places it under the sheet, so the cover
 * lands on top of it instead of sliding behind it.
 */
@Composable
internal fun MiniPlayerPlate(livePlayback: () -> PlaybackUiState, sheet: PlayerSheetState) {
    val tokens = LocalUnheardTokens.current
    val tick = rememberElapsedTick { livePlayback().isPlaying && !sheet.isFullyOpen }
    val lineColor = tokens.primaryFill
    val lineTrack = tokens.borderSubtle
    Box(
        Modifier
            .padding(horizontal = miniPlayerMargin(tokens.style))
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            .ridesSheet(sheet, goneAt = 0.34f)
            .then(
                when {
                    tokens.isGlass -> Modifier.liquidGlass(MiniPlayerHeight / 2) { segment(sheet.progress(), 0f, 0.10f) }
                    tokens.isExpressive -> Modifier.background(tokens.cardSelectedSurface, RoundedCornerShape(scaledCorner(24.dp)))
                    else -> Modifier.background(tokens.navSurface)
                }
            )
            .drawBehind {
                // Position is read here, so playback never recomposes the bar.
                val f = livePlayback().fractionAt(tick.longValue)
                val inset = if (tokens.isGlass) 32.dp.toPx() else if (tokens.isExpressive) 24.dp.toPx() else 0f
                val h = if (tokens.isExpressive) 2.5.dp.toPx() else 1.5.dp.toPx()
                val y = if (tokens.isExpressive) size.height - h - 2.dp.toPx() else 0f
                val w = size.width - inset * 2f
                val r = CornerRadius(if (tokens.isExpressive) h / 2f else 0f)
                drawRoundRect(lineTrack, Offset(inset, y), Size(w, h), r)
                if (f > 0f) drawRoundRect(lineColor, Offset(inset, y), Size(w * f, h), r)
            }
    )
}

/**
 * Text and buttons of the docked mini player, over [MiniPlayerPlate]. They are gone before the cover has
 * grown enough to reach them. The drag detector sits outside the moving layer so that finger deltas are
 * measured against a surface that does not move.
 */
@Composable
internal fun PersistentMiniPlayerBar(
    playback: PlaybackUiState,
    sheet: PlayerSheetState,
    isFavorite: Boolean,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    val track = playback.currentTrack ?: return
    val tokens = LocalUnheardTokens.current
    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = Modifier
            .padding(horizontal = miniPlayerMargin(tokens.style))
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            .playerSheetDrag(sheet)
            .ridesSheet(sheet, goneAt = 0.12f)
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

            if (LocalUiSettings.current.miniLike) {
                FavoriteButton(isFavorite = isFavorite, onToggle = { onToggleFavorite(track) })
            }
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
    palette: ShaderPalette,
    playback: PlaybackUiState,
    livePlayback: () -> PlaybackUiState,
    lyricsState: LyricsUiState,
    translation: LyricsTranslation,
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
    onReloadLyrics: () -> Unit,
) {
    val track = playback.currentTrack ?: return
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val hiArtUrl = track.bestThumbnailUrl(highRes = true)

    BackHandler(enabled = sheet.isExpanded) { sheet.collapse() }

    val ui = LocalUiSettings.current
    val view = LocalView.current
    val stayAwake = ui.keepScreenOn && playback.isPlaying && sheet.isExpanded
    DisposableEffect(view, stayAwake) {
        view.keepScreenOn = stayAwake
        onDispose { view.keepScreenOn = false }
    }

    val accentState = animateColorAsState(
        targetValue = when (ui.accentMode) {
            AccentMode.AUTO -> if (tokens.followsSong) palette.accent else tokens.primaryFill
            AccentMode.SONG -> palette.accent
            AccentMode.FIXED -> tokens.primaryFill
        },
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
                .drawBehind { drawRect(tokens.background, alpha = segment(sheet.progress(), 0f, 0.24f)) }
                .onGloballyPositioned { anchor.sheetContent = it }
        ) {
            val backdrop = rememberGlassBackdrop()
            if (tokens.isGlass) {
                GlassStage(
                    track = track,
                    sheet = sheet,
                    backdrop = backdrop,
                    palette = palette,
                    showArtwork = shaderEnabled,
                )
            } else {
                AnimatedVisibility(
                    visible = shaderEnabled,
                    enter = fadeIn(UnheardMotion.fade(360)),
                    exit = fadeOut(UnheardMotion.fade(240)),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = segment(sheet.progress(), 0.1f, 0.85f) * ui.shaderStrength }
                ) {
                    AmbientShaderBackground(
                        style = tokens.style,
                        palette = palette,
                        running = { sheet.progress() > 0.1f && !sheet.isMoving },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            val selectPane: (FullPlayerPane) -> Unit = {
                if (it != activePane) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    activePane = it
                }
            }
            val scene = PlayerScene(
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
            val headerInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + PlayerHeaderHeight

            CompositionLocalProvider(LocalGlassBackdrop provides backdrop) {
                Column(modifier = Modifier.fillMaxSize().navigationBarsPadding()) {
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
                            FullPlayerPane.COVER -> when (tokens.style) {
                                AppThemeStyle.SIMPLE -> SimplePlayerPane(scene, headerInset)
                                AppThemeStyle.EXPRESIVO -> ExpressivePlayerPane(scene, headerInset)
                                AppThemeStyle.LIQUID_GLASS -> GlassPlayerPane(scene, headerInset)
                            }

                            FullPlayerPane.LYRICS -> Column(Modifier.fillMaxSize().padding(top = headerInset)) {
                                LyricsView(
                                    lyricsState = lyricsState,
                                    translation = translation,
                                    onReload = onReloadLyrics,
                                    livePlayback = livePlayback,
                                    accent = accent,
                                    onSeekToMs = onSeekToMs,
                                    onToggleVote = onToggleLyricVote,
                                    onSelectProvider = onSelectLyricProvider,
                                    modifier = Modifier.weight(1f)
                                )
                                CompactTransportFooter(playback, accent, onTogglePlayPause, onSkipPrevious, onSkipNext)
                            }

                            FullPlayerPane.QUEUE -> Column(Modifier.fillMaxSize().padding(top = headerInset)) {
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
                    when (tokens.style) {
                        AppThemeStyle.SIMPLE -> SimplePlayerTabs(activePane, selectPane, sheet)
                        AppThemeStyle.LIQUID_GLASS -> GlassPlayerDock(scene, activePane, selectPane)
                        AppThemeStyle.EXPRESIVO -> Unit
                    }
                }
                PlayerHeader(scene, activePane, selectPane)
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
 * One song's stay on the cover. A new song gets a new turn, which already starts at the first frame
 * of its entrance, while the previous cover leaves from wherever the finger or the spring had it.
 */
private class CoverTurn(
    val track: Track,
    val queueIndex: Int,
    val outgoing: CoverTurn?,
    val outgoingFrom: Float,
    val direction: Float,
) {
    val swipe = Animatable(0f)
    val entrance = Animatable(if (outgoing == null) 1f else 0f)
    val exit = Animatable(if (outgoing == null) 1f else 0f)
}

/** Shared by the cover under the finger and the one flying away, so the handover is seamless. */
private fun GraphicsLayerScope.poseAsThrownCard(x: Float, width: Float, tokens: UnheardDesignTokens) {
    val t = x / width
    if (tokens.isGlass) {
        // A pane of glass turns around its own axis instead of being tossed.
        rotationY = -t * 42f
        cameraDistance = 14f
    } else if (tokens.isExpressive) {
        rotationZ += t * 11f
    }
    alpha *= 1f - (abs(t) / 1.15f).coerceIn(0f, 1f)
}

/**
 * The big cover. One layer carries it continuously from the mini player's thumbnail to its slot
 * (position, size and corner radius), plus the play/pause scale and the finger-bound track swipe.
 * On a song change the old cover is thrown aside and the new one grows underneath it. Double tap
 * likes the song.
 */
@Composable
internal fun ConnectedCover(
    track: Track,
    artUrl: String,
    sheet: PlayerSheetState,
    anchor: CoverAnchor,
    accent: () -> Color,
    isPlaying: Boolean,
    isFavorite: Boolean,
    queueIndex: Int,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val style = tokens.style
    val expressive = tokens.isExpressive
    val ui = LocalUiSettings.current
    val vinyl = ui.coverShape == CoverShape.VINYL
    // Simple lets the picture run into the edges of the screen and melt into the page below it.
    val bleeds = coverBleeds(tokens, ui)
    val coverRadius = when (ui.coverShape) {
        CoverShape.AUTO -> if (bleeds) 0.dp else tokens.coverRadius
        CoverShape.ROUNDED -> 36.dp
        CoverShape.SQUARE -> 4.dp
        CoverShape.VINYL -> 1000.dp
    }
    val spinning = rememberUpdatedState(vinyl && isPlaying)
    // 0.4 turns on the shared clock keeps the wrap seamless: one lap every 16 seconds.
    val spin = rememberFrameClock { spinning.value && sheet.isVisible && !sheet.isMoving }

    val playScale = animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0.92f,
        animationSpec = UnheardMotion.expand(style),
        label = "cover_play_scale"
    )
    val trackId = rememberUpdatedState(track.videoId)
    val previousClick = rememberUpdatedState(onSkipPrevious)
    val nextClick = rememberUpdatedState(onSkipNext)
    val favorite = rememberUpdatedState(isFavorite)
    val toggleFavorite = rememberUpdatedState(onToggleFavorite)

    val lastTurn = remember { arrayOfNulls<CoverTurn>(1) }
    val turn = remember(track.videoId) {
        Snapshot.withoutReadObservation {
            val previous = lastTurn[0]?.takeIf { sheet.isVisible }
            val from = previous?.swipe?.value ?: 0f
            CoverTurn(
                track = track,
                queueIndex = queueIndex,
                // Drop older turns, or every song of the session would stay referenced.
                outgoing = previous?.let { CoverTurn(it.track, it.queueIndex, null, 0f, 1f) },
                outgoingFrom = from,
                direction = when {
                    abs(from) > 1f -> if (from < 0f) 1f else -1f
                    previous == null || queueIndex >= previous.queueIndex -> 1f
                    else -> -1f
                }
            ).also { lastTurn[0] = it }
        }
    }
    LaunchedEffect(turn) {
        if (turn.outgoing == null) return@LaunchedEffect
        launch { turn.exit.animateTo(1f, UnheardMotion.fade(420)) }
        turn.entrance.animateTo(
            1f,
            if (expressive) spring(dampingRatio = 0.62f, stiffness = 190f) else UnheardMotion.fade(360)
        )
    }

    fun settleSwipe(velocityX: Float) {
        val width = sheet.coverSlot.width.coerceAtLeast(1f)
        val flingPx = with(density) { 520.dp.toPx() }
        val moved = turn.swipe.value
        val towards = when {
            abs(velocityX) > flingPx && velocityX * moved > 0f -> if (velocityX < 0f) 1 else -1
            abs(moved) > width * 0.30f -> if (moved < 0f) 1 else -1
            else -> 0
        }
        scope.launch {
            if (towards != 0) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                if (towards > 0) nextClick.value() else previousClick.value()
                turn.swipe.animateTo(-towards * width * 1.15f, UnheardMotion.fade(200), velocityX)
                // "Previous" may only restart the track, and the queue can end: do not wait forever.
                withTimeoutOrNull(350L) { snapshotFlow { trackId.value }.first { it != turn.track.videoId } }
                if (trackId.value != turn.track.videoId) return@launch
                turn.swipe.snapTo(towards * width * 0.6f)
            }
            turn.swipe.animateTo(0f, UnheardMotion.expand(style))
        }
    }

    val burst = remember { Animatable(1f) }
    val burstAt = remember { mutableStateOf(Offset.Zero) }

    Box(
        contentAlignment = if (bleeds) Alignment.TopCenter else Alignment.Center,
        modifier = modifier
            .then(if (!ui.doubleTapLike) Modifier else Modifier.pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { position ->
                        burstAt.value = position
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        // A double tap only ever adds the like, as in every other app that has it.
                        if (!favorite.value) toggleFavorite.value()
                        scope.launch {
                            burst.snapTo(0f)
                            burst.animateTo(1f, tween(950, easing = LinearEasing))
                        }
                    }
                )
            })
            .then(if (!ui.swipeToSkip) Modifier else Modifier.pointerInput(turn) {
                var tracker = VelocityTracker()
                detectHorizontalDragGestures(
                    onDragStart = { tracker = VelocityTracker() },
                    onDragEnd = { settleSwipe(tracker.calculateVelocity().x) },
                    onDragCancel = { settleSwipe(0f) },
                    onHorizontalDrag = { change, delta ->
                        tracker.addPointerInputChange(change)
                        change.consume()
                        scope.launch { turn.swipe.snapTo(turn.swipe.value + delta) }
                    }
                )
            })
    ) {
        val coverSize = playerCoverSize(bleeds)
        val lowUrl = track.bestThumbnailUrl(highRes = false)
        val miniKey = remember(lowUrl, density) {
            artworkMemoryKey(lowUrl, with(density) { MiniThumbSize.roundToPx().coerceAtLeast(64) })
        }
        key(turn) {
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

                        val enter = turn.entrance.value
                        val x = turn.swipe.value
                        val bloom = lerpFloat(if (expressive) 0.72f else 0.90f, 1f, enter)
                        val scale = lerpFloat(mini, slot.width, raw) / slot.width *
                            (if (bleeds) 1f else lerpFloat(1f, playScale.value, p)) * bloom
                        scaleX = scale
                        scaleY = scale
                        // Sideways it runs ahead, so the cover travels along an arc and not a straight line.
                        val px = raw + 0.10f * sin(p * PI.toFloat())
                        translationX = lerpFloat(miniX, slot.center.x, px) - slot.center.x + x
                        // The sheet around the cover is itself offset, so take that offset back out.
                        translationY = lerpFloat(miniY, slot.center.y, raw) - slot.center.y - (1f - p) * sheet.travelPx
                        alpha = segment(enter, 0f, 0.30f)
                        if (tokens.style == AppThemeStyle.EXPRESIVO) rotationZ = (1f - enter) * turn.direction * 10f
                        poseAsThrownCard(x, slot.width, tokens)
                        // Upright again by the time it is back in the mini player.
                        if (vinyl) rotationZ += (spin.floatValue * 0.4f * 57.29578f) % 360f * segment(p, 0.5f, 1f)

                        val fullCorner = coverRadius.toPx().coerceAtMost(slot.width / 2f)
                        val corner = lerpFloat(tokens.thumbRadius.toPx(), fullCorner, p) / scale
                        shape = RoundedCornerShape(corner)
                        clip = true
                        if (bleeds && p > 0.6f) compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .background(tokens.secondaryFill)
                    .drawWithContent {
                        drawContent()
                        val arrived = segment(sheet.progress(), 0.5f, 1f)
                        if (vinyl) drawVinyl(arrived, tokens.background)
                        if (bleeds) {
                            drawRect(Color.Black, alpha = (1f - playScale.value) * 5f * arrived)
                            drawMelt(segment(sheet.progress(), 0.6f, 1f))
                        } else if (tokens.isGlass && !vinyl && arrived > 0f) {
                            drawCoverRim(coverRadius.toPx().coerceAtMost(size.width / 2f), arrived)
                        }
                    }
            )
        }

        val showOutgoing by remember(turn) { derivedStateOf { turn.outgoing != null && turn.exit.value < 1f } }
        val leaving = turn.outgoing?.track
        if (showOutgoing && leaving != null) {
            SizedArtworkImage(
                url = leaving.bestThumbnailUrl(highRes = true),
                targetSize = coverSize,
                contentDescription = null,
                crossfadeMs = 0,
                modifier = Modifier
                    .aspectRatio(1f)
                    .graphicsLayer {
                        val t = turn.exit.value
                        val x = lerpFloat(turn.outgoingFrom, -turn.direction * size.width * 1.15f, t)
                        val s = playScale.value * lerpFloat(1f, if (expressive) 0.80f else 0.94f, t)
                        scaleX = s
                        scaleY = s
                        translationX = x
                        alpha = segment(sheet.progress(), 0.9f, 1f)
                        poseAsThrownCard(x, size.width, tokens)
                        shape = RoundedCornerShape(coverRadius.toPx().coerceAtMost(size.width / 2f) / s)
                        clip = true
                        if (bleeds) compositingStrategy = CompositingStrategy.Offscreen
                    }
                    .drawWithContent {
                        drawContent()
                        if (bleeds) drawMelt(1f)
                    }
            )
        }

        Canvas(Modifier.matchParentSize()) { drawHeartBurst(burst.value, burstAt.value, accent()) }
    }
}

internal fun coverBleeds(tokens: UnheardDesignTokens, ui: UiSettings): Boolean =
    tokens.style == AppThemeStyle.SIMPLE && ui.coverShape == CoverShape.AUTO

/** Shared by everything that shows the big cover, so all of it comes from one decoded picture. */
@Composable
internal fun playerCoverSize(bleeds: Boolean): Dp {
    val screen = LocalConfiguration.current.screenWidthDp.dp
    return if (bleeds) screen.coerceIn(220.dp, 480.dp) else (screen - 48.dp).coerceIn(220.dp, 400.dp)
}

/** Erases the lower part of a picture little by little. Needs an offscreen layer. */
private fun DrawScope.drawMelt(amount: Float) {
    if (amount <= 0f) return
    drawRect(
        Brush.verticalGradient(0f to Color.Black, 0.58f to Color.Black, 1f to Color.Black.copy(alpha = 1f - amount)),
        blendMode = BlendMode.DstIn
    )
}

private fun DrawScope.drawCoverRim(radius: Float, amount: Float) {
    val w = 1.5.dp.toPx()
    drawRoundRect(
        brush = glassRim(Color.White.copy(alpha = 0.42f * amount), size.height),
        topLeft = Offset(w / 2f, w / 2f),
        size = Size(size.width - w, size.height - w),
        cornerRadius = CornerRadius((radius - w / 2f).coerceAtLeast(0f)),
        style = Stroke(w)
    )
}

/** Grooves and centre hole that turn a round cover into a picture disc. */
private fun DrawScope.drawVinyl(amount: Float, hole: Color) {
    if (amount <= 0f) return
    val r = size.minDimension / 2f
    val groove = Stroke(1.dp.toPx())
    for (i in 0 until 6) drawCircle(Color.Black, r * (0.97f - i * 0.085f), alpha = 0.20f * amount, style = groove)
    drawCircle(Color.Black, r * 0.15f, alpha = 0.55f * amount)
    drawCircle(Color.White, r * 0.15f, alpha = 0.25f * amount, style = groove)
    drawCircle(hole, r * 0.055f, alpha = amount)
}

/**
 * Connected button group: the pressed button swells and squeezes its neighbours. Widths are resolved
 * in the layout phase, so a press never recomposes the row.
 */
@Composable
internal fun ExpressiveTransport(
    playback: PlaybackUiState,
    accent: () -> Color,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val interactions = remember { List(3) { MutableInteractionSource() } }
    val presses = interactions.map { source ->
        val pressed by source.collectIsPressedAsState()
        animateFloatAsState(if (pressed) 1f else 0f, UnheardMotion.micro(tokens.style), label = "group_press")
    }
    val playing = animateFloatAsState(
        targetValue = if (playback.isPlaying) 1f else 0f,
        animationSpec = UnheardMotion.expand(tokens.style),
        label = "play_shape"
    )
    val repeatActive = playback.repeatMode != Player.REPEAT_MODE_OFF

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Layout(
            content = {
                TransportPill(
                    onClick = onSkipPrevious,
                    interaction = interactions[0],
                    fill = { accent().copy(alpha = 0.22f) },
                    squareness = { presses[0].value }
                ) { SkipTrackGlyph(isNext = false, color = tokens.textPrimary, size = 24.dp) }
                TransportPill(
                    onClick = onTogglePlayPause,
                    interaction = interactions[1],
                    fill = accent,
                    squareness = { maxOf(playing.value, presses[1].value) }
                ) {
                    if (playback.isBuffering) {
                        CircularProgressIndicator(
                            color = tokens.onPrimaryFill,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(28.dp)
                        )
                    } else {
                        PlayPauseGlyph(isPlaying = playback.isPlaying, color = tokens.onPrimaryFill, size = 32.dp)
                    }
                }
                TransportPill(
                    onClick = onSkipNext,
                    interaction = interactions[2],
                    fill = { accent().copy(alpha = 0.22f) },
                    squareness = { presses[2].value }
                ) { SkipTrackGlyph(isNext = true, color = tokens.textPrimary, size = 24.dp) }
            },
            modifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
        ) { measurables, constraints ->
            val gap = 6.dp.roundToPx()
            val usable = constraints.maxWidth - gap * 2
            val weights = List(3) { i -> (if (i == 1) 1.45f else 0.9f) + 0.24f * presses[i].value }
            val sum = weights.sum()
            val first = (usable * weights[0] / sum).roundToInt()
            val middle = (usable * weights[1] / sum).roundToInt()
            val widths = intArrayOf(first, middle, usable - first - middle)
            val placeables = measurables.mapIndexed { i, m ->
                m.measure(Constraints.fixed(widths[i], constraints.maxHeight))
            }
            layout(constraints.maxWidth, constraints.maxHeight) {
                var x = 0
                placeables.forEach {
                    it.place(x, 0)
                    x += it.width + gap
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
            TogglePill(playback.shuffleEnabled, accent, onToggleShuffle, Modifier.weight(1f)) { color ->
                ShuffleGlyph(color = color, size = 20.dp)
            }
            TogglePill(repeatActive, accent, onCycleRepeat, Modifier.weight(1f)) { color ->
                RepeatGlyph(
                    repeatOne = playback.repeatMode == Player.REPEAT_MODE_ONE,
                    color = color,
                    size = 20.dp
                )
            }
        }
    }
}

/** Button that morphs between a full pill and a squircle as [squareness] goes `0..1`. */
@Composable
private fun TransportPill(
    onClick: () -> Unit,
    interaction: MutableInteractionSource,
    fill: () -> Color,
    squareness: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .clickable(interactionSource = interaction, indication = null, role = Role.Button) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .drawBehind {
                val pill = size.minDimension / 2f
                val r = lerpFloat(pill, pill * 0.56f, squareness()).coerceIn(0f, pill)
                drawRoundRect(fill(), cornerRadius = CornerRadius(r))
            },
        content = content
    )
}

/** Active state changes shape as well as colour, so it does not depend on colour alone. */
@Composable
private fun TogglePill(
    active: Boolean,
    accent: () -> Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    glyph: @Composable (Color) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val interaction = remember { MutableInteractionSource() }
    val on = animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = UnheardMotion.micro(tokens.style),
        label = "toggle_pill"
    )
    TransportPill(
        onClick = onClick,
        interaction = interaction,
        fill = { lerp(Color.White.copy(alpha = 0.08f), accent(), on.value.coerceIn(0f, 1f)) },
        squareness = { on.value },
        modifier = modifier
            .height(48.dp)
            .themedInteractivePress(tokens.style, interaction)
    ) {
        glyph(if (active) tokens.onPrimaryFill else tokens.textSecondary)
    }
}

@Composable
internal fun SkipTransport(isNext: Boolean, onClick: () -> Unit) {
    val tokens = LocalUnheardTokens.current
    IconTapTarget(onClick = onClick, size = 58.dp) {
        SkipTrackGlyph(isNext = isNext, color = tokens.textPrimary, size = 24.dp)
    }
}

/** Active state is shown by tint and by a dot, so it does not depend on colour alone. */
@Composable
internal fun ToggleTransport(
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
 * Seek bar whose played part is a travelling wave: it flows while music plays, grows under the finger
 * and goes flat on pause. Everything is read in the draw phase; only the elapsed label recomposes,
 * once per second.
 */
@Composable
internal fun PlayerScrubber(
    livePlayback: () -> PlaybackUiState,
    sheet: PlayerSheetState,
    accent: () -> Color,
    onSeekToMs: (Long) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val ui = LocalUiSettings.current
    val updateUi = LocalUpdateUi.current
    val wavy = ui.sliderStyle == SliderStyle.AUTO || ui.sliderStyle == SliderStyle.WAVE
    val waving = rememberUpdatedState(wavy)
    val tick = rememberElapsedTick { livePlayback().isPlaying && sheet.isVisible }
    val scrubbing = remember { mutableStateOf(false) }
    val scrubFraction = remember { mutableFloatStateOf(0f) }
    val seek = rememberUpdatedState(onSeekToMs)

    val swell = animateFloatAsState(
        targetValue = if (scrubbing.value) 1f else 0f,
        animationSpec = UnheardMotion.micro(tokens.style),
        label = "scrubber_swell"
    )
    val flowing = remember {
        derivedStateOf { livePlayback().let { it.isPlaying && !it.isBuffering } }
    }
    val amplitude = animateFloatAsState(
        targetValue = if (!wavy) 0f else if (scrubbing.value) 1.5f else if (flowing.value) 1f else 0f,
        animationSpec = UnheardMotion.expand(tokens.style),
        label = "scrubber_wave"
    )
    val clock = rememberFrameClock {
        waving.value && (flowing.value || scrubbing.value) && sheet.isVisible && !sheet.isMoving
    }
    val wave = remember { Path() }
    val tube = remember { Path() }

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
    val total = remember(ui.remainingTime) {
        derivedStateOf {
            val live = livePlayback()
            if (!ui.remainingTime) return@derivedStateOf formatMillisToClock(live.totalMs())
            val at = if (scrubbing.value) {
                (scrubFraction.floatValue * live.totalMs()).toLong()
            } else {
                live.interpolatedPositionMs(tick.longValue)
            }
            "-" + formatMillisToClock(live.totalMs() - at)
        }
    }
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
            val phase = clock.floatValue * 3.5f
            // Redrawn every frame while it flows, so the position is sampled live instead of per tick.
            val now = if (flowing.value && wavy) SystemClock.elapsedRealtime() else tick.longValue
            val f = if (scrubbing.value) scrubFraction.floatValue else livePlayback().fractionAt(now)
            val x = size.width * f
            val midY = size.height / 2f
            val color = accent()

            fun played(end: Float, stroke: Float, length: Float, height: Float) {
                val start = stroke / 2f
                val stop = end - stroke / 2f
                if (stop <= start) return
                val taper = length * 0.5f
                val step = 4.dp.toPx()
                wave.rewind()
                wave.moveTo(start, midY)
                var px = start + step
                while (px < stop) {
                    // Both ends stay on the axis, where the cap and the handle expect the line.
                    val hold = minOf(1f, (px - start) / taper, (stop - px) / taper)
                    wave.lineTo(px, midY + sin(px / length * TWO_PI - phase) * height * amplitude.value * hold)
                    px += step
                }
                wave.lineTo(stop, midY)
                drawPath(wave, color, style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }

            if (ui.sliderStyle == SliderStyle.AUTO && tokens.isGlass) {
                // A tube with liquid inside: its surface ripples while music plays and it swells under the finger.
                val h = lerpFloat(16.dp.toPx(), 28.dp.toPx(), s)
                val top = midY - h / 2f
                val r = CornerRadius(h / 2f)
                tube.rewind()
                tube.addRoundRect(RoundRect(0f, top, size.width, top + h, r))
                drawRoundRect(Color.White.copy(alpha = 0.13f), Offset(0f, top), Size(size.width, h), r)
                clipPath(tube) {
                    wave.rewind()
                    wave.moveTo(-1f, top)
                    for (i in 0..8) {
                        val y = i / 8f
                        wave.lineTo(x + sin(y * 4.6f + phase) * 3.dp.toPx() * amplitude.value, top + h * y)
                    }
                    wave.lineTo(-1f, top + h)
                    wave.close()
                    drawPath(wave, color)
                    drawRect(
                        Brush.verticalGradient(
                            listOf(Color.White.copy(alpha = 0.38f), Color.Transparent), top, top + h * 0.55f
                        ),
                        Offset(0f, top),
                        Size(size.width, h * 0.55f)
                    )
                }
                drawRoundRect(
                    glassRim(Color.White.copy(alpha = 0.30f), size.height),
                    Offset(0f, top), Size(size.width, h), r, style = Stroke(1.dp.toPx())
                )
            } else if (ui.sliderStyle == SliderStyle.BAR) {
                val h = lerpFloat(14.dp.toPx(), 24.dp.toPx(), s)
                val r = CornerRadius(h / 2f)
                drawRoundRect(rail, Offset(0f, midY - h / 2f), Size(size.width, h), r)
                if (x > 0f) drawRoundRect(color, Offset(0f, midY - h / 2f), Size(x.coerceAtLeast(h), h), r)
            } else if (tokens.isExpressive) {
                // M3 Expressive slider: a pill handle floating in a gap between the wave and the rail.
                val h = lerpFloat(6.dp.toPx(), 9.dp.toPx(), s).coerceAtLeast(1f)
                val handleW = lerpFloat(5.dp.toPx(), 7.dp.toPx(), s).coerceAtLeast(1f)
                val handleH = lerpFloat(26.dp.toPx(), 40.dp.toPx(), s)
                val gap = 5.dp.toPx() + handleW / 2f
                val hx = x.coerceIn(handleW / 2f, size.width - handleW / 2f)
                played(end = hx - gap, stroke = h, length = 38.dp.toPx(), height = 4.5.dp.toPx())
                val right = hx + gap
                if (right < size.width) {
                    drawRoundRect(
                        rail,
                        Offset(right, midY - h / 2f),
                        Size(size.width - right, h),
                        CornerRadius(h / 2f)
                    )
                    if (size.width - right > h) drawCircle(color, 2.dp.toPx(), Offset(size.width - h / 2f, midY))
                }
                drawRoundRect(
                    color,
                    Offset(hx - handleW / 2f, midY - handleH / 2f),
                    Size(handleW, handleH),
                    CornerRadius(handleW / 2f)
                )
            } else {
                val h = lerpFloat(2.5.dp.toPx(), 5.dp.toPx(), s)
                drawRoundRect(rail, Offset(x, midY - h / 2f), Size(size.width - x, h), CornerRadius(h / 2f))
                played(end = x, stroke = h, length = 30.dp.toPx(), height = 2.5.dp.toPx())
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
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { updateUi { it.copy(remainingTime = !it.remainingTime) } }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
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
