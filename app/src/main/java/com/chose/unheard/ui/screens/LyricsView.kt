package com.chose.unheard.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.chose.unheard.core.LrcLine
import com.chose.unheard.core.LrcWord
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.playback.PlaybackUiState
import com.chose.unheard.ui.LyricsUiState
import com.chose.unheard.ui.theme.LocalUnheardTokens
import kotlinx.coroutines.launch

private fun binarySearchActiveLine(lines: List<LrcLine>, timeSec: Double): Int {
    if (lines.isEmpty()) return -1
    var lo = 0
    var hi = lines.lastIndex
    var ans = -1
    while (lo <= hi) {
        val mid = (lo + hi) ushr 1
        val t = lines[mid].timeSec ?: break
        if (t <= timeSec + 0.03) {
            ans = mid
            lo = mid + 1
        } else {
            hi = mid - 1
        }
    }
    return ans
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LyricsView(
    lyricsState: LyricsUiState,
    playbackState: PlaybackUiState,
    onSeekToMs: (Long) -> Unit,
    onToggleVote: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    // 60fps interpolated clock suspended automatically when app is backgrounded
    var liveTimeSec by remember { mutableDoubleStateOf(playbackState.interpolatedPositionSec()) }
    LaunchedEffect(
        lifecycleOwner,
        playbackState.isPlaying,
        playbackState.isBuffering,
        playbackState.positionMs,
        playbackState.positionAnchorElapsedMs
    ) {
        liveTimeSec = playbackState.interpolatedPositionSec()
        if (!playbackState.isPlaying || playbackState.isBuffering) return@LaunchedEffect

        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                withFrameNanos {
                    liveTimeSec = playbackState.interpolatedPositionSec(SystemClock.elapsedRealtime())
                }
            }
        }
    }

    if (lyricsState.isLoading) {
        Box(contentAlignment = Alignment.Center, modifier = modifier.fillMaxSize()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                Spacer(Modifier.height(12.dp))
                Text(
                    text = strings.lyricsLoading,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                )
            }
        }
        return
    }

    val doc = lyricsState.document
    if (doc == null || doc.parsed.lines.isEmpty()) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 28.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = tokens.formatHeading(strings.lyricsEmptyTitle),
                    style = MaterialTheme.typography.titleLarge,
                    color = tokens.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = strings.lyricsEmptySubtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        }
        return
    }

    val lines = doc.parsed.lines
    val isSynced = doc.parsed.isSynced

    val activeIndex by remember(lines, isSynced) {
        derivedStateOf {
            if (isSynced) binarySearchActiveLine(lines, liveTimeSec) else -1
        }
    }

    // Pause auto-scroll temporarily for 4.5s whenever user scrolls manually
    var manualPauseUntilMs by remember { mutableLongStateOf(0L) }
    var programmaticScrolling by remember { mutableLongStateOf(0L) }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress && SystemClock.elapsedRealtime() > programmaticScrolling) {
            manualPauseUntilMs = SystemClock.elapsedRealtime() + 4_500L
        }
    }

    val isAutoScrollPaused by remember {
        derivedStateOf {
            isSynced && manualPauseUntilMs > SystemClock.elapsedRealtime()
        }
    }

    LaunchedEffect(activeIndex) {
        if (!isSynced || activeIndex < 0) return@LaunchedEffect
        val now = SystemClock.elapsedRealtime()
        if (now < manualPauseUntilMs) return@LaunchedEffect
        programmaticScrolling = now + 600L
        val targetItem = (activeIndex - 1).coerceAtLeast(0)
        runCatching { listState.animateScrollToItem(targetItem) }
    }

    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val pillShape = RoundedCornerShape(tokens.buttonRadius)

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header: author credit + ▲ Upvote button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 8.dp)
            ) {
                Text(
                    text = doc.authorUsername?.takeIf { it.isNotBlank() }?.let {
                        String.format(strings.lyricsByAuthor, it)
                    } ?: "Unheard Lyrics",
                    color = tokens.textMuted,
                    fontFamily = tokens.monoFont,
                    fontSize = 12.sp,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(pillShape)
                        .background(if (doc.userVoted) Color.White else Color.Transparent, pillShape)
                        .border(
                            BorderStroke(
                                width = if (isBrutal) 2.dp else 1.dp,
                                color = if (doc.userVoted) Color.White else tokens.borderStrong
                            ),
                            pillShape
                        )
                        .clickable(onClick = onToggleVote)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "▲ ${doc.votesCount}",
                        color = if (doc.userVoted) Color.Black else Color.White,
                        fontFamily = tokens.monoFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
            }

            if (lyricsState.voteNoticeRequired) {
                Text(
                    text = strings.lyricsVoteNeedAccount,
                    color = Color(0xFFFFB74D),
                    fontFamily = tokens.bodyFont,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 2.dp)
                )
            }

            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 40.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(
                    items = lines,
                    key = { idx, _ -> idx }
                ) { index, line ->
                    val isCurrent = !isSynced || index == activeIndex
                    val isPast = isSynced && activeIndex >= 0 && index < activeIndex

                    if (isSynced && line.words.isNotEmpty()) {
                        WordByWordLyricRow(
                            words = line.words,
                            isCurrentLine = isCurrent,
                            isPastLine = isPast,
                            liveTimeProvider = { liveTimeSec },
                            onWordTap = { word ->
                                manualPauseUntilMs = 0L
                                onSeekToMs((word.startTimeSec * 1000.0).toLong())
                            }
                        )
                    } else {
                        StandardLyricRow(
                            text = line.text,
                            isCurrentLine = isCurrent,
                            isPastLine = isPast,
                            isClickable = isSynced && line.timeSec != null,
                            onClick = {
                                line.timeSec?.let { sec ->
                                    manualPauseUntilMs = 0L
                                    onSeekToMs((sec * 1000.0).toLong())
                                }
                            }
                        )
                    }
                }
            }
        }

        if (isAutoScrollPaused && activeIndex >= 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 16.dp)
                    .clip(pillShape)
                    .background(Color.White, pillShape)
                    .border(BorderStroke(if (isBrutal) 2.dp else 0.dp, Color.Black), pillShape)
                    .clickable {
                        manualPauseUntilMs = 0L
                        scope.launch {
                            programmaticScrolling = SystemClock.elapsedRealtime() + 600L
                            runCatching {
                                listState.animateScrollToItem((activeIndex - 1).coerceAtLeast(0))
                            }
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text(
                    text = tokens.formatHeading(strings.lyricsResumeSync),
                    color = Color.Black,
                    fontFamily = tokens.headingFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                )
            }
        }
    }
}

@Composable
private fun StandardLyricRow(
    text: String,
    isCurrentLine: Boolean,
    isPastLine: Boolean,
    isClickable: Boolean,
    onClick: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val display = text.ifBlank { "♪" }

    Text(
        text = display,
        color = Color.White,
        fontFamily = tokens.headingFont,
        fontWeight = if (isCurrentLine) FontWeight.Bold else FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 31.sp,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = when {
                    isCurrentLine -> 1f
                    isPastLine -> 0.30f
                    else -> 0.38f
                }
                val s = if (isCurrentLine) 1f else 0.96f
                scaleX = s
                scaleY = s
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            }
            .let { mod ->
                if (isClickable) mod.clickable(onClick = onClick) else mod
            }
            .padding(vertical = 2.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordByWordLyricRow(
    words: List<LrcWord>,
    isCurrentLine: Boolean,
    isPastLine: Boolean,
    liveTimeProvider: () -> Double,
    onWordTap: (LrcWord) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.Start,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                val s = if (isCurrentLine) 1f else 0.96f
                scaleX = s
                scaleY = s
                alpha = if (isCurrentLine) 1f else if (isPastLine) 0.30f else 0.38f
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f)
            }
    ) {
        words.forEach { word ->
            WordSweepToken(
                word = word,
                isCurrentLine = isCurrentLine,
                liveTimeProvider = liveTimeProvider,
                onClick = { onWordTap(word) }
            )
        }
    }
}

@Composable
private fun WordSweepToken(
    word: LrcWord,
    isCurrentLine: Boolean,
    liveTimeProvider: () -> Double,
    onClick: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val label = if (word.text.endsWith(" ")) word.text else "${word.text} "

    // Base + progressive GPU clip sweep without re-laying out text!
    Box(
        modifier = Modifier
            .clickable(onClick = onClick)
            .graphicsLayer {
                if (isCurrentLine) {
                    val now = liveTimeProvider()
                    val active = now >= word.startTimeSec && now <= word.endTimeSec
                    translationY = if (active) -2.dp.toPx() else 0f
                }
            }
    ) {
        // Muted base layer
        Text(
            text = label,
            color = Color.White.copy(alpha = if (isCurrentLine) 0.34f else 0.85f),
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = 24.sp,
            lineHeight = 32.sp,
        )

        if (isCurrentLine) {
            // Highlight sweep layer clipped dynamically on GPU RenderNode draw pass
            Text(
                text = label,
                color = Color.White,
                fontFamily = tokens.headingFont,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                lineHeight = 32.sp,
                modifier = Modifier.drawWithContent {
                    val now = liveTimeProvider()
                    val span = (word.endTimeSec - word.startTimeSec).coerceAtLeast(0.05)
                    val fraction = ((now - word.startTimeSec) / span).toFloat().coerceIn(0f, 1f)
                    if (fraction > 0f) {
                        clipRect(right = size.width * fraction) {
                            this@drawWithContent.drawContent()
                        }
                    }
                }
            )
        }
    }
}
