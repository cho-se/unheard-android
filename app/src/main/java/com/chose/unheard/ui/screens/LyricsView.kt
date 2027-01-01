package com.chose.unheard.ui.screens

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.core.LrcLine
import com.chose.unheard.core.LrcWord
import com.chose.unheard.core.LyricSourceProvider
import com.chose.unheard.core.LyricSyncKind
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.UnheardStrings
import com.chose.unheard.playback.PlaybackUiState
import com.chose.unheard.ui.LyricsUiState
import com.chose.unheard.ui.components.verticalEdgeFade
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.rememberFrameClock
import kotlinx.coroutines.delay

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

private fun syncKindLabel(kind: LyricSyncKind, strings: UnheardStrings): String = when (kind) {
    LyricSyncKind.WORD_BY_WORD -> strings.lyricsSyncWordByWord
    LyricSyncKind.LINE_BY_LINE -> strings.lyricsSyncLineByLine
    LyricSyncKind.STATIC -> strings.lyricsSyncStatic
}

/**
 * Groups consecutive syllable tokens (e.g. `"e"` + `"nough"`) into non-breaking visual words
 * so `FlowRow` wraps strictly between whole words while preserving 60fps per-syllable sweep.
 */
private fun clusterSyllableWords(words: List<LrcWord>): List<List<LrcWord>> {
    if (words.isEmpty()) return emptyList()
    val clusters = ArrayList<MutableList<LrcWord>>()
    for (word in words) {
        val startsWithSpace = word.text.startsWith(" ")
        val prevEndedWithSpace = clusters.lastOrNull()?.lastOrNull()?.text?.endsWith(" ") == true
        if (clusters.isEmpty() || startsWithSpace || prevEndedWithSpace) {
            clusters.add(mutableListOf(word))
        } else {
            clusters.last().add(word)
        }
    }
    return clusters
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LyricsView(
    lyricsState: LyricsUiState,
    livePlayback: () -> PlaybackUiState,
    onSeekToMs: (Long) -> Unit,
    onToggleVote: () -> Unit,
    onSelectProvider: (LyricSourceProvider) -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val haptics = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    var showProviderPicker by remember(lyricsState.trackId) { mutableStateOf(false) }

    // Advances only while audio plays. Read it from draw blocks or derived state, never in composition.
    val frame = rememberFrameClock { livePlayback().let { it.isPlaying && !it.isBuffering } }
    val liveTimeSec = remember(livePlayback) {
        {
            frame.floatValue
            livePlayback().interpolatedPositionSec(SystemClock.elapsedRealtime())
        }
    }

    if (lyricsState.isLoading) {
        Box(contentAlignment = Alignment.Center, modifier = modifier.fillMaxSize()) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(28.dp)
                )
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
                    text = strings.lyricsEmptyTitle,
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
    val isSynced = doc.parsed.isSynced && doc.syncKind != LyricSyncKind.STATIC
    val hasMultipleProviders = lyricsState.alternatives.size > 1
    val isUnheardSource = doc.provider == LyricSourceProvider.UNHEARD

    // Reset scroll cleanly when user switches to static lyrics or changes song
    LaunchedEffect(doc.trackId, doc.provider) {
        if (!isSynced) {
            runCatching { listState.scrollToItem(0) }
        }
    }

    val activeIndex by remember(lines, isSynced) {
        derivedStateOf {
            if (isSynced) binarySearchActiveLine(lines, liveTimeSec()) else -1
        }
    }

    // A finger on the list wins at once: the drag cancels the running scroll and holds auto-scroll off.
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var autoScrollPaused by remember(doc.trackId, doc.provider) { mutableStateOf(false) }
    LaunchedEffect(isDragged) {
        if (isDragged) {
            autoScrollPaused = true
        } else if (autoScrollPaused) {
            delay(4_000L)
            autoScrollPaused = false
        }
    }

    var hasAnchored by remember(doc.trackId, doc.provider) { mutableStateOf(false) }
    LaunchedEffect(activeIndex, autoScrollPaused, doc.provider) {
        if (!isSynced || activeIndex < 0 || autoScrollPaused) return@LaunchedEffect
        if (!hasAnchored) withFrameNanos { } // the first layout must exist before measuring against it
        val layout = listState.layoutInfo
        val focusLine = (layout.viewportSize.height * 0.30f).toInt()
        val visible = layout.visibleItemsInfo.firstOrNull { it.index == activeIndex }
        when {
            !hasAnchored -> listState.scrollToItem(activeIndex, -focusLine + layout.beforeContentPadding)
            visible != null -> listState.animateScrollBy(
                value = (visible.offset + layout.beforeContentPadding - focusLine).toFloat(),
                animationSpec = tween(520, easing = UnheardMotion.Editorial)
            )
            else -> listState.animateScrollToItem(activeIndex, -focusLine + layout.beforeContentPadding)
        }
        hasAnchored = true
    }

    val pillShape = RoundedCornerShape(if (tokens.isExpressive) 999.dp else 10.dp)

    val syncBadgeText = buildString {
        append(doc.providerName)
        append(" · ")
        append(syncKindLabel(doc.syncKind, strings))
        if (isUnheardSource && !doc.authorUsername.isNullOrBlank()) {
            append(" · ")
            append(String.format(strings.lyricsByAuthor, doc.authorUsername))
        }
        if (hasMultipleProviders) {
            append(if (showProviderPicker) " ▴" else " ▾")
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar: Discreet Provider · SyncType pill (clickable when >1 source) + ▲ Upvote (Unheard only)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(pillShape)
                        .background(
                            color = when {
                                showProviderPicker -> Color.White.copy(alpha = 0.14f)
                                tokens.isExpressive -> Color.White.copy(alpha = 0.07f)
                                else -> Color.Transparent
                            },
                            shape = pillShape
                        )
                        .border(
                            BorderStroke(
                                width = 0.75.dp,
                                color = Color.White.copy(alpha = if (hasMultipleProviders) 0.45f else 0.16f)
                            ),
                            pillShape
                        )
                        .let { mod ->
                            if (hasMultipleProviders) {
                                mod.clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    showProviderPicker = !showProviderPicker
                                }
                            } else {
                                mod
                            }
                        }
                        .padding(horizontal = 11.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = syncBadgeText,
                        color = tokens.textSecondary,
                        fontFamily = tokens.monoFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }

                // ▲ Upvote button is strictly visible ONLY when active lyric is from Unheard Lyrics
                if (isUnheardSource) {
                    Spacer(Modifier.size(10.dp))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(pillShape)
                            .background(if (doc.userVoted) Color.White else Color.Transparent, pillShape)
                            .border(
                                BorderStroke(
                                    width = 1.dp,
                                    color = if (doc.userVoted) Color.White else tokens.borderStrong
                                ),
                                pillShape
                            )
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleVote()
                            }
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
            }

            // Expandable 1-tap provider selector when multiple services returned lyrics
            AnimatedVisibility(
                visible = showProviderPicker && hasMultipleProviders,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                ) {
                    lyricsState.alternatives.forEach { alt ->
                        val selected = alt.provider == doc.provider
                        Box(
                            modifier = Modifier
                                .clip(pillShape)
                                .background(
                                    if (selected) Color.White else Color.Black.copy(alpha = 0.45f),
                                    pillShape
                                )
                                .border(
                                    BorderStroke(
                                        width = 1.dp,
                                        color = if (selected) Color.White else tokens.borderStrong
                                    ),
                                    pillShape
                                )
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    autoScrollPaused = false
                                    onSelectProvider(alt.provider)
                                    showProviderPicker = false
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "${alt.providerName} · ${syncKindLabel(alt.syncKind, strings)}",
                                color = if (selected) Color.Black else Color.White,
                                fontFamily = tokens.monoFont,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                fontSize = 11.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (isUnheardSource && lyricsState.voteNoticeRequired) {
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
                contentPadding = if (isSynced) {
                    PaddingValues(start = 24.dp, end = 24.dp, top = 48.dp, bottom = 260.dp)
                } else {
                    PaddingValues(horizontal = 26.dp, vertical = 26.dp)
                },
                verticalArrangement = Arrangement.spacedBy(if (isSynced) 20.dp else 13.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .verticalEdgeFade(top = 44.dp, bottom = 88.dp)
            ) {
                itemsIndexed(
                    items = lines,
                    key = { idx, _ -> "${doc.provider.name}_$idx" }
                ) { index, line ->
                    if (!isSynced) {
                        StaticLyricRow(text = line.text)
                    } else {
                        val isCurrent = index == activeIndex
                        val isPast = activeIndex >= 0 && index < activeIndex

                        if (line.words.isNotEmpty()) {
                            WordByWordLyricRow(
                                words = line.words,
                                isCurrentLine = isCurrent,
                                isPastLine = isPast,
                                liveTimeProvider = liveTimeSec,
                                onWordTap = { word ->
                                    autoScrollPaused = false
                                    onSeekToMs((word.startTimeSec * 1000.0).toLong())
                                }
                            )
                        } else {
                            StandardLyricRow(
                                text = line.text,
                                isCurrentLine = isCurrent,
                                isPastLine = isPast,
                                isClickable = line.timeSec != null,
                                onClick = {
                                    line.timeSec?.let { sec ->
                                        autoScrollPaused = false
                                        onSeekToMs((sec * 1000.0).toLong())
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }

        if (isSynced && autoScrollPaused && activeIndex >= 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 20.dp, bottom = 16.dp)
                    .clip(pillShape)
                    .background(Color.White, pillShape)
                    .clickable {
                        autoScrollPaused = false
                    }
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text(
                    text = strings.lyricsResumeSync,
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
private fun StaticLyricRow(text: String) {
    val tokens = LocalUnheardTokens.current
    val trimmed = text.trim()
    if (trimmed.isEmpty()) {
        Spacer(Modifier.height(10.dp))
        return
    }
    Text(
        text = trimmed,
        color = Color.White.copy(alpha = 0.90f),
        fontFamily = tokens.bodyFont,
        fontWeight = FontWeight.Medium,
        fontSize = 18.sp,
        lineHeight = 27.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth()
    )
}

/** Focus of a line by scale and opacity only: blurring each row would stall the Unisoc T606 GPU. */
@Composable
private fun Modifier.lyricFocus(isCurrentLine: Boolean, isPastLine: Boolean): Modifier {
    val style = LocalUnheardTokens.current.style
    val focus = animateFloatAsState(
        targetValue = if (isCurrentLine) 1f else 0f,
        animationSpec = UnheardMotion.expand(style),
        label = "lyric_focus"
    )
    val restAlpha = if (isPastLine) 0.30f else 0.42f
    return graphicsLayer {
        alpha = lerpFloat(restAlpha, 1f, focus.value).coerceIn(0f, 1f)
        val s = lerpFloat(0.94f, 1f, focus.value)
        scaleX = s
        scaleY = s
        transformOrigin = TransformOrigin(0f, 0.5f)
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
        fontWeight = FontWeight.Bold,
        fontSize = if (tokens.isExpressive) 28.sp else 24.sp,
        lineHeight = if (tokens.isExpressive) 35.sp else 31.sp,
        modifier = Modifier
            .fillMaxWidth()
            .lyricFocus(isCurrentLine, isPastLine)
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
    val clusters = remember(words) { clusterSyllableWords(words) }

    FlowRow(
        horizontalArrangement = Arrangement.Start,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .fillMaxWidth()
            .lyricFocus(isCurrentLine, isPastLine)
    ) {
        clusters.forEachIndexed { clusterIdx, cluster ->
            val isLastCluster = clusterIdx == clusters.lastIndex
            Row(verticalAlignment = Alignment.CenterVertically) {
                cluster.forEachIndexed { tokenIdx, word ->
                    val isLastInCluster = tokenIdx == cluster.lastIndex
                    val displayLabel = if (isLastInCluster && !isLastCluster && !word.text.endsWith(" ")) {
                        "${word.text} "
                    } else {
                        word.text
                    }
                    WordSweepToken(
                        word = word,
                        displayLabel = displayLabel,
                        isCurrentLine = isCurrentLine,
                        liveTimeProvider = liveTimeProvider,
                        onClick = { onWordTap(word) }
                    )
                }
            }
        }
    }
}

@Composable
private fun WordSweepToken(
    word: LrcWord,
    displayLabel: String,
    isCurrentLine: Boolean,
    liveTimeProvider: () -> Double,
    onClick: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current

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
        Text(
            text = displayLabel,
            color = Color.White.copy(alpha = if (isCurrentLine) 0.34f else 0.85f),
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.Bold,
            fontSize = if (tokens.isExpressive) 28.sp else 24.sp,
            lineHeight = if (tokens.isExpressive) 36.sp else 32.sp,
        )

        if (isCurrentLine) {
            Text(
                text = displayLabel,
                color = Color.White,
                fontFamily = tokens.headingFont,
                fontWeight = FontWeight.Bold,
                fontSize = if (tokens.isExpressive) 28.sp else 24.sp,
                lineHeight = if (tokens.isExpressive) 36.sp else 32.sp,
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
