package com.chose.unheard.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.chose.unheard.core.Track
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.CoverShape
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.tr
import com.chose.unheard.playback.PlaybackUiState
import com.chose.unheard.ui.components.ChevronDownGlyph
import com.chose.unheard.ui.components.FavoriteButton
import com.chose.unheard.ui.components.GlassBackdrop
import com.chose.unheard.ui.components.IconTapTarget
import com.chose.unheard.ui.components.LocalAppActions
import com.chose.unheard.ui.components.LyricsGlyph
import com.chose.unheard.ui.components.MoreGlyph
import com.chose.unheard.ui.components.MorphingPlayButton
import com.chose.unheard.ui.components.PlayPauseGlyph
import com.chose.unheard.ui.components.PlusGlyph
import com.chose.unheard.ui.components.QueueGlyph
import com.chose.unheard.ui.components.RepeatGlyph
import com.chose.unheard.ui.components.ShaderPalette
import com.chose.unheard.ui.components.ShuffleGlyph
import com.chose.unheard.ui.components.SizedArtworkImage
import com.chose.unheard.ui.components.SlidingSegmentedControl
import com.chose.unheard.ui.components.SoftArtwork
import com.chose.unheard.ui.components.glassAmbient
import com.chose.unheard.ui.components.glassSource
import com.chose.unheard.ui.components.liquidGlass
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.segment
import com.chose.unheard.ui.theme.themedInteractivePress
import kotlinx.coroutines.withTimeoutOrNull

internal val PlayerHeaderHeight = 64.dp

/** Everything the three player layouts share. They only differ in where they put it. */
internal class PlayerScene(
    val track: Track,
    val artUrl: String,
    val sheet: PlayerSheetState,
    val anchor: CoverAnchor,
    val playback: PlaybackUiState,
    val livePlayback: () -> PlaybackUiState,
    val accent: () -> Color,
    val isFavorite: Boolean,
    val onToggleFavorite: () -> Unit,
    val onSeekToMs: (Long) -> Unit,
    val onTogglePlayPause: () -> Unit,
    val onSkipPrevious: () -> Unit,
    val onSkipNext: () -> Unit,
    val onToggleShuffle: () -> Unit,
    val onCycleRepeat: () -> Unit,
) {
    val repeatOne: Boolean get() = playback.repeatMode == Player.REPEAT_MODE_ONE
    val repeatActive: Boolean get() = playback.repeatMode != Player.REPEAT_MODE_OFF

    /** Later rows start later and travel further: the vertical parallax of the opening. */
    fun Modifier.staged(from: Float, travel: Int): Modifier = graphicsLayer {
        val t = segment(sheet.progress(), from, 0.98f)
        alpha = t
        translationY = (1f - t) * travel.dp.toPx()
    }

    @Composable
    fun Cover(modifier: Modifier) = ConnectedCover(
        track = track,
        artUrl = artUrl,
        sheet = sheet,
        anchor = anchor,
        accent = accent,
        isPlaying = playback.isPlaying || playback.isBuffering,
        isFavorite = isFavorite,
        queueIndex = playback.currentIndex,
        onSkipPrevious = onSkipPrevious,
        onSkipNext = onSkipNext,
        onToggleFavorite = onToggleFavorite,
        modifier = modifier
    )

    @Composable
    fun Scrubber() = PlayerScrubber(livePlayback = livePlayback, sheet = sheet, accent = accent, onSeekToMs = onSeekToMs)
}

/** Title and artist, rolling together when the song changes. */
@Composable
private fun SongTitle(
    scene: PlayerScene,
    titleStyle: TextStyle,
    modifier: Modifier = Modifier,
    align: TextAlign = TextAlign.Start,
    maxLines: Int = 2,
    artist: @Composable (Track) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    AnimatedContent(
        targetState = scene.track to scene.playback.currentIndex,
        contentKey = { it.first.videoId },
        transitionSpec = {
            UnheardMotion.titleRoll(tokens.style, forward = targetState.second >= initialState.second)
        },
        label = "player_title",
        modifier = modifier
    ) { (shown, _) ->
        Column(
            horizontalAlignment = if (align == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = shown.title,
                style = titleStyle,
                color = tokens.textPrimary,
                textAlign = align,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
            artist(shown)
        }
    }
}

/** Closes the player on the way to the artist, so the page is what the user lands on. */
@Composable
private fun Modifier.opensArtist(scene: PlayerScene, track: Track): Modifier {
    val actions = LocalAppActions.current
    val interaction = remember { MutableInteractionSource() }
    return this
        .themedInteractivePress(LocalUnheardTokens.current.style, interaction)
        .clickable(
            interactionSource = interaction,
            indication = null,
            role = Role.Button,
            onClickLabel = tr("Ver artista", "View artist", "Ver artista", "Lihat artis", "Открыть исполнителя")
        ) {
            scene.sheet.collapse()
            actions.openArtist(track)
        }
}

// ============================================================================
// Header
// ============================================================================

@Composable
internal fun PlayerHeader(scene: PlayerScene, pane: FullPlayerPane, onSelect: (FullPlayerPane) -> Unit) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val actions = LocalAppActions.current
    val glass = tokens.isGlass
    val onPicture = tokens.style == AppThemeStyle.SIMPLE && pane == FullPlayerPane.COVER &&
        coverBleeds(tokens, LocalUiSettings.current)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = segment(scene.sheet.progress(), 0.35f, 0.85f) }
            .drawBehind {
                // Keeps the icons readable over a white cover.
                if (onPicture) drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
            }
            .statusBarsPadding()
            .height(PlayerHeaderHeight)
            .padding(horizontal = 12.dp)
    ) {
        val button = if (glass) Modifier.liquidGlass(24.dp) else Modifier
        IconTapTarget(onClick = { scene.sheet.collapse() }, onClickLabel = strings.backContentDesc, modifier = button) {
            ChevronDownGlyph(color = tokens.textPrimary, size = 24.dp)
        }
        when (tokens.style) {
            AppThemeStyle.EXPRESIVO -> SlidingSegmentedControl(
                labels = listOf(strings.playerTabCover, strings.playerTabLyrics, strings.playerTabQueue),
                selectedIndex = pane.ordinal,
                onSelect = { onSelect(FullPlayerPane.entries[it]) },
                container = Color.Black.copy(alpha = 0.34f),
                indicator = scene.accent,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
            )

            AppThemeStyle.SIMPLE -> Spacer(Modifier.weight(1f))

            AppThemeStyle.LIQUID_GLASS -> Text(
                text = when (pane) {
                    FullPlayerPane.COVER -> scene.track.album.orEmpty()
                    FullPlayerPane.LYRICS -> strings.playerTabLyrics
                    FullPlayerPane.QUEUE -> strings.playerTabQueue
                },
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp)
            )
        }
        val more = tr("Más opciones", "More options", "Mais opções", "Opsi lain", "Ещё")
        IconTapTarget(
            onClick = { actions.openMenu(scene.track) },
            onClickLabel = more,
            modifier = button.semantics { contentDescription = more }
        ) {
            MoreGlyph(color = tokens.textPrimary)
        }
    }
}

// ============================================================================
// Simple: the cover is the page. Bare controls, hairlines and words instead of icons.
// ============================================================================

@Composable
internal fun SimplePlayerPane(scene: PlayerScene, headerInset: Dp) = with(scene) {
    val tokens = LocalUnheardTokens.current
    val bleeds = coverBleeds(tokens, LocalUiSettings.current)
    Column(Modifier.fillMaxSize().onGloballyPositioned { anchor.pane = it }) {
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Cover(
                if (bleeds) {
                    Modifier.fillMaxSize()
                } else {
                    Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = headerInset, bottom = 88.dp)
                }
            )
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .staged(from = 0.40f, travel = 24)
                    .padding(start = 24.dp, end = 12.dp)
            ) {
                SongTitle(scene, MaterialTheme.typography.displayMedium.copy(fontSize = 34.sp, lineHeight = 38.sp), Modifier.weight(1f)) {
                    Text(
                        text = it.artist,
                        style = MaterialTheme.typography.bodyLarge,
                        color = tokens.textSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.opensArtist(scene, it).padding(vertical = 8.dp)
                    )
                }
                FavoriteButton(isFavorite = isFavorite, onToggle = onToggleFavorite, size = 52.dp, glyphSize = 26.dp)
            }
        }
        Box(Modifier.padding(horizontal = 24.dp).staged(from = 0.46f, travel = 36)) { Scrubber() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier
                .fillMaxWidth()
                .staged(from = 0.52f, travel = 48)
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            ToggleTransport(active = playback.shuffleEnabled, accent = accent, onClick = onToggleShuffle) {
                ShuffleGlyph(color = it, size = 20.dp)
            }
            SkipTransport(isNext = false, onClick = onSkipPrevious)
            IconTapTarget(onClick = onTogglePlayPause, size = 84.dp) {
                if (playback.isBuffering) {
                    CircularProgressIndicator(color = tokens.textPrimary, strokeWidth = 2.dp, modifier = Modifier.size(36.dp))
                } else {
                    PlayPauseGlyph(isPlaying = playback.isPlaying, color = accent(), size = 46.dp)
                }
            }
            SkipTransport(isNext = true, onClick = onSkipNext)
            ToggleTransport(active = repeatActive, accent = accent, onClick = onCycleRepeat) {
                RepeatGlyph(repeatOne = repeatOne, color = it, size = 20.dp)
            }
        }
    }
}

/** Plain words over a hairline that slides from one to the other. */
@Composable
internal fun SimplePlayerTabs(pane: FullPlayerPane, onSelect: (FullPlayerPane) -> Unit, sheet: PlayerSheetState) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val labels = listOf(strings.playerTabCover, strings.playerTabLyrics, strings.playerTabQueue)
    val position = animateFloatAsState(pane.ordinal.toFloat(), UnheardMotion.expand(tokens.style), label = "player_tab")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = segment(sheet.progress(), 0.6f, 1f) }
            .padding(horizontal = 24.dp)
            .height(48.dp)
            .drawBehind {
                val w = size.width / labels.size
                drawRect(tokens.borderSubtle, size = Size(size.width, 1.dp.toPx()))
                drawRect(tokens.textPrimary, Offset(w * position.value, 0f), Size(w, 2.dp.toPx()))
            }
    ) {
        labels.forEachIndexed { index, label ->
            val selected = index == pane.ordinal
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .selectable(
                        selected = selected,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab
                    ) { onSelect(FullPlayerPane.entries[index]) }
            ) {
                Text(
                    text = label,
                    color = if (selected) tokens.textPrimary else tokens.textMuted,
                    fontFamily = tokens.headingFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    maxLines = 1
                )
            }
        }
    }
}

// ============================================================================
// Expresivo: big tonal shapes and a connected button group
// ============================================================================

@Composable
internal fun ExpressivePlayerPane(scene: PlayerScene, headerInset: Dp) = with(scene) {
    val tokens = LocalUnheardTokens.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { anchor.pane = it }
            .padding(start = 24.dp, end = 24.dp, top = headerInset)
    ) {
        Cover(Modifier.fillMaxWidth().weight(1f).padding(vertical = 12.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().staged(from = 0.40f, travel = 24)
        ) {
            SongTitle(scene, MaterialTheme.typography.headlineMedium, Modifier.weight(1f)) { shown ->
                Spacer(Modifier.height(6.dp))
                Text(
                    text = shown.artist,
                    style = MaterialTheme.typography.titleMedium,
                    color = tokens.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .opensArtist(scene, shown)
                        .drawBehind {
                            drawRoundRect(
                                accent().copy(alpha = 0.20f),
                                cornerRadius = CornerRadius(size.height / 2f)
                            )
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
            FavoriteButton(isFavorite = isFavorite, onToggle = onToggleFavorite, size = 52.dp, glyphSize = 26.dp)
        }
        Box(Modifier.padding(top = 12.dp).staged(from = 0.46f, travel = 36)) { Scrubber() }
        ExpressiveTransport(
            playback = playback,
            accent = accent,
            onTogglePlayPause = onTogglePlayPause,
            onSkipPrevious = onSkipPrevious,
            onSkipNext = onSkipNext,
            onToggleShuffle = onToggleShuffle,
            onCycleRepeat = onCycleRepeat,
            modifier = Modifier
                .staged(from = 0.52f, travel = 48)
                .padding(top = 8.dp, bottom = 12.dp)
        )
    }
}

// ============================================================================
// Liquid Glass: the song fills the room and the controls float in front of it
// ============================================================================

/** Wash of the cover with its mirror image below it, which is what the glass in front bends. */
@Composable
internal fun GlassStage(
    track: Track,
    artUrl: String,
    sheet: PlayerSheetState,
    backdrop: GlassBackdrop?,
    palette: ShaderPalette,
    showArtwork: Boolean,
    coverShown: Boolean,
) {
    val tokens = LocalUnheardTokens.current
    val ui = LocalUiSettings.current
    val mirror = animateFloatAsState(if (coverShown) 1f else 0f, UnheardMotion.fade(420), label = "cover_mirror")
    LaunchedEffect(backdrop, track.videoId, coverShown, palette) {
        // Fades below do not redraw the recording, so the glass is told to keep looking at it.
        if (backdrop != null) withTimeoutOrNull(1_200L) { while (true) withFrameNanos { backdrop.refresh() } }
    }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = segment(sheet.progress(), 0.05f, 0.6f) }
            .glassSource(backdrop)
            .glassAmbient(tokens, palette)
    ) {
        if (showArtwork) {
            SoftArtwork(
                url = track.bestThumbnailUrl(highRes = false),
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = 0.85f * ui.shaderStrength }
            )
        }
        if (ui.coverShape != CoverShape.VINYL) {
            val side = playerCoverSize(bleeds = false)
            val corners = RoundedCornerShape(tokens.coverRadius)
            SizedArtworkImage(
                url = artUrl,
                targetSize = side,
                contentDescription = null,
                modifier = Modifier
                    .size(side)
                    .graphicsLayer {
                        val slot = sheet.coverSlot
                        transformOrigin = TransformOrigin(0f, 0f)
                        val s = slot.width / size.width
                        scaleX = s
                        scaleY = -s
                        translationX = slot.left
                        translationY = slot.bottom + slot.height + 3.dp.toPx()
                        alpha = if (slot.isEmpty) 0f else 0.62f * mirror.value * segment(sheet.progress(), 0.9f, 1f)
                        compositingStrategy = CompositingStrategy.Offscreen
                        shape = corners
                        clip = true
                    }
                    .drawWithContent {
                        drawContent()
                        // Like on a polished table: clear next to the cover and lost a little further away.
                        drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black), blendMode = BlendMode.DstIn)
                    }
            )
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.30f)))
    }
}

@Composable
internal fun GlassPlayerPane(scene: PlayerScene, headerInset: Dp) = with(scene) {
    val tokens = LocalUnheardTokens.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { anchor.pane = it }
            .padding(start = 16.dp, end = 16.dp, top = headerInset)
    ) {
        Cover(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp, vertical = 10.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .staged(from = 0.40f, travel = 44)
                .liquidGlass(36.dp)
        ) {
            // On a layer of its own: the seek bar moves every frame and the glass must not redraw with it.
            Column(Modifier.graphicsLayer { }.padding(start = 22.dp, end = 22.dp, top = 18.dp, bottom = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SongTitle(scene, MaterialTheme.typography.titleLarge, Modifier.weight(1f), maxLines = 1) {
                        Text(
                            text = it.artist,
                            style = MaterialTheme.typography.bodyLarge,
                            color = tokens.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.opensArtist(scene, it).padding(vertical = 3.dp)
                        )
                    }
                    FavoriteButton(isFavorite = isFavorite, onToggle = onToggleFavorite, size = 48.dp, glyphSize = 24.dp)
                }
                Spacer(Modifier.height(4.dp))
                Scrubber()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp)
                ) {
                    SkipTransport(isNext = false, onClick = onSkipPrevious)
                    MorphingPlayButton(
                        isPlaying = playback.isPlaying,
                        isBuffering = playback.isBuffering,
                        onClick = onTogglePlayPause,
                        size = 74.dp,
                        fill = accent
                    )
                    SkipTransport(isNext = true, onClick = onSkipNext)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

/** Floating dock within reach of the thumb. Tapping the open pane again goes back to the cover. */
@Composable
internal fun GlassPlayerDock(scene: PlayerScene, pane: FullPlayerPane, onSelect: (FullPlayerPane) -> Unit) = with(scene) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val actions = LocalAppActions.current

    @Composable
    fun item(label: String, active: Boolean, onClick: () -> Unit, glyph: @Composable (Color) -> Unit) {
        val on = animateFloatAsState(if (active) 1f else 0f, UnheardMotion.micro(tokens.style), label = "dock_item")
        IconTapTarget(
            onClick = onClick,
            size = 52.dp,
            modifier = Modifier
                .semantics { contentDescription = label }
                .drawBehind {
                    val t = on.value.coerceAtLeast(0f)
                    if (t > 0f) drawCircle(Color.White.copy(alpha = 0.22f * t.coerceAtMost(1f)), size.minDimension / 2f * t)
                }
        ) { glyph(if (active) tokens.textPrimary else tokens.textSecondary) }
    }

    fun toggle(target: FullPlayerPane) = onSelect(if (pane == target) FullPlayerPane.COVER else target)

    Row(
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .staged(from = 0.52f, travel = 56)
            .padding(start = 16.dp, end = 16.dp, bottom = 10.dp)
            .fillMaxWidth()
            .height(62.dp)
            .liquidGlass(31.dp)
    ) {
        item(strings.shuffleBtn, playback.shuffleEnabled, onToggleShuffle) { ShuffleGlyph(it, 20.dp) }
        item(strings.playerTabLyrics, pane == FullPlayerPane.LYRICS, { toggle(FullPlayerPane.LYRICS) }) { LyricsGlyph(it) }
        item(tr("Añadir a una lista", "Add to playlist", "Adicionar à playlist", "Tambah ke playlist", "Добавить в плейлист"), false, { actions.addToPlaylist(track) }) {
            PlusGlyph(it)
        }
        item(strings.playerTabQueue, pane == FullPlayerPane.QUEUE, { toggle(FullPlayerPane.QUEUE) }) { QueueGlyph(it) }
        item(tr("Repetir", "Repeat", "Repetir", "Ulangi", "Повтор"), repeatActive, onCycleRepeat) {
            RepeatGlyph(repeatOne = repeatOne, color = it, size = 20.dp)
        }
    }
}
