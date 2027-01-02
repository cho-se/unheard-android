package com.chose.unheard.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.core.ArtistShelf
import com.chose.unheard.core.MediaCollectionItem
import com.chose.unheard.core.MediaItemKind
import com.chose.unheard.core.Track
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.PageContent
import com.chose.unheard.ui.components.EqualizerGlyph
import com.chose.unheard.ui.components.HomeSkeletonLoader
import com.chose.unheard.ui.components.LocalAppActions
import com.chose.unheard.ui.components.PlayPauseGlyph
import com.chose.unheard.ui.components.SizedArtworkImage
import com.chose.unheard.ui.components.SoftArtwork
import com.chose.unheard.ui.components.ThemedBackButton
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.components.TrackRowItem
import com.chose.unheard.ui.components.focusIn
import com.chose.unheard.ui.components.glassEdge
import com.chose.unheard.ui.components.moreOptionsLabel
import com.chose.unheard.ui.components.scaledCorner
import com.chose.unheard.ui.components.verticalEdgeFade
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.segment
import com.chose.unheard.ui.theme.themedInteractivePress
import kotlin.math.absoluteValue

private val SizeSuffix = Regex("=w\\d+-h\\d+.*$")

/** Google's image server crops around the face when asked for another shape. Other hosts are left alone. */
private fun portrait(url: String, width: Int, height: Int): String =
    url.replace(SizeSuffix, "=w$width-h$height-p-l90-rj")

/** What the three layouts of an artist share. */
@Stable
internal class ArtistScene(
    val content: PageContent.Artist,
    val seen: MutableSet<Any>,
    val activeTrackId: String?,
    val favoriteIds: Set<String>,
    val onBack: () -> Unit,
    val onRetry: () -> Unit,
    val onPlay: (shuffle: Boolean) -> Unit,
    val onPlayTrack: (Track, List<Track>) -> Unit,
    val onToggleFavorite: (Track) -> Unit,
    val onOpen: (MediaCollectionItem) -> Unit,
    val onOpenShelf: (title: String, browseId: String, params: String?) -> Unit,
) {
    val page = content.page
    val name = page?.name?.ifBlank { null } ?: content.name
    val songs = page?.topSongs.orEmpty()
    val shelves = page?.shelves.orEmpty()
    val photo = page?.thumbnails?.largestUrl() ?: content.thumbUrl.orEmpty()
    val listeners = page?.monthlyListeners ?: page?.subscribers
    val biography = page?.description?.takeIf { it.isNotBlank() }

    /** Records come first in every layout and get the room, the rest are plain shelves. */
    val records: ArtistShelf? = shelves.firstOrNull { s -> s.collections.any { it.kind == MediaItemKind.ALBUM } }
    val otherShelves = shelves.filter { it !== records }
}

@Composable
internal fun ArtistScreen(scene: ArtistScene) {
    val tokens = LocalUnheardTokens.current
    val list = rememberLazyListState()
    Box(Modifier.fillMaxSize()) {
        when {
            tokens.isGlass -> GlassArtist(scene, list)
            tokens.isMaterial -> ExpressiveArtist(scene, list)
            else -> SimpleArtist(scene, list)
        }
        ArtistTopBar(scene, list)
    }
}

/** How much of the first item has gone by, `1` once it is off screen. Read it only while drawing. */
private fun LazyListState.heroGone(height: Float): Float =
    if (firstVisibleItemIndex > 0) 1f else segment(firstVisibleItemScrollOffset.toFloat(), 0f, height.coerceAtLeast(1f))

/** The way back is always at hand. The name joins it once the big one has scrolled away. */
@Composable
private fun BoxScope.ArtistTopBar(scene: ArtistScene, list: LazyListState) {
    val tokens = LocalUnheardTokens.current
    val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val fill = if (tokens.isMaterial) tokens.navSurface else tokens.background
    // Glass has no edge to end on, so there the bar dissolves into the page.
    val fade = Brush.verticalGradient(0f to fill.copy(alpha = 0.88f), 0.62f to fill.copy(alpha = 0.66f), 1f to fill.copy(alpha = 0f))
    val heroHeight = LocalConfiguration.current.screenWidthDp.dp * if (tokens.isExpressive) 0.97f else 0.45f
    // Starts when the big name is already under the bar, or both would be seen at once.
    val shown = { px: Float -> segment(list.heroGone(px), 0.86f, 1f) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .fillMaxWidth()
            .drawBehind {
                val t = shown(heroHeight.toPx())
                if (tokens.isGlass) drawRect(fade, size = Size(size.width, size.height * 1.35f), alpha = t) else drawRect(fill, alpha = t)
            }
            .padding(top = inset)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        ThemedBackButton(onClick = scene.onBack)
        Spacer(Modifier.width(14.dp))
        Text(
            text = scene.name,
            style = MaterialTheme.typography.titleLarge,
            color = tokens.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.graphicsLayer {
                val t = shown(heroHeight.toPx())
                alpha = t
                translationY = (1f - t) * 14.dp.toPx()
            }
        )
    }
}

/** Long names step down in size until they fit in two or three lines. */
private fun nameSize(name: String, large: Int): TextUnit {
    val longest = name.split(' ').maxOf { it.length }
    return when {
        longest <= 7 && name.length <= 14 -> large
        longest <= 10 && name.length <= 22 -> large * 3 / 4
        else -> large * 11 / 20
    }.sp
}

@Composable
private fun topSongsLabel(): String = tr("Canciones populares", "Top songs", "Músicas populares", "Lagu populer", "Популярные песни")

@Composable
private fun seeAllLabel(): String = tr("Ver todo", "See all", "Ver tudo", "Lihat semua", "Показать всё")

@Composable
private fun SectionTitle(text: String, onSeeAll: (() -> Unit)?, modifier: Modifier = Modifier) {
    val tokens = LocalUnheardTokens.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        ThemedSectionBadge(text, Modifier.weight(1f))
        if (onSeeAll != null) {
            val interaction = remember { MutableInteractionSource() }
            Text(
                text = seeAllLabel(),
                style = MaterialTheme.typography.labelLarge,
                color = tokens.primaryFill,
                modifier = Modifier
                    .themedInteractivePress(tokens.style, interaction)
                    .clickable(interaction, indication = null, role = Role.Button, onClick = onSeeAll)
                    .padding(start = 12.dp, top = 12.dp, bottom = 12.dp)
            )
        }
    }
}

private fun ArtistScene.seeAll(shelf: ArtistShelf): (() -> Unit)? =
    shelf.moreBrowseId?.let { id -> { onOpenShelf(shelf.title, id, shelf.moreParams) } }

@Composable
private fun seeAllSongs(scene: ArtistScene): (() -> Unit)? {
    val label = topSongsLabel()
    return scene.page?.topSongsBrowseId?.let { id -> { scene.onOpenShelf(label, id, null) } }
}

/** Skeleton, or the way out of a failed load. Shown under the name and photo that are already there. */
private fun LazyListScope.pendingItems(scene: ArtistScene) {
    if (scene.content.failed) {
        item(key = "failed") { LoadFailed(scene.onRetry) }
    } else if (scene.page == null) {
        item(key = "loading") { HomeSkeletonLoader(Modifier.padding(top = 12.dp)) }
    }
}

private fun LazyListScope.shelfItems(scene: ArtistScene, shelves: List<ArtistShelf>, gap: Dp) {
    itemsIndexed(shelves, key = { index, _ -> "shelf_$index" }) { index, shelf ->
        Column(Modifier.padding(top = gap).focusIn("shelf_$index", scene.seen)) {
            SectionTitle(shelf.title, scene.seeAll(shelf), Modifier.padding(horizontal = 16.dp))
            Spacer(Modifier.height(10.dp))
            if (shelf.collections.isNotEmpty()) {
                CollectionRow(shelf.collections, "shelf_$index", scene.seen, scene.onOpen)
            } else {
                SongGroup(scene, shelf.tracks.take(5), Modifier.padding(horizontal = 12.dp))
            }
        }
    }
}

@Composable
private fun SongGroup(scene: ArtistScene, songs: List<Track>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        songs.forEachIndexed { index, track ->
            TrackRowItem(
                track = track,
                isActiveTrack = track.videoId == scene.activeTrackId,
                isFavorite = track.videoId in scene.favoriteIds,
                onPlayClick = { scene.onPlayTrack(track, songs) },
                onToggleFavorite = { scene.onToggleFavorite(track) },
                index = index,
                count = songs.size,
                modifier = Modifier.focusIn("song_${track.videoId}", scene.seen, order = index + 1)
            )
        }
    }
}

@Composable
private fun Biography(text: String, modifier: Modifier = Modifier) {
    val tokens = LocalUnheardTokens.current
    var open by rememberSaveable { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxWidth()
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button) { open = !open }
            .animateContentSize()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = tokens.textSecondary,
            maxLines = if (open) Int.MAX_VALUE else 4,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (open) {
                tr("Ver menos", "Show less", "Ver menos", "Lebih sedikit", "Свернуть")
            } else {
                tr("Ver más", "Show more", "Ver mais", "Selengkapnya", "Развернуть")
            },
            style = MaterialTheme.typography.labelLarge,
            color = tokens.primaryFill
        )
    }
}

@Composable
private fun aboutLabel(): String = tr("Acerca de", "About", "Sobre", "Tentang", "Об исполнителе")

// ============================================================================
// Expresivo: a poster, then solid blocks
// ============================================================================

@Composable
private fun ExpressiveArtist(scene: ArtistScene, list: LazyListState) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val width = LocalConfiguration.current.screenWidthDp.dp
    val corner = scaledCorner(48.dp)
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(bottom = 28.dp + LocalChromePadding.current),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "hero") {
            Box(
                contentAlignment = Alignment.BottomStart,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(width * 1.18f)
                    .clip(RoundedCornerShape(bottomStart = corner, bottomEnd = corner))
                    .background(tokens.cardSurface)
            ) {
                SizedArtworkImage(
                    url = remember(scene.photo) { portrait(scene.photo, 720, 850) },
                    targetSize = width * 1.18f,
                    contentDescription = null,
                    crossfadeMs = 420,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            // The poster stays behind while its frame leaves.
                            val gone = list.heroGone(size.height)
                            translationY = gone * size.height * 0.42f
                            val s = lerpFloat(1f, 1.12f, gone)
                            scaleX = s
                            scaleY = s
                        }
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = 0.34f),
                                0.28f to Color.Transparent,
                                0.50f to Color.Transparent,
                                1f to tokens.background.copy(alpha = 0.94f)
                            )
                        )
                )
                Column(
                    Modifier
                        .padding(start = 22.dp, end = 22.dp, bottom = 26.dp)
                        .focusIn("name", scene.seen)
                ) {
                    val size = nameSize(scene.name, 68)
                    Text(
                        text = scene.name,
                        color = Color.White,
                        fontFamily = tokens.headingFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = size,
                        lineHeight = size * 0.98f,
                        letterSpacing = (-1.6).sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (scene.listeners != null) {
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = scene.listeners,
                            style = MaterialTheme.typography.labelLarge,
                            color = tokens.onPrimaryFill,
                            modifier = Modifier
                                .background(tokens.primaryFill, CircleShape)
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }
        pendingItems(scene)
        if (scene.songs.isNotEmpty()) {
            item(key = "play") {
                // Two halves of one pill: round outside, tight where they meet.
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 14.dp).focusIn("play", scene.seen, order = 1)
                ) {
                    HalfButton(strings.playAllBtn, true, tokens.primaryFill, tokens.onPrimaryFill, RoundedCornerShape(34.dp, 10.dp, 10.dp, 34.dp), 1.5f) { scene.onPlay(false) }
                    HalfButton(strings.shuffleBtn, false, tokens.secondaryFill, tokens.textPrimary, RoundedCornerShape(10.dp, 34.dp, 34.dp, 10.dp), 1f) { scene.onPlay(true) }
                }
            }
            item(key = "songs") {
                Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 28.dp)) {
                    SectionTitle(topSongsLabel(), seeAllSongs(scene), Modifier.padding(horizontal = 4.dp))
                    Spacer(Modifier.height(8.dp))
                    SongGroup(scene, scene.songs.take(5))
                }
            }
        }
        scene.records?.let { shelf ->
            item(key = "records") {
                Column(Modifier.padding(top = 30.dp).focusIn("records", scene.seen)) {
                    SectionTitle(shelf.title, scene.seeAll(shelf), Modifier.padding(horizontal = 16.dp))
                    Spacer(Modifier.height(10.dp))
                    if (shelf.collections.size >= 3) {
                        RecordsBento(shelf.collections, width - 24.dp, scene.onOpen)
                        val rest = shelf.collections.drop(3)
                        if (rest.isNotEmpty()) {
                            Spacer(Modifier.height(14.dp))
                            CollectionRow(rest, "records", scene.seen, scene.onOpen)
                        }
                    } else {
                        CollectionRow(shelf.collections, "records", scene.seen, scene.onOpen)
                    }
                }
            }
        }
        shelfItems(scene, scene.otherShelves, 30.dp)
        scene.biography?.let { text ->
            item(key = "about") {
                Column(
                    Modifier
                        .padding(start = 12.dp, end = 12.dp, top = 30.dp)
                        .focusIn("about", scene.seen)
                        .background(tokens.cardSurface, RoundedCornerShape(scaledCorner(32.dp)))
                        .padding(22.dp)
                ) {
                    ThemedSectionBadge(aboutLabel())
                    Spacer(Modifier.height(10.dp))
                    Biography(text)
                }
            }
        }
    }
}

@Composable
private fun RowScope.HalfButton(
    text: String,
    withGlyph: Boolean,
    fill: Color,
    ink: Color,
    shape: Shape,
    weight: Float,
    onClick: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .weight(weight)
            .height(68.dp)
            .themedInteractivePress(tokens.style, interaction)
            .clip(shape)
            .background(fill)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp)
    ) {
        if (withGlyph) {
            PlayPauseGlyph(isPlaying = false, color = ink, size = 22.dp)
            Spacer(Modifier.width(10.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The latest record takes two thirds of the width, the next two share the rest. */
@Composable
private fun RecordsBento(items: List<MediaCollectionItem>, width: Dp, onOpen: (MediaCollectionItem) -> Unit) {
    val gap = 6.dp
    val small = (width - gap * 2) / 3
    val big = small * 2 + gap
    val out = scaledCorner(36.dp)
    val inner = scaledCorner(12.dp)
    Row(horizontalArrangement = Arrangement.spacedBy(gap), modifier = Modifier.padding(horizontal = 12.dp)) {
        RecordTile(items[0], big, RoundedCornerShape(out, inner, inner, out), caption = true, onOpen)
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            RecordTile(items[1], small, RoundedCornerShape(inner, out, inner, inner), caption = false, onOpen)
            RecordTile(items[2], small, RoundedCornerShape(inner, inner, out, inner), caption = false, onOpen)
        }
    }
}

@Composable
private fun RecordTile(item: MediaCollectionItem, size: Dp, shape: Shape, caption: Boolean, onOpen: (MediaCollectionItem) -> Unit) {
    val tokens = LocalUnheardTokens.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.BottomStart,
        modifier = Modifier
            .size(size)
            .themedInteractivePress(tokens.style, interaction)
            .clip(shape)
            .background(tokens.secondaryFill)
            .clickable(interaction, indication = null, role = Role.Button) { onOpen(item) }
    ) {
        SizedArtworkImage(item.thumbnails.largestUrl().orEmpty(), size, if (caption) null else item.title, Modifier.fillMaxSize())
        if (caption) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))))
                    .padding(start = 18.dp, end = 14.dp, top = 44.dp, bottom = 16.dp)
            ) {
                Text(item.title, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (item.subtitle.isNotBlank()) {
                    Text(item.subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.8f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ============================================================================
// Simple: a page from a magazine
// ============================================================================

@Composable
private fun SimpleArtist(scene: ArtistScene, list: LazyListState) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val inset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val rule: @Composable () -> Unit = { HorizontalDivider(color = tokens.borderSubtle, modifier = Modifier.padding(horizontal = 20.dp)) }
    LazyColumn(
        state = list,
        contentPadding = PaddingValues(top = inset + 76.dp, bottom = 28.dp + LocalChromePadding.current),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "hero") {
            Row(
                verticalAlignment = Alignment.Bottom,
                modifier = Modifier.padding(horizontal = 20.dp).graphicsLayer { alpha = 1f - list.heroGone(size.height) }
            ) {
                Column(Modifier.weight(1f).focusIn("name", scene.seen)) {
                    val size = nameSize(scene.name, 56)
                    Text(
                        text = scene.name,
                        color = tokens.textPrimary,
                        fontFamily = tokens.headingFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = size,
                        lineHeight = size,
                        letterSpacing = (-1.2).sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (scene.listeners != null) {
                        Spacer(Modifier.height(10.dp))
                        Text(scene.listeners, style = MaterialTheme.typography.bodyMedium, color = tokens.textMuted)
                    }
                }
                Spacer(Modifier.width(18.dp))
                SizedArtworkImage(
                    url = remember(scene.photo) { portrait(scene.photo, 360, 480) },
                    targetSize = 140.dp,
                    contentDescription = null,
                    modifier = Modifier
                        .focusIn("photo", scene.seen, order = 2)
                        .width(104.dp)
                        .aspectRatio(0.75f)
                        .clip(RoundedCornerShape(tokens.thumbRadius))
                        .background(tokens.secondaryFill)
                )
            }
            Spacer(Modifier.height(26.dp))
        }
        pendingItems(scene)
        if (scene.songs.isNotEmpty()) {
            item(key = "play") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(horizontal = 20.dp).focusIn("play", scene.seen, order = 2)
                ) {
                    ThemedPrimaryButton(strings.playAllBtn, { scene.onPlay(false) }, Modifier.weight(1f))
                    ThemedSecondaryButton(strings.shuffleBtn, { scene.onPlay(true) }, Modifier.weight(1f))
                }
                Spacer(Modifier.height(30.dp))
                rule()
                SectionTitle(topSongsLabel(), seeAllSongs(scene), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            val songs = scene.songs.take(5)
            itemsIndexed(songs, key = { index, _ -> "song_$index" }) { index, track ->
                NumberedSong(scene, index, track, Modifier.focusIn("song_${track.videoId}", scene.seen, order = index + 1)) {
                    scene.onPlayTrack(track, songs)
                }
            }
        }
        scene.records?.let { shelf ->
            item(key = "records") {
                Spacer(Modifier.height(26.dp))
                rule()
                SectionTitle(shelf.title, scene.seeAll(shelf), Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
            itemsIndexed(shelf.collections.take(6), key = { index, _ -> "record_$index" }) { index, item ->
                RecordLine(item, scene.onOpen, Modifier.focusIn("record_$index", scene.seen, order = index.coerceAtMost(3)))
            }
        }
        shelfItems(scene, scene.otherShelves, 32.dp)
        scene.biography?.let { text ->
            item(key = "about") {
                Spacer(Modifier.height(30.dp))
                rule()
                Column(Modifier.padding(horizontal = 20.dp, vertical = 18.dp).focusIn("about", scene.seen)) {
                    ThemedSectionBadge(aboutLabel())
                    Spacer(Modifier.height(10.dp))
                    Biography(text)
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NumberedSong(scene: ArtistScene, index: Int, track: Track, modifier: Modifier, onPlay: () -> Unit) {
    val tokens = LocalUnheardTokens.current
    val actions = LocalAppActions.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val active = track.videoId == scene.activeTrackId
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .themedInteractivePress(tokens.style, interaction)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
                onLongClickLabel = moreOptionsLabel(),
                onLongClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    actions.openMenu(track)
                },
                onClick = onPlay
            )
            .padding(horizontal = 20.dp, vertical = 11.dp)
    ) {
        Box(Modifier.width(46.dp)) {
            if (active) {
                EqualizerGlyph(tokens.primaryFill, size = 20.dp)
            } else {
                Text("${index + 1}", style = MaterialTheme.typography.headlineSmall, color = tokens.textMuted)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(track.title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val under = track.album?.ifBlank { null } ?: track.artist
            Text(under, style = MaterialTheme.typography.bodyMedium, color = tokens.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        SizedArtworkImage(
            url = track.bestThumbnailUrl(highRes = false),
            targetSize = 44.dp,
            contentDescription = null,
            modifier = Modifier.padding(start = 12.dp).size(44.dp).clip(RoundedCornerShape(tokens.thumbRadius))
        )
    }
}

@Composable
private fun RecordLine(item: MediaCollectionItem, onOpen: (MediaCollectionItem) -> Unit, modifier: Modifier) {
    val tokens = LocalUnheardTokens.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .themedInteractivePress(tokens.style, interaction)
            .clickable(interaction, indication = null, role = Role.Button) { onOpen(item) }
            .padding(horizontal = 20.dp, vertical = 8.dp)
    ) {
        SizedArtworkImage(
            url = item.thumbnails.largestUrl().orEmpty(),
            targetSize = 76.dp,
            contentDescription = null,
            modifier = Modifier.size(76.dp).clip(RoundedCornerShape(tokens.thumbRadius)).background(tokens.secondaryFill)
        )
        Spacer(Modifier.width(18.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (item.subtitle.isNotBlank()) {
                Text(item.subtitle, style = MaterialTheme.typography.bodyMedium, color = tokens.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// ============================================================================
// Liquid Glass: panes sliding over a photo that melts away
// ============================================================================

@Composable
private fun GlassArtist(scene: ArtistScene, list: LazyListState) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val width = LocalConfiguration.current.screenWidthDp.dp
    val photoHeight = width * 1.3f
    Box(Modifier.fillMaxSize()) {
        if (scene.photo.isNotBlank()) {
            SoftArtwork(remember(scene.photo) { portrait(scene.photo, 120, 240) }, Modifier.fillMaxSize())
            SizedArtworkImage(
                url = remember(scene.photo) { portrait(scene.photo, 720, 936) },
                targetSize = photoHeight,
                contentDescription = null,
                crossfadeMs = 420,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(photoHeight)
                    .graphicsLayer {
                        val gone = list.heroGone(size.height * 0.7f)
                        alpha = 1f - gone
                        val s = lerpFloat(1f, 1.14f, gone)
                        scaleX = s
                        scaleY = s
                    }
                    .verticalEdgeFade(top = 1.dp, bottom = photoHeight * 0.45f)
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.22f), 0.5f to Color.Black.copy(alpha = 0.34f), 1f to Color.Black.copy(alpha = 0.60f))
            )
        )
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(bottom = 28.dp + LocalChromePadding.current),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "hero") {
                Column(Modifier.padding(top = photoHeight * 0.66f)) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.focusIn("name", scene.seen).glassPane(34.dp).padding(horizontal = 18.dp, vertical = 20.dp)
                    ) {
                        val size = nameSize(scene.name, 44)
                        Text(
                            text = scene.name,
                            color = Color.White,
                            fontFamily = tokens.headingFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = size,
                            lineHeight = size * 1.06f,
                            letterSpacing = (-0.8).sp,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (scene.listeners != null) {
                            Spacer(Modifier.height(4.dp))
                            Text(scene.listeners, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.78f))
                        }
                        if (scene.songs.isNotEmpty()) {
                            Spacer(Modifier.height(18.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ThemedPrimaryButton(strings.playAllBtn, { scene.onPlay(false) }, Modifier.weight(1f))
                                ThemedSecondaryButton(strings.shuffleBtn, { scene.onPlay(true) }, Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
            pendingItems(scene)
            if (scene.songs.isNotEmpty()) {
                item(key = "songs") {
                    Column(Modifier.padding(top = 14.dp).focusIn("songs", scene.seen, blurred = false).glassPane(34.dp).padding(8.dp)) {
                        SectionTitle(topSongsLabel(), seeAllSongs(scene), Modifier.padding(horizontal = 12.dp, vertical = 4.dp))
                        SongGroup(scene, scene.songs.take(5))
                    }
                }
            }
            scene.records?.let { shelf ->
                item(key = "records") {
                    Column(Modifier.padding(top = 26.dp).focusIn("records", scene.seen)) {
                        SectionTitle(shelf.title, scene.seeAll(shelf), Modifier.padding(horizontal = 20.dp))
                        Spacer(Modifier.height(10.dp))
                        RecordsCarousel(shelf.collections, width, scene.onOpen)
                    }
                }
            }
            shelfItems(scene, scene.otherShelves, 28.dp)
            scene.biography?.let { text ->
                item(key = "about") {
                    Column(Modifier.padding(top = 28.dp).focusIn("about", scene.seen).glassPane(34.dp).padding(20.dp)) {
                        ThemedSectionBadge(aboutLabel())
                        Spacer(Modifier.height(10.dp))
                        Biography(text)
                    }
                }
            }
        }
    }
}

/** Translucent sheet. What lies behind it is already blurred, so it does not need to sample it. */
@Composable
private fun Modifier.glassPane(radius: Dp): Modifier {
    val shape = RoundedCornerShape(scaledCorner(radius))
    return this
        .padding(horizontal = 12.dp)
        .fillMaxWidth()
        .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.20f), Color.White.copy(alpha = 0.09f))), shape)
        .glassEdge(shape)
}

/** Records stand in a row facing the one in the middle, which turns to the viewer. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecordsCarousel(items: List<MediaCollectionItem>, width: Dp, onOpen: (MediaCollectionItem) -> Unit) {
    val tokens = LocalUnheardTokens.current
    val side = width * 0.56f
    val shape = RoundedCornerShape(scaledCorner(28.dp))
    val row = rememberLazyListState()
    LazyRow(
        state = row,
        flingBehavior = rememberSnapFlingBehavior(row),
        contentPadding = PaddingValues(horizontal = (width - side) / 2),
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(items, key = { index, _ -> index }) { index, item ->
            val interaction = remember { MutableInteractionSource() }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(side)
                    .graphicsLayer {
                        val info = row.layoutInfo
                        val own = info.visibleItemsInfo.firstOrNull { it.index == index }
                        // Distance from the centre, in covers.
                        val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2f
                        val d = if (own == null) 1f else ((own.offset + own.size / 2f - middle) / own.size).coerceIn(-1.5f, 1.5f)
                        val far = d.absoluteValue.coerceAtMost(1f)
                        cameraDistance = 14f
                        rotationY = -d.coerceIn(-1f, 1f) * 38f
                        val s = lerpFloat(1f, 0.82f, far)
                        scaleX = s
                        scaleY = s
                        translationX = -d * size.width * 0.16f
                        alpha = lerpFloat(1f, 0.62f, far)
                    }
                    .themedInteractivePress(tokens.style, interaction)
                    .clickable(interaction, indication = null, role = Role.Button) { onOpen(item) }
            ) {
                SizedArtworkImage(
                    url = item.thumbnails.largestUrl().orEmpty(),
                    targetSize = side,
                    contentDescription = null,
                    modifier = Modifier.size(side).clip(shape).background(tokens.secondaryFill).glassEdge(shape)
                )
                Spacer(Modifier.height(12.dp))
                Text(item.title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(item.subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.72f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
