package com.chose.unheard.ui.screens

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.Player
import com.chose.unheard.core.LyricSourceProvider
import com.chose.unheard.core.Track
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.playback.PlaybackUiState
import com.chose.unheard.ui.LyricsUiState
import com.chose.unheard.ui.components.AmbientShaderBackground
import com.chose.unheard.ui.components.ChevronDownGlyph
import com.chose.unheard.ui.components.HeartGlyph
import com.chose.unheard.ui.components.PlayPauseGlyph
import com.chose.unheard.ui.components.RepeatGlyph
import com.chose.unheard.ui.components.ShaderPalette
import com.chose.unheard.ui.components.ShuffleGlyph
import com.chose.unheard.ui.components.SizedArtworkImage
import com.chose.unheard.ui.components.SkipTrackGlyph
import com.chose.unheard.ui.components.TrackRowItem
import com.chose.unheard.ui.components.artworkMemoryKey
import com.chose.unheard.ui.components.brutalistHardShadow
import com.chose.unheard.ui.components.extractPaletteFromArtworkUrl
import com.chose.unheard.ui.components.formatMillisToClock
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.themedInteractivePress
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private enum class FullPlayerPane(val index: Int) {
    COVER(0),
    LYRICS(1),
    QUEUE(2),
}

/**
 * Persistent Mini-Player docked flush directly above the bottom navigation bar.
 * Supports tap AND 1:1 finger-tracked upward drag with velocity fling (`VelocityTracker`),
 * interpolating fade & vertical slide strictly inside `graphicsLayer` (0 recompositions).
 */
@Composable
fun PersistentMiniPlayerBar(
    playbackState: PlaybackUiState,
    sheetProgressProvider: () -> Float,
    isFavorite: Boolean,
    onTapExpand: () -> Unit,
    onInteractiveDragDeltaPx: (Float) -> Unit,
    onInteractiveDragEnd: (Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    val track = playbackState.currentTrack ?: return
    val tokens = LocalUnheardTokens.current
    val haptics = LocalHapticFeedback.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val miniInteraction = remember { MutableInteractionSource() }

    val barBg = when (tokens.style) {
        AppThemeStyle.EXPRESIVO -> Color(0xFF1E1E24)
        AppThemeStyle.SIMPLE -> Color(0xFF060608)
        AppThemeStyle.BRUTALISTA -> Color.Black
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val p = sheetProgressProvider().coerceIn(0f, 1f)
                compositingStrategy = CompositingStrategy.ModulateAlpha
                alpha = (1f - p * 2.35f).coerceIn(0f, 1f)
                translationY = -p * 22.dp.toPx()
            }
            .background(barBg)
            .pointerInput(Unit) {
                var velocityTracker = VelocityTracker()
                detectVerticalDragGestures(
                    onDragStart = {
                        velocityTracker = VelocityTracker()
                    },
                    onDragEnd = {
                        onInteractiveDragEnd(velocityTracker.calculateVelocity().y)
                    },
                    onDragCancel = {
                        onInteractiveDragEnd(0f)
                    },
                    onVerticalDrag = { change, dragAmount ->
                        velocityTracker.addPointerInputChange(change)
                        change.consume()
                        onInteractiveDragDeltaPx(dragAmount)
                    }
                )
            }
            .clickable(
                interactionSource = miniInteraction,
                indication = null,
                onClick = onTapExpand
            )
    ) {
        HorizontalDivider(
            thickness = if (isBrutal) 2.2.dp else 1.dp,
            color = if (isBrutal) Color.White else tokens.borderSubtle
        )

        MiniPlayerProgressLine(
            playbackState = playbackState,
            isBrutal = isBrutal
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp)
        ) {
            val thumbShape = RoundedCornerShape(
                when (tokens.style) {
                    AppThemeStyle.EXPRESIVO -> 10.dp
                    AppThemeStyle.SIMPLE -> 6.dp
                    AppThemeStyle.BRUTALISTA -> 0.dp
                }
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(thumbShape)
                    .background(Color(0xFF151518), thumbShape)
                    .let { mod ->
                        if (isBrutal) mod.border(BorderStroke(1.6.dp, Color.White), thumbShape) else mod
                    }
            ) {
                SizedArtworkImage(
                    url = track.bestThumbnailUrl(highRes = false),
                    targetSize = 44.dp,
                    contentDescription = track.title,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = tokens.textPrimary,
                    fontFamily = tokens.headingFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = track.artist,
                    color = tokens.textSecondary,
                    fontFamily = tokens.bodyFont,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onToggleFavorite(track)
                    }
            ) {
                HeartGlyph(
                    filled = isFavorite,
                    color = if (isFavorite) Color.White else tokens.textMuted,
                    size = 18.dp
                )
            }

            Spacer(Modifier.width(4.dp))

            val playBtnInteraction = remember { MutableInteractionSource() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(38.dp)
                    .themedInteractivePress(tokens.style, playBtnInteraction, brutalOffset = 2.dp)
                    .clip(if (isBrutal) RoundedCornerShape(0.dp) else CircleShape)
                    .background(
                        if (tokens.style == AppThemeStyle.SIMPLE) Color.Transparent else Color.White,
                        if (isBrutal) RoundedCornerShape(0.dp) else CircleShape
                    )
                    .clickable(
                        interactionSource = playBtnInteraction,
                        indication = null
                    ) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onTogglePlayPause()
                    }
            ) {
                if (playbackState.isBuffering) {
                    CircularProgressIndicator(
                        color = if (tokens.style == AppThemeStyle.SIMPLE) Color.White else Color.Black,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    PlayPauseGlyph(
                        isPlaying = playbackState.isPlaying,
                        color = if (tokens.style == AppThemeStyle.SIMPLE) Color.White else Color.Black,
                        size = 18.dp
                    )
                }
            }

            Spacer(Modifier.width(4.dp))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSkipNext()
                    }
            ) {
                SkipTrackGlyph(isNext = true, color = Color.White, size = 18.dp)
            }
        }
    }
}

/**
 * Self-contained draw-phase progress bar for the Mini-Player: reads interpolated position
 * inside `Canvas` so `PersistentMiniPlayerBar` experiences 0 recompositions during playback.
 */
@Composable
private fun MiniPlayerProgressLine(
    playbackState: PlaybackUiState,
    isBrutal: Boolean,
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val fractionState = remember { mutableFloatStateOf(0f) }

    fun computeFraction(): Float {
        val total = playbackState.durationMs.takeIf { it > 0L }
            ?: ((playbackState.currentTrack?.durationSeconds?.toLong() ?: 0L) * 1000L)
        if (total <= 0L) return 0f
        val pos = playbackState.interpolatedPositionMs(SystemClock.elapsedRealtime())
        return (pos.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    }

    LaunchedEffect(
        lifecycleOwner,
        playbackState.isPlaying,
        playbackState.isBuffering,
        playbackState.positionMs,
        playbackState.positionAnchorElapsedMs,
        playbackState.durationMs,
        playbackState.currentTrack?.videoId
    ) {
        fractionState.floatValue = computeFraction()
        if (!playbackState.isPlaying || playbackState.isBuffering) return@LaunchedEffect

        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(250L)
                fractionState.floatValue = computeFraction()
            }
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(if (isBrutal) 3.dp else 2.dp)
    ) {
        drawRect(color = Color(0xFF28282E))
        val f = fractionState.floatValue.coerceIn(0f, 1f)
        if (f > 0f) {
            drawRect(
                color = Color.White,
                size = Size(width = size.width * f, height = size.height)
            )
        }
    }
}

/**
 * Interactive 60fps Full-Screen Player Overlay driven purely by `sheetProgressProvider()` inside `graphicsLayer`:
 * - 1:1 finger-tracked translation, top corner morphing, cover scale, and controls fade in draw phase.
 * - Velocity fling (`VelocityTracker`) into theme-calibrated `spring(...)`.
 * - Smooth directional `AnimatedContent` transitions between `Portada`, `Letras`, and `Cola`.
 */
@Composable
fun FullScreenPlayerOverlay(
    sheetProgressProvider: () -> Float,
    isExpanded: Boolean,
    isDraggingSheet: Boolean,
    shaderEnabled: Boolean,
    playbackState: PlaybackUiState,
    lyricsState: LyricsUiState,
    favoriteIds: Set<String>,
    onCollapse: () -> Unit,
    onInteractiveDragDeltaPx: (Float) -> Unit,
    onInteractiveDragEnd: (Float) -> Unit,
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
    val progressSnap = sheetProgressProvider()
    if (!isExpanded && progressSnap <= 0.004f) return

    val track = playbackState.currentTrack ?: return
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }
    val miniThumbSizePx = remember(density) { with(density) { 44.dp.roundToPx().coerceAtLeast(64) } }

    BackHandler(enabled = isExpanded, onBack = onCollapse)

    val isFavorite = track.videoId in favoriteIds
    val lowArtUrl = track.bestThumbnailUrl(highRes = false)
    val hiArtUrl = track.bestThumbnailUrl(highRes = true)
    val miniCacheKey = remember(lowArtUrl, miniThumbSizePx) {
        artworkMemoryKey(lowArtUrl, miniThumbSizePx)
    }

    var coverPalette by remember { mutableStateOf(ShaderPalette.DefaultMonochrome) }
    LaunchedEffect(track.videoId, hiArtUrl) {
        coverPalette = extractPaletteFromArtworkUrl(context, hiArtUrl)
    }

    var activePane by rememberSaveable { mutableStateOf(FullPlayerPane.COVER) }

    val maxDragCornerPx = with(density) {
        when (tokens.style) {
            AppThemeStyle.EXPRESIVO -> 30.dp.toPx()
            AppThemeStyle.SIMPLE -> 18.dp.toPx()
            AppThemeStyle.BRUTALISTA -> 0f
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = sheetProgressProvider().coerceIn(0f, 1f)
                translationY = (1f - p) * screenHeightPx
                alpha = (p * 1.28f).coerceIn(0f, 1f)
                val cornerPx = ((1f - p) * 2.4f).coerceIn(0f, 1f) * maxDragCornerPx
                if (cornerPx > 0.5f) {
                    clip = true
                    shape = RoundedCornerShape(
                        topStart = cornerPx,
                        topEnd = cornerPx,
                        bottomEnd = 0f,
                        bottomStart = 0f
                    )
                } else {
                    clip = false
                }
            }
            .background(tokens.background)
            .pointerInput(activePane) {
                if (activePane == FullPlayerPane.COVER) {
                    var velocityTracker = VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = {
                            velocityTracker = VelocityTracker()
                        },
                        onDragEnd = {
                            onInteractiveDragEnd(velocityTracker.calculateVelocity().y)
                        },
                        onDragCancel = {
                            onInteractiveDragEnd(0f)
                        },
                        onVerticalDrag = { change, delta ->
                            if (delta > 0f || sheetProgressProvider() < 0.999f) {
                                velocityTracker.addPointerInputChange(change)
                                change.consume()
                                onInteractiveDragDeltaPx(delta)
                            }
                        }
                    )
                }
            }
    ) {
        AnimatedVisibility(
            visible = shaderEnabled,
            enter = fadeIn(tween(360)),
            exit = fadeOut(tween(240)),
            modifier = Modifier.fillMaxSize()
        ) {
            AmbientShaderBackground(
                style = tokens.style,
                palette = coverPalette,
                paused = isDraggingSheet,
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
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val p = sheetProgressProvider().coerceIn(0f, 1f)
                        alpha = ((p - 0.15f) / 0.85f).coerceIn(0f, 1f)
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onCollapse)
                ) {
                    ChevronDownGlyph(color = Color.White, size = 24.dp)
                }

                PlayerPaneSegmentedBar(
                    activePane = activePane,
                    onSelectPane = {
                        if (it != activePane) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activePane = it
                        }
                    }
                )

                Spacer(Modifier.size(42.dp))
            }

            val currentStyle = tokens.style
            AnimatedContent(
                targetState = activePane,
                transitionSpec = {
                    val dir = if (targetState.index >= initialState.index) 1 else -1
                    val (enter, exit) = when (currentStyle) {
                        AppThemeStyle.EXPRESIVO -> {
                            val sp = spring(
                                dampingRatio = 0.84f,
                                stiffness = 440f,
                                visibilityThreshold = IntOffset.VisibilityThreshold
                            )
                            (slideInHorizontally(sp) { (it * 0.16f * dir).toInt() } +
                                fadeIn(tween(180, easing = FastOutSlowInEasing))) to
                                (slideOutHorizontally(sp) { (-it * 0.12f * dir).toInt() } +
                                    fadeOut(tween(130, easing = FastOutSlowInEasing)))
                        }
                        AppThemeStyle.SIMPLE -> {
                            val tw = tween<IntOffset>(190, easing = FastOutSlowInEasing)
                            (slideInHorizontally(tw) { (it * 0.14f * dir).toInt() } +
                                fadeIn(tween(190, easing = FastOutSlowInEasing))) to
                                (slideOutHorizontally(tw) { (-it * 0.10f * dir).toInt() } +
                                    fadeOut(tween(140, easing = FastOutSlowInEasing)))
                        }
                        AppThemeStyle.BRUTALISTA -> {
                            val tw = tween<IntOffset>(120, easing = LinearOutSlowInEasing)
                            (slideInHorizontally(tw) { (it * 0.09f * dir).toInt() } +
                                fadeIn(tween(120, easing = LinearOutSlowInEasing))) to
                                (slideOutHorizontally(tw) { (-it * 0.07f * dir).toInt() } +
                                    fadeOut(tween(90, easing = LinearOutSlowInEasing)))
                        }
                    }
                    (enter togetherWith exit).using(SizeTransform(clip = true))
                },
                modifier = Modifier.weight(1f),
                label = "full_player_pane_transition"
            ) { targetPane ->
                when (targetPane) {
                    FullPlayerPane.COVER -> FullPlayerCoverPane(
                        track = track,
                        hiArtUrl = hiArtUrl,
                        miniPlaceholderKey = miniCacheKey,
                        sheetProgressProvider = sheetProgressProvider,
                        playbackState = playbackState,
                        isFavorite = isFavorite,
                        onToggleFavorite = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleFavorite(track)
                        },
                        onSeekToMs = onSeekToMs,
                        onTogglePlayPause = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onTogglePlayPause()
                        },
                        onSkipPrevious = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipPrevious()
                        },
                        onSkipNext = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSkipNext()
                        },
                        onToggleShuffle = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleShuffle()
                        },
                        onCycleRepeat = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onCycleRepeat()
                        },
                        modifier = Modifier.fillMaxSize()
                    )

                    FullPlayerPane.LYRICS -> Column(modifier = Modifier.fillMaxSize()) {
                        LyricsView(
                            lyricsState = lyricsState,
                            playbackState = playbackState,
                            onSeekToMs = onSeekToMs,
                            onToggleVote = onToggleLyricVote,
                            onSelectProvider = onSelectLyricProvider,
                            modifier = Modifier.weight(1f)
                        )
                        CompactTransportFooter(
                            playbackState = playbackState,
                            onTogglePlayPause = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTogglePlayPause()
                            },
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                        )
                    }

                    FullPlayerPane.QUEUE -> Column(modifier = Modifier.fillMaxSize()) {
                        if (playbackState.queue.isEmpty()) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            ) {
                                Text(
                                    text = strings.queueEmpty,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = tokens.textSecondary
                                )
                            }
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                itemsIndexed(
                                    items = playbackState.queue,
                                    key = { index, item -> "${item.videoId}_$index" }
                                ) { index, item ->
                                    TrackRowItem(
                                        track = item,
                                        isActiveTrack = index == playbackState.currentIndex,
                                        isFavorite = item.videoId in favoriteIds,
                                        onPlayClick = { onJumpToQueueIndex(index) },
                                        onToggleFavorite = { onToggleFavorite(item) }
                                    )
                                    Spacer(Modifier.height(2.dp))
                                }
                            }
                        }
                        CompactTransportFooter(
                            playbackState = playbackState,
                            onTogglePlayPause = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onTogglePlayPause()
                            },
                            onSkipPrevious = onSkipPrevious,
                            onSkipNext = onSkipNext,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerPaneSegmentedBar(
    activePane: FullPlayerPane,
    onSelectPane: (FullPlayerPane) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val outerShape = RoundedCornerShape(tokens.buttonRadius)

    val tabs = listOf(
        FullPlayerPane.COVER to strings.playerTabCover,
        FullPlayerPane.LYRICS to strings.playerTabLyrics,
        FullPlayerPane.QUEUE to strings.playerTabQueue,
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(outerShape)
            .background(
                if (tokens.style == AppThemeStyle.EXPRESIVO) Color(0xFF1F1F25) else Color(0xFF0B0B0E),
                outerShape
            )
            .border(
                BorderStroke(if (isBrutal) 2.dp else 1.dp, if (isBrutal) Color.White else tokens.borderSubtle),
                outerShape
            )
            .padding(3.dp)
    ) {
        tabs.forEach { (pane, label) ->
            val selected = pane == activePane
            Box(
                modifier = Modifier
                    .clip(outerShape)
                    .background(if (selected) Color.White else Color.Transparent, outerShape)
                    .clickable { onSelectPane(pane) }
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = tokens.formatHeading(label),
                    color = if (selected) Color.Black else tokens.textSecondary,
                    fontFamily = tokens.headingFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@Composable
private fun FullPlayerCoverPane(
    track: Track,
    hiArtUrl: String,
    miniPlaceholderKey: String,
    sheetProgressProvider: () -> Float,
    playbackState: PlaybackUiState,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onSeekToMs: (Long) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val screenWidthDp = LocalConfiguration.current.screenWidthDp.dp
    val targetCoverSizeDp = (screenWidthDp - 48.dp).coerceIn(220.dp, 360.dp)

    val playCoverScale by animateFloatAsState(
        targetValue = when {
            tokens.style != AppThemeStyle.EXPRESIVO -> 1f
            playbackState.isPlaying -> 1f
            else -> 0.93f
        },
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 320f),
        label = "cover_playing_spring"
    )

    val artShape = RoundedCornerShape(
        when (tokens.style) {
            AppThemeStyle.EXPRESIVO -> 28.dp
            AppThemeStyle.SIMPLE -> 16.dp
            AppThemeStyle.BRUTALISTA -> 0.dp
        }
    )

    Column(
        verticalArrangement = Arrangement.SpaceBetween,
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp, vertical = 12.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = true)
                .padding(vertical = 8.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight(0.92f)
                    .aspectRatio(1f)
                    .graphicsLayer {
                        val sheetP = sheetProgressProvider().coerceIn(0f, 1f)
                        val gestureScale = 0.80f + 0.20f * sheetP
                        val combined = playCoverScale * gestureScale
                        scaleX = combined
                        scaleY = combined
                    }
                    .padding(end = if (isBrutal) 6.dp else 0.dp, bottom = if (isBrutal) 6.dp else 0.dp)
                    .brutalistHardShadow(enabled = isBrutal, shadowColor = Color.White, offset = 6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(artShape)
                        .background(Color(0xFF17171C), artShape)
                        .border(
                            BorderStroke(
                                width = if (isBrutal) 2.5.dp else 1.dp,
                                color = if (isBrutal) Color.White else tokens.borderSubtle
                            ),
                            artShape
                        )
                ) {
                    SizedArtworkImage(
                        url = hiArtUrl,
                        targetSize = targetCoverSizeDp,
                        contentDescription = track.title,
                        placeholderKey = miniPlaceholderKey,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val p = sheetProgressProvider().coerceIn(0f, 1f)
                    alpha = ((p - 0.18f) / 0.82f).coerceIn(0f, 1f)
                    translationY = (1f - p) * 28.dp.toPx()
                }
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tokens.formatHeading(track.title),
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

                val favInteraction = remember { MutableInteractionSource() }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .themedInteractivePress(tokens.style, favInteraction)
                        .clip(if (isBrutal) RoundedCornerShape(0.dp) else CircleShape)
                        .border(
                            BorderStroke(
                                width = if (isBrutal) 2.dp else 1.dp,
                                color = if (isFavorite) Color.White else tokens.borderSubtle
                            ),
                            if (isBrutal) RoundedCornerShape(0.dp) else CircleShape
                        )
                        .clickable(
                            interactionSource = favInteraction,
                            indication = null,
                            onClick = onToggleFavorite
                        )
                ) {
                    HeartGlyph(
                        filled = isFavorite,
                        color = Color.White,
                        size = 20.dp
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            DeferredPlayerSeekSection(
                playbackState = playbackState,
                fallbackDurationSec = track.durationSeconds.toLong(),
                onSeekToMs = onSeekToMs
            )

            Spacer(Modifier.height(16.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleShuffle)
                ) {
                    ShuffleGlyph(
                        color = if (playbackState.shuffleEnabled) Color.White else tokens.textMuted,
                        size = 20.dp
                    )
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSkipPrevious)
                ) {
                    SkipTrackGlyph(isNext = false, color = Color.White, size = 24.dp)
                }

                val playInteraction = remember { MutableInteractionSource() }
                val playShape = RoundedCornerShape(
                    when (tokens.style) {
                        AppThemeStyle.EXPRESIVO -> if (playbackState.isPlaying) 24.dp else 36.dp
                        AppThemeStyle.SIMPLE -> 999.dp
                        AppThemeStyle.BRUTALISTA -> 0.dp
                    }
                )

                Box(
                    modifier = Modifier
                        .padding(end = if (isBrutal) 5.dp else 0.dp, bottom = if (isBrutal) 5.dp else 0.dp)
                        .brutalistHardShadow(enabled = isBrutal, shadowColor = Color.White, offset = 5.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(72.dp)
                            .themedInteractivePress(tokens.style, playInteraction, brutalOffset = 5.dp)
                            .clip(playShape)
                            .background(Color.White, playShape)
                            .let { mod ->
                                if (isBrutal) mod.border(BorderStroke(2.4.dp, Color.Black), playShape) else mod
                            }
                            .clickable(
                                interactionSource = playInteraction,
                                indication = null,
                                onClick = onTogglePlayPause
                            )
                    ) {
                        if (playbackState.isBuffering) {
                            CircularProgressIndicator(
                                color = Color.Black,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(26.dp)
                            )
                        } else {
                            PlayPauseGlyph(
                                isPlaying = playbackState.isPlaying,
                                color = Color.Black,
                                size = 28.dp
                            )
                        }
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSkipNext)
                ) {
                    SkipTrackGlyph(isNext = true, color = Color.White, size = 24.dp)
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onCycleRepeat)
                ) {
                    RepeatGlyph(
                        repeatOne = playbackState.repeatMode == Player.REPEAT_MODE_ONE,
                        color = if (playbackState.repeatMode != Player.REPEAT_MODE_OFF) {
                            Color.White
                        } else {
                            tokens.textMuted
                        },
                        size = 20.dp
                    )
                }
            }
        }
    }
}

/**
 * Isolated leaf seek bar + elapsed clock labels: runs its own lifecycle-aware 250ms tick so ONLY
 * this thin slider scope recomposes while the album cover, shader, and transport buttons stay untouched.
 */
@Composable
private fun DeferredPlayerSeekSection(
    playbackState: PlaybackUiState,
    fallbackDurationSec: Long,
    onSeekToMs: (Long) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var isScrubbing by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(0f) }
    var livePosMs by remember { mutableLongStateOf(playbackState.interpolatedPositionMs()) }

    val totalMs = playbackState.durationMs.coerceAtLeast(fallbackDurationSec * 1000L)

    LaunchedEffect(
        lifecycleOwner,
        playbackState.isPlaying,
        playbackState.isBuffering,
        playbackState.positionMs,
        playbackState.positionAnchorElapsedMs,
        playbackState.currentTrack?.videoId
    ) {
        livePosMs = playbackState.interpolatedPositionMs()
        if (!playbackState.isPlaying || playbackState.isBuffering) return@LaunchedEffect

        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive) {
                delay(250L)
                if (!isScrubbing) {
                    livePosMs = playbackState.interpolatedPositionMs(SystemClock.elapsedRealtime())
                }
            }
        }
    }

    val effectiveFraction = when {
        isScrubbing -> scrubFraction
        totalMs > 0L -> (livePosMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
    val displayedPositionMs = if (isScrubbing) (scrubFraction * totalMs).toLong() else livePosMs

    Slider(
        value = effectiveFraction,
        onValueChange = {
            isScrubbing = true
            scrubFraction = it
        },
        onValueChangeFinished = {
            val target = (scrubFraction * totalMs).toLong()
            livePosMs = target
            isScrubbing = false
            onSeekToMs(target)
        },
        colors = SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = Color.White,
            inactiveTrackColor = Color(0xFF3A3A42)
        ),
        modifier = Modifier.fillMaxWidth()
    )

    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = if (playbackState.errorMessage != null) {
                "! ${playbackState.errorMessage}"
            } else if (playbackState.isBuffering && totalMs <= 0L) {
                strings.playerResolvingStream
            } else {
                formatMillisToClock(displayedPositionMs)
            },
            color = if (playbackState.errorMessage != null) Color(0xFFFF8A80) else tokens.textMuted,
            fontFamily = tokens.monoFont,
            fontSize = 12.sp,
        )
        Text(
            text = formatMillisToClock(totalMs),
            color = tokens.textMuted,
            fontFamily = tokens.monoFont,
            fontSize = 12.sp,
        )
    }
}

@Composable
private fun CompactTransportFooter(
    playbackState: PlaybackUiState,
    onTogglePlayPause: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val track = playbackState.currentTrack ?: return

    Column(modifier = Modifier.fillMaxWidth()) {
        HorizontalDivider(
            thickness = if (isBrutal) 2.dp else 1.dp,
            color = if (isBrutal) Color.White else tokens.borderSubtle
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    color = tokens.textPrimary,
                    fontFamily = tokens.headingFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = track.artist,
                    color = tokens.textSecondary,
                    fontFamily = tokens.bodyFont,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSkipPrevious)
                ) {
                    SkipTrackGlyph(isNext = false, color = Color.White, size = 18.dp)
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(if (isBrutal) RoundedCornerShape(0.dp) else CircleShape)
                        .background(Color.White, if (isBrutal) RoundedCornerShape(0.dp) else CircleShape)
                        .clickable(onClick = onTogglePlayPause)
                ) {
                    PlayPauseGlyph(
                        isPlaying = playbackState.isPlaying,
                        color = Color.Black,
                        size = 20.dp
                    )
                }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onSkipNext)
                ) {
                    SkipTrackGlyph(isNext = true, color = Color.White, size = 18.dp)
                }
            }
        }
    }
}
