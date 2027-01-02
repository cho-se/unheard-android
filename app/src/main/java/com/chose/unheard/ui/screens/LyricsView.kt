package com.chose.unheard.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.core.LyricDocument
import com.chose.unheard.core.LyricSourceProvider
import com.chose.unheard.core.LyricSyncKind
import com.chose.unheard.data.LyricsAlign
import com.chose.unheard.data.LyricsMode
import com.chose.unheard.data.LyricsWeight
import com.chose.unheard.data.MotionLevel
import com.chose.unheard.data.UiSettings
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.UnheardStrings
import com.chose.unheard.i18n.tr
import com.chose.unheard.playback.PlaybackUiState
import com.chose.unheard.ui.LyricsUiState
import com.chose.unheard.ui.TranslationState
import com.chose.unheard.ui.components.FocusBlur
import com.chose.unheard.ui.components.rememberFocusBlur
import com.chose.unheard.ui.components.verticalEdgeFade
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.rememberFrameClock
import com.chose.unheard.ui.theme.segment
import kotlin.math.abs
import kotlin.math.sin
import kotlinx.coroutines.delay

/** The list is this much taller than its window on each side, so lines still on their way are not cut. */
private val Overscan: Dp = 220.dp

private fun syncKindLabel(kind: LyricSyncKind, strings: UnheardStrings): String = when (kind) {
    LyricSyncKind.WORD_BY_WORD -> strings.lyricsSyncWordByWord
    LyricSyncKind.LINE_BY_LINE -> strings.lyricsSyncLineByLine
    LyricSyncKind.STATIC -> strings.lyricsSyncStatic
}

private fun UiSettings.textAlign(): TextAlign = when (lyricsAlign) {
    LyricsAlign.START -> TextAlign.Start
    LyricsAlign.CENTER -> TextAlign.Center
    LyricsAlign.END -> TextAlign.End
}

/** Horizontal point that stays still while a line grows. */
private fun UiSettings.pivotX(): Float = when (lyricsAlign) {
    LyricsAlign.START -> 0f
    LyricsAlign.CENTER -> 0.5f
    LyricsAlign.END -> 1f
}

@Composable
private fun lyricTextStyle(scale: Float = 1f): TextStyle {
    val ui = LocalUiSettings.current
    return TextStyle(
        color = Color.White,
        fontFamily = LocalUnheardTokens.current.headingFont,
        fontWeight = when (ui.lyricsWeight) {
            LyricsWeight.NORMAL -> FontWeight.Normal
            LyricsWeight.SEMIBOLD -> FontWeight.SemiBold
            LyricsWeight.BOLD -> FontWeight.Bold
        },
        fontSize = (ui.lyricsSize * scale).sp,
        lineHeight = (ui.lyricsSize * scale * 1.22f).sp,
        letterSpacing = (-0.02f * ui.lyricsSize * scale).sp,
        textAlign = ui.textAlign(),
    )
}

/** What the lyrics need to show a translation. [isAvailable] is false until the user connects an AI. */
@Immutable
internal class LyricsTranslation(
    val isAvailable: Boolean,
    val state: TranslationState,
    val request: (lines: List<String>, language: String) -> Unit,
)

@Composable
internal fun LyricsView(
    lyricsState: LyricsUiState,
    translation: LyricsTranslation,
    onReload: () -> Unit,
    livePlayback: () -> PlaybackUiState,
    accent: () -> Color,
    onSeekToMs: (Long) -> Unit,
    onToggleVote: () -> Unit,
    onSelectProvider: (LyricSourceProvider) -> Unit,
    modifier: Modifier = Modifier,
) {
    val ui = LocalUiSettings.current
    var showPanel by remember { mutableStateOf(false) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                // Without edges, or it would show as a box under the player's header.
                if (ui.lyricsBackdrop > 0f) {
                    drawRect(
                        Brush.verticalGradient(0f to Color.Transparent, 0.14f to Color.Black, 0.90f to Color.Black, 1f to Color.Transparent),
                        alpha = ui.lyricsBackdrop
                    )
                }
            }
    ) {
        val doc = lyricsState.document
        when {
            lyricsState.isLoading -> LyricsLoading()
            doc == null || doc.parsed.lines.isEmpty() -> LyricsEmpty(onReload)
            else -> LyricsStage(
                lyricsState = lyricsState,
                doc = doc,
                translation = translation,
                livePlayback = livePlayback,
                accent = accent,
                onSeekToMs = onSeekToMs,
                onToggleVote = onToggleVote,
                onSelectProvider = onSelectProvider,
                onOpenPanel = { showPanel = true }
            )
        }
        LyricsPanel(visible = showPanel, hasAi = translation.isAvailable, onClose = { showPanel = false })
    }
}

@Composable
private fun LyricsLoading() {
    val strings = LocalStrings.current
    val clock = rememberFrameClock { true }
    Column(
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier
            .padding(horizontal = 24.dp, vertical = 72.dp)
            .semantics { contentDescription = strings.lyricsLoading }
    ) {
        listOf(0.82f, 0.64f, 0.92f, 0.48f, 0.74f).forEachIndexed { i, width ->
            Box(
                Modifier
                    .fillMaxWidth(width)
                    .height(28.dp)
                    .graphicsLayer { alpha = 0.15f + 0.11f * sin(clock.floatValue * 3.2f - i * 0.7f) }
                    .background(Color.White, CircleShape)
            )
        }
    }
}

@Composable
private fun LyricsEmpty(onReload: () -> Unit) {
    val context = LocalContext.current
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    Column(
        verticalArrangement = Arrangement.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp)
    ) {
        Text(strings.lyricsEmptyTitle, style = MaterialTheme.typography.headlineMedium, color = tokens.textPrimary)
        Spacer(Modifier.height(8.dp))
        Text(strings.lyricsEmptySubtitle, style = MaterialTheme.typography.bodyLarge, color = tokens.textSecondary)
        Spacer(Modifier.height(20.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            BarPill(tr("Buscar otra vez", "Search again", "Buscar de novo", "Cari lagi", "Искать снова"), filled = true, onClick = onReload)
            BarPill(
                text = tr("Subirla a Unheard Lyrics", "Upload it to Unheard Lyrics", "Enviar ao Unheard Lyrics", "Unggah ke Unheard Lyrics", "Загрузить в Unheard Lyrics"),
                filled = false,
                onClick = {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://cho-se.github.io/unheard-lyrics/"))) }
                }
            )
        }
    }
}

@Composable
private fun LyricsStage(
    lyricsState: LyricsUiState,
    doc: LyricDocument,
    translation: LyricsTranslation,
    livePlayback: () -> PlaybackUiState,
    accent: () -> Color,
    onSeekToMs: (Long) -> Unit,
    onToggleVote: () -> Unit,
    onSelectProvider: (LyricSourceProvider) -> Unit,
    onOpenPanel: () -> Unit,
) {
    val ui = LocalUiSettings.current
    val synced = doc.parsed.isSynced && doc.syncKind != LyricSyncKind.STATIC
    val rows = remember(doc.parsed.lines, synced) {
        if (synced) buildLyricRows(doc.parsed.lines) else doc.parsed.lines.map { LyricRow(0.0, 0.0, it.text.trim()) }
    }

    val translating = ui.lyricsTranslate && translation.isAvailable
    val appLanguage = tr("Español", "English", "Português", "Bahasa Indonesia", "Русский")
    val language = ui.lyricsTranslateTo.ifBlank { appLanguage }
    LaunchedEffect(rows, translating, language) {
        if (translating) translation.request(rows.map { it.text }, language)
    }
    val translated = if (translating) translation.state.lines else emptyMap()

    // Advances only while audio plays. Read it from draw blocks or derived state, never in composition.
    val frame = rememberFrameClock { livePlayback().let { it.isPlaying && !it.isBuffering } }
    val offsetSec = ui.lyricsOffsetMs / 1000.0
    val now = remember(livePlayback, offsetSec) {
        {
            frame.floatValue
            livePlayback().interpolatedPositionSec(SystemClock.elapsedRealtime()) + offsetSec
        }
    }
    val seek: (Double) -> Unit = { sec -> onSeekToMs(((sec - offsetSec) * 1000.0).toLong().coerceAtLeast(0L)) }

    var paused by remember(doc.trackId, doc.provider) { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        when {
            !synced -> StaticLyrics(rows, translated)
            ui.lyricsMode == LyricsMode.FOCUS -> FocusLyrics(rows, translated, now, accent, seek)
            else -> FlowLyrics(
                key = "${doc.trackId}/${doc.provider}",
                rows = rows,
                translated = translated,
                now = now,
                accent = accent,
                paused = paused,
                onPausedChange = { paused = it },
                onSeek = seek
            )
        }

        LyricsBar(
            lyricsState = lyricsState,
            doc = doc,
            translation = translation,
            showResume = synced && paused && ui.lyricsMode == LyricsMode.FLOW,
            onResume = { paused = false },
            onToggleVote = onToggleVote,
            onSelectProvider = {
                paused = false
                onSelectProvider(it)
            },
            onOpenPanel = onOpenPanel,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

/**
 * Leftover travel of the last scroll. The list jumps to its new place at once and every line covers the
 * distance on its own layer, one after another from the top. No line is laid out again while it moves.
 */
@Stable
private class LyricWave {
    private val distance = mutableFloatStateOf(0f)
    private val time = mutableFloatStateOf(1f)
    private val head = mutableIntStateOf(0)
    private val stagger = mutableFloatStateOf(0f)

    fun offsetOf(index: Int): Float {
        val t = time.floatValue
        if (t >= 1f) return 0f
        val late = (index - head.intValue + 2).coerceIn(0, 7) * stagger.floatValue
        return distance.floatValue * (1f - UnheardMotion.Editorial.transform(segment(t, late, late + 1f - 7f * stagger.floatValue)))
    }

    /** Call right after the list has moved by [moved] px, in the same frame. */
    suspend fun run(moved: Float, index: Int, staggered: Boolean) {
        distance.floatValue = moved + offsetOf(index)
        head.intValue = index
        stagger.floatValue = if (staggered) 0.06f else 0f
        time.floatValue = 0f
        val millis = when (UnheardMotion.level) {
            MotionLevel.FULL -> if (staggered) 950 else 560
            MotionLevel.FAST -> 480
            MotionLevel.MINIMAL -> 90
        }
        animate(0f, 1f, animationSpec = tween(millis, easing = LinearEasing)) { value, _ -> time.floatValue = value }
    }

    /** Finishes a run that was cut short, or its lines would stay out of place. */
    suspend fun settle() {
        animate(time.floatValue, 1f, animationSpec = tween(220, easing = LinearEasing)) { value, _ -> time.floatValue = value }
    }
}

@Composable
private fun FlowLyrics(
    key: Any,
    rows: List<LyricRow>,
    translated: Map<String, String>,
    now: () -> Double,
    accent: () -> Color,
    paused: Boolean,
    onPausedChange: (Boolean) -> Unit,
    onSeek: (Double) -> Unit,
) {
    val ui = LocalUiSettings.current
    val density = LocalDensity.current
    val listState = remember(key) { LazyListState() }
    val wave = remember(key) { LyricWave() }
    val overscanPx = with(density) { Overscan.toPx() }
    val blur = rememberFocusBlur(maxRadius = 5.dp, edge = TileMode.Decal)
    val style = lyricTextStyle()
    val setPaused by rememberUpdatedState(onPausedChange)

    val active by remember(rows, now) { derivedStateOf { activeRowAt(rows, now()) } }

    // A finger on the list wins at once: the drag cancels the running scroll and holds auto-scroll off.
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged, paused) {
        if (dragged) {
            setPaused(true)
        } else if (paused) {
            delay(4_000L)
            setPaused(false)
        }
    }

    var anchored by remember(key) { mutableStateOf(false) }
    val measuredWith = remember(key) { intArrayOf(0) }
    LaunchedEffect(key, active, paused, ui.lyricsFocus, translated.size) {
        if (paused) {
            wave.settle()
            return@LaunchedEffect
        }
        val target = active.coerceAtLeast(0)
        // The first layout must exist before measuring against it, and a translation makes every line taller.
        if (!anchored || measuredWith[0] != translated.size) withFrameNanos { }
        measuredWith[0] = translated.size
        val layout = listState.layoutInfo
        val window = layout.viewportSize.height - overscanPx * 2f
        val focusLine = overscanPx + window * ui.lyricsFocus
        val line = layout.visibleItemsInfo.firstOrNull { it.index == target }
        if (anchored && line != null) {
            val moved = listState.scrollBy(line.offset + layout.beforeContentPadding - focusLine)
            wave.run(moved, target, staggered = ui.lyricsWave)
        } else {
            val forward = target >= listState.firstVisibleItemIndex
            listState.scrollToItem(target, (layout.beforeContentPadding - focusLine).toInt())
            val arrival = if (anchored) window * 0.25f * (if (forward) 1f else -1f) else 0f
            anchored = true
            if (arrival != 0f) wave.run(arrival, target, staggered = ui.lyricsWave)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            // Also keeps the taller list from taking the touches of the controls above and below.
            .clipToBounds()
            .verticalEdgeFade(top = 56.dp, bottom = 130.dp)
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = Overscan + 72.dp, bottom = Overscan + 420.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp * ui.lyricsSpacing),
            modifier = Modifier
                .fillMaxSize()
                .layout { measurable, constraints ->
                    val extra = Overscan.roundToPx()
                    val tall = constraints.maxHeight + extra * 2
                    val placeable = measurable.measure(constraints.copy(minHeight = tall, maxHeight = tall))
                    layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, -extra) }
                }
        ) {
            itemsIndexed(items = rows, key = { index, _ -> index }) { index, row ->
                LyricRowView(
                    row = row,
                    translation = translated.under(row),
                    distance = if (active < 0) index + 1 else index - active,
                    now = now,
                    accent = accent,
                    style = style,
                    blur = blur.takeIf { ui.lyricsBlur && !paused },
                    lift = { wave.offsetOf(index) },
                    onSeek = {
                        setPaused(false)
                        onSeek(it)
                    }
                )
            }
        }
    }
}

/** One line at a time, as large as it fits, with a hint of the next one. */
@Composable
private fun FocusLyrics(
    rows: List<LyricRow>,
    translated: Map<String, String>,
    now: () -> Double,
    accent: () -> Color,
    onSeek: (Double) -> Unit,
) {
    val active by remember(rows, now) { derivedStateOf { activeRowAt(rows, now()) } }
    val style = lyricTextStyle(scale = 1.28f)
    val hint = lyricTextStyle(scale = 0.62f)
    val themeStyle = LocalUnheardTokens.current.style

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(start = 24.dp, end = 24.dp, bottom = 72.dp)
    ) {
        AnimatedContent(
            targetState = active,
            transitionSpec = {
                val dir = if (targetState >= initialState) 1 else -1
                ContentTransform(
                    slideInVertically(UnheardMotion.expand(themeStyle)) { it * dir / 3 } +
                        fadeIn(UnheardMotion.fade(320)) + scaleIn(UnheardMotion.expand(themeStyle), initialScale = 0.90f),
                    slideOutVertically(UnheardMotion.fade(300)) { -it * dir / 3 } +
                        fadeOut(UnheardMotion.fade(200)) + scaleOut(UnheardMotion.fade(300), targetScale = 1.06f),
                    sizeTransform = null
                )
            },
            contentAlignment = Alignment.Center,
            label = "lyric_focus"
        ) { index ->
            Column(Modifier.fillMaxWidth()) {
                rows.getOrNull(index)?.let {
                    LyricRowView(row = it, translation = translated.under(it), distance = 0, now = now, accent = accent, style = style, onSeek = onSeek)
                }
                val next = rows.getOrNull(index + 1)
                if (next != null && !next.isBreak) {
                    Spacer(Modifier.height(28.dp))
                    BasicText(
                        text = next.text,
                        style = hint,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = 0.42f }
                    )
                }
            }
        }
    }
}

@Composable
private fun StaticLyrics(rows: List<LyricRow>, translated: Map<String, String>) {
    val ui = LocalUiSettings.current
    val style = lyricTextStyle(scale = 0.74f)
    LazyColumn(
        state = rememberLazyListState(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp * ui.lyricsSpacing),
        modifier = Modifier
            .fillMaxSize()
            .verticalEdgeFade(top = 40.dp, bottom = 110.dp)
    ) {
        itemsIndexed(items = rows, key = { index, _ -> index }) { _, row ->
            if (row.text.isEmpty()) Spacer(Modifier.height(14.dp)) else Column {
                BasicText(
                    text = row.text,
                    style = style,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer { alpha = 0.92f }
                )
                translated.under(row)?.let { TranslatedLine(it, style) }
            }
        }
    }
}

/** Translation to show under a line, unless it says the same as the line. */
private fun Map<String, String>.under(row: LyricRow): String? =
    this[row.text]?.takeUnless { it.equals(row.text, ignoreCase = true) }

@Composable
private fun TranslatedLine(text: String, original: TextStyle) {
    BasicText(
        text = text,
        style = original.copy(
            fontSize = original.fontSize * 0.56f,
            lineHeight = original.fontSize * 0.74f,
            letterSpacing = 0.sp,
            fontWeight = FontWeight.Normal,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .graphicsLayer { alpha = 0.78f }
    )
}

/**
 * A line is one text node, with its [translation] below. While it is active its sung part is painted over the dim one with a soft edge,
 * from the positions the text layout already knows, so nothing but this node's own drawing is repeated.
 * [distance] counts lines from the active one: negative for the ones already sung.
 */
@Composable
private fun LyricRowView(
    row: LyricRow,
    distance: Int,
    now: () -> Double,
    accent: () -> Color,
    style: TextStyle,
    onSeek: (Double) -> Unit,
    translation: String? = null,
    blur: FocusBlur? = null,
    lift: () -> Float = { 0f },
) {
    val ui = LocalUiSettings.current
    val haptics = LocalHapticFeedback.current
    val themeStyle = LocalUnheardTokens.current.style
    val isActive = distance == 0
    val focus = animateFloatAsState(if (isActive) 1f else 0f, UnheardMotion.expand(themeStyle), label = "lyric_focus")
    // Sung lines fade faster than the ones to come, which is where the eye goes next.
    val rest = ui.lyricsDim * when {
        distance < 0 -> 0.72f
        else -> (1.15f - 0.09f * distance).coerceAtLeast(0.55f)
    }
    val restAlpha = animateFloatAsState(rest.coerceIn(0.06f, 1f), UnheardMotion.fade(400), label = "lyric_rest")
    val pivot = ui.pivotX()

    val layer = Modifier
        .fillMaxWidth()
        .graphicsLayer {
            val f = focus.value
            alpha = lerpFloat(restAlpha.value, 1f, f).coerceIn(0f, 1f)
            val s = lerpFloat(0.93f, 1f, f)
            scaleX = s
            scaleY = s
            transformOrigin = TransformOrigin(pivot, 0.5f)
            translationY = lift()
            renderEffect = blur?.at(if (isActive) 0f else (abs(distance) / 4f))
            // Glyphs do not overlap, so the alpha needs no buffer of its own.
            if (renderEffect == null) compositingStrategy = CompositingStrategy.ModulateAlpha
        }

    if (row.isBreak) {
        BreakDots(row, isActive, now, accent.takeIf { ui.lyricsAccent }, pivot, layer)
        return
    }

    val layout = remember(row, style) { mutableStateOf<TextLayoutResult?>(null) }
    val seek by rememberUpdatedState(onSeek)
    fun jump(toSec: Double) {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        seek(toSec)
    }

    Column(layer) {
        BasicText(
            text = row.text,
            style = style,
            onTextLayout = { layout.value = it },
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (!ui.lyricsTapSeek) Modifier else Modifier
                        .semantics { onClick { jump(row.startSec); true } }
                        .pointerInput(row) {
                            detectTapGestures { at ->
                                val text = layout.value
                                val words = row.words
                                jump(
                                    if (text != null && words != null) {
                                        words.startSec[words.wordOf(text.getOffsetForPosition(at))]
                                    } else {
                                        row.startSec
                                    }
                                )
                            }
                        }
                )
                .drawWithContent {
                    val text = layout.value
                    val f = focus.value.coerceIn(0f, 1f)
                    if (f <= 0.01f || text == null) {
                        drawContent()
                        return@drawWithContent
                    }
                    val bright = if (ui.lyricsAccent) accent() else Color.White
                    val glow = if (ui.lyricsGlow) Shadow(bright.copy(alpha = 0.55f * f), Offset.Zero, 18.dp.toPx()) else null
                    if (row.words == null) {
                        drawText(text, color = lerp(Color.White, bright, f), shadow = glow)
                    } else {
                        drawText(text, color = Color.White, alpha = lerpFloat(1f, ui.lyricsDim.coerceAtLeast(0.25f), f))
                        drawSung(text, row.words, if (isActive) now() else Double.MAX_VALUE, bright, f, glow)
                    }
                }
        )
        if (translation != null) TranslatedLine(translation, style)
    }
}

/** Paints everything up to the current word, and the word itself up to where the voice is. */
private fun DrawScope.drawSung(
    text: TextLayoutResult,
    words: WordTiming,
    sec: Double,
    color: Color,
    alpha: Float,
    glow: Shadow?,
) {
    val word = words.wordAt(sec)
    if (word < 0 || text.layoutInput.text.isEmpty()) return
    val from = words.from[word]
    val last = (words.until[word] - 1).coerceIn(0, text.layoutInput.text.length - 1)
    val span = (words.endSec[word] - words.startSec[word]).coerceAtLeast(0.05)
    val sung = ((sec - words.startSec[word]) / span).toFloat().coerceIn(0f, 1f)
    if (word == words.from.lastIndex && sung >= 1f) {
        drawText(text, color = color, alpha = alpha, shadow = glow)
        return
    }

    val line = text.getLineForOffset(last)
    val top = text.getLineTop(line)
    if (line > 0) {
        clipRect(left = -size.width, top = -size.height, right = size.width * 2f, bottom = top) {
            drawText(text, color = color, alpha = alpha, shadow = glow)
        }
    }
    val startBox = text.getBoundingBox(from.coerceAtMost(last))
    val left = if (text.getLineForOffset(from.coerceAtMost(last)) == line) startBox.left else text.getLineLeft(line)
    val x = lerpFloat(left, text.getBoundingBox(last).right, sung)
    val edge = 16.dp.toPx()
    clipRect(left = -size.width, top = top, right = x + edge, bottom = text.getLineBottom(line)) {
        drawText(
            text,
            brush = Brush.horizontalGradient(
                listOf(color, color.copy(alpha = 0f)),
                startX = x - edge * (1f - sung).coerceAtMost(0.5f),
                endX = x + edge * 0.75f
            ),
            alpha = alpha,
            shadow = glow
        )
    }
}

/** Three dots that breathe and fill one by one until the voice comes back. */
@Composable
private fun BreakDots(
    row: LyricRow,
    isActive: Boolean,
    now: () -> Double,
    accent: (() -> Color)?,
    pivot: Float,
    modifier: Modifier,
) {
    val clock = rememberFrameClock { isActive }
    val open = animateFloatAsState(
        if (isActive) 1f else 0f,
        UnheardMotion.expand(LocalUnheardTokens.current.style),
        label = "lyric_dots"
    )
    Canvas(modifier.height(30.dp)) {
        val color = accent?.invoke() ?: Color.White
        val r = 6.dp.toPx() * lerpFloat(0.6f, 1f, open.value)
        val gap = r * 3.6f
        val width = gap * 2f + r * 2f
        val left = (size.width - width) * pivot + r
        val done = if (isActive) {
            ((now() - row.startSec) / (row.endSec - row.startSec).coerceAtLeast(0.1)).toFloat().coerceIn(0f, 1f)
        } else {
            0f
        }
        val breath = 1f + 0.14f * sin(clock.floatValue * 2.6f) * open.value
        for (i in 0 until 3) {
            val fill = segment(done, i / 3f, (i + 1) / 3f)
            drawCircle(color, r * breath, Offset(left + gap * i, size.height / 2f), alpha = lerpFloat(0.35f, 1f, fill))
        }
    }
}

/** Floating bar with the source of the lyrics, the vote and the style button. */
@Composable
private fun LyricsBar(
    lyricsState: LyricsUiState,
    doc: LyricDocument,
    translation: LyricsTranslation,
    showResume: Boolean,
    onResume: () -> Unit,
    onToggleVote: () -> Unit,
    onSelectProvider: (LyricSourceProvider) -> Unit,
    onOpenPanel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val showInfo = LocalUiSettings.current.lyricsInfoBar
    val several = lyricsState.alternatives.size > 1
    val isUnheard = doc.provider == LyricSourceProvider.UNHEARD
    var picking by remember(lyricsState.trackId) { mutableStateOf(false) }
    val styleLabel = tr("Estilo de la letra", "Lyrics style", "Estilo da letra", "Gaya lirik", "Стиль текста")

    Column(
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        AnimatedVisibility(
            visible = showResume,
            enter = fadeIn(UnheardMotion.fade()) + scaleIn(UnheardMotion.micro(tokens.style), initialScale = 0.8f),
            exit = fadeOut(UnheardMotion.fade(120)) + scaleOut(UnheardMotion.fade(160), targetScale = 0.9f),
            modifier = Modifier.align(Alignment.CenterHorizontally)
        ) {
            BarPill(strings.lyricsResumeSync, filled = true, onClick = onResume)
        }

        if (isUnheard && lyricsState.voteNoticeRequired) {
            Text(
                text = strings.lyricsVoteNeedAccount,
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFFFCB80),
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        val ui = LocalUiSettings.current
        val update = LocalUpdateUi.current
        val translating = ui.lyricsTranslate && translation.isAvailable
        translation.state.problem?.takeIf { translating }?.let { problem ->
            Text(
                text = problem.message(),
                style = MaterialTheme.typography.bodyMedium,
                color = Color(0xFFFFCB80),
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }

        AnimatedVisibility(
            visible = showInfo && picking && several,
            enter = expandVertically(UnheardMotion.expand(tokens.style), expandFrom = Alignment.Bottom) + fadeIn(UnheardMotion.fade()),
            exit = shrinkVertically(UnheardMotion.fade(200), shrinkTowards = Alignment.Bottom) + fadeOut(UnheardMotion.fade(120))
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                lyricsState.alternatives.forEach { alt ->
                    BarPill(
                        text = "${alt.providerName}, ${syncKindLabel(alt.syncKind, strings).lowercase()}",
                        filled = alt.provider == doc.provider,
                        onClick = {
                            onSelectProvider(alt.provider)
                            picking = false
                        }
                    )
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                if (showInfo) {
                    val author = doc.authorUsername?.takeIf { isUnheard && it.isNotBlank() }
                    BarPill(
                        text = buildString {
                            append(doc.providerName)
                            if (author != null) append(' ').append(String.format(strings.lyricsByAuthor, author))
                            if (several) append(if (picking) "  ▾" else "  ▴")
                        },
                        filled = false,
                        onClick = if (several) ({ picking = !picking }) else null,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (isUnheard) {
                        Spacer(Modifier.width(8.dp))
                        BarPill("▲ ${doc.votesCount}", filled = doc.userVoted, onClick = onToggleVote)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            if (translation.isAvailable) {
                val translateLabel = tr("Traducir la letra", "Translate lyrics", "Traduzir a letra", "Terjemahkan lirik", "Перевести текст")
                BarPill(
                    text = if (translating && translation.state.isLoading) "文A…" else "文A",
                    filled = translating,
                    onClick = { update { it.copy(lyricsTranslate = !translating) } },
                    modifier = Modifier.semantics { contentDescription = translateLabel }
                )
                Spacer(Modifier.width(8.dp))
            }
            BarPill(
                text = "Aa",
                filled = false,
                onClick = onOpenPanel,
                modifier = Modifier.semantics { contentDescription = styleLabel }
            )
        }
    }
}

@Composable
private fun BarPill(text: String, filled: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier) {
    val tokens = LocalUnheardTokens.current
    val haptics = LocalHapticFeedback.current
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .height(44.dp)
            .clip(CircleShape)
            .background(if (filled) tokens.primaryFill else Color.Black.copy(alpha = 0.46f))
            .then(
                if (onClick == null) Modifier else Modifier.clickable(role = Role.Button) {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                }
            )
            .padding(horizontal = 16.dp)
    ) {
        Text(
            text = text,
            color = if (filled) tokens.onPrimaryFill else tokens.textPrimary,
            fontFamily = tokens.headingFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Lyrics settings over the lower half, so every change can be seen on the lines above it. */
@Composable
private fun LyricsPanel(visible: Boolean, hasAi: Boolean, onClose: () -> Unit) {
    val tokens = LocalUnheardTokens.current
    BackHandler(enabled = visible, onBack = onClose)
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(UnheardMotion.expand(tokens.style)) { it } + fadeIn(UnheardMotion.fade(160)),
        exit = slideOutVertically(UnheardMotion.fade(220)) { it } + fadeOut(UnheardMotion.fade(220))
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .weight(0.42f)
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures { onClose() } }
            )
            Column(
                Modifier
                    .weight(0.58f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = tokens.cardRadius, topEnd = tokens.cardRadius))
                    .background(tokens.navSurface.copy(alpha = 0.97f))
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)
                ) {
                    Text(
                        text = tr("Estilo de la letra", "Lyrics style", "Estilo da letra", "Gaya lirik", "Стиль текста"),
                        style = MaterialTheme.typography.titleLarge,
                        color = tokens.textPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    BarPill(tr("Listo", "Done", "Pronto", "Selesai", "Готово"), filled = true, onClick = onClose)
                }
                Column(
                    Modifier
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp)
                ) {
                    if (hasAi) TranslationSettings()
                    LyricsSettingsPanel()
                }
            }
        }
    }
}

/** Two invented lines on a loop, drawn by the real renderer with the user's current settings. */
@Composable
internal fun LyricsPreview() {
    val tokens = LocalUnheardTokens.current
    val ui = LocalUiSettings.current
    val clock = rememberFrameClock { true }
    val now = remember { { (clock.floatValue % 6f).toDouble() } }
    val first = tr("Así se verá tu música", "This is how your music will look", "Assim ficará sua música", "Begini tampilan musikmu", "Так будет выглядеть музыка")
    val second = tr("palabra por palabra", "word by word", "palavra por palavra", "kata demi kata", "слово за словом")
    val rows = remember(first, second) { listOf(previewRow(first, 0.0), previewRow(second, 3.0)) }
    val active by remember(rows) { derivedStateOf { activeRowAt(rows, now()) } }
    val style = lyricTextStyle()
    Column(
        verticalArrangement = Arrangement.spacedBy(20.dp * ui.lyricsSpacing),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(tokens.cardRadius))
            .background(tokens.cardSelectedSurface)
            .drawBehind { drawRect(Color.Black, alpha = ui.lyricsBackdrop) }
            .padding(20.dp)
    ) {
        rows.forEachIndexed { index, row ->
            LyricRowView(row, index - active, now, { tokens.primaryFill }, style, onSeek = {})
        }
    }
}

private fun previewRow(text: String, startSec: Double): LyricRow {
    val parts = text.split(' ')
    val step = 2.6 / parts.size
    val from = IntArray(parts.size)
    var at = 0
    parts.forEachIndexed { i, part ->
        from[i] = at
        at += part.length + 1
    }
    return LyricRow(
        startSec = startSec,
        endSec = startSec + 3.0,
        text = text,
        words = WordTiming(
            from = from,
            until = IntArray(parts.size) { from[it] + parts[it].length },
            startSec = DoubleArray(parts.size) { startSec + it * step },
            endSec = DoubleArray(parts.size) { startSec + (it + 1) * step }
        )
    )
}
