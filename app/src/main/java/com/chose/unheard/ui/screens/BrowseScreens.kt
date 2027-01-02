package com.chose.unheard.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.chose.unheard.core.BrowseDetails
import com.chose.unheard.core.MediaCollectionItem
import com.chose.unheard.core.Thumbnail
import com.chose.unheard.core.Track
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.PageContent
import com.chose.unheard.ui.components.CollectionCardItem
import com.chose.unheard.ui.components.HomeSkeletonLoader
import com.chose.unheard.ui.components.SizedArtworkImage
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedBackButton
import com.chose.unheard.ui.components.ThemedPrimaryButton
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.components.TrackRowItem
import com.chose.unheard.ui.components.focusIn
import com.chose.unheard.ui.components.glassEdge
import com.chose.unheard.ui.components.scaledCorner
import com.chose.unheard.ui.theme.LocalUnheardTokens

internal fun List<Thumbnail>.largestUrl(): String? = maxByOrNull { it.width }?.url

@Composable
internal fun LoadFailed(onRetry: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp)
    ) {
        Text(
            text = tr(
                "No se pudo cargar. Revisa tu conexión.", "Could not load. Check your connection.",
                "Não foi possível carregar. Verifique sua conexão.", "Gagal memuat. Periksa koneksimu.",
                "Не удалось загрузить. Проверьте подключение."
            ),
            style = MaterialTheme.typography.bodyLarge,
            color = LocalUnheardTokens.current.textSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        ThemedActionPillButton(
            text = tr("Reintentar", "Try again", "Tentar de novo", "Coba lagi", "Повторить"),
            showArrowUpRight = false,
            onClick = onRetry
        )
    }
}

/** Cover and words of an album or playlist: side by side, or stacked and centred in Liquid Glass. */
@Composable
internal fun DetailHeader(
    title: String,
    subtitle: String,
    seen: MutableSet<Any>,
    cover: @Composable (size: Dp, radius: Dp, modifier: Modifier) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val centered = tokens.isGlass
    val align = if (centered) TextAlign.Center else TextAlign.Start
    val radius = scaledCorner(if (tokens.isExpressive) 36.dp else 8.dp)
    val words: @Composable (Modifier) -> Unit = { m ->
        Column(m, horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = tokens.textPrimary,
                textAlign = align,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary, textAlign = align)
            }
        }
    }
    if (centered) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            cover(216.dp, radius, Modifier.focusIn("cover", seen))
            Spacer(Modifier.height(18.dp))
            words(Modifier.focusIn("words", seen, order = 1))
        }
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            cover(136.dp, radius, Modifier.focusIn("cover", seen))
            Spacer(Modifier.width(18.dp))
            words(Modifier.weight(1f).focusIn("words", seen, order = 1))
        }
    }
}

@Composable
internal fun PlayAllRow(onPlayAll: (shuffle: Boolean) -> Unit) {
    val strings = LocalStrings.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ThemedPrimaryButton(strings.playAllBtn, { onPlayAll(false) }, Modifier.weight(1f))
        ThemedSecondaryButton(strings.shuffleBtn, { onPlayAll(true) }, Modifier.weight(1f))
    }
}

/** An album, or a playlist from YouTube Music. */
@Composable
internal fun CollectionPage(
    content: PageContent.Collection,
    seen: MutableSet<Any>,
    activeTrackId: String?,
    favoriteIds: Set<String>,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlayAll: (List<Track>, Boolean) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onOpenCollection: (MediaCollectionItem) -> Unit,
    onSaveCopy: (BrowseDetails) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val details = content.details
    val tracks = details?.tracks.orEmpty()
    // What the previous screen knew stands in until the page arrives.
    val coverUrl = remember(content) {
        details?.thumbnails?.largestUrl()
            ?: content.item.thumbnails.largestUrl()
            ?: tracks.firstOrNull()?.bestThumbnailUrl(highRes = true).orEmpty()
    }

    LazyColumn(
        contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp + LocalChromePadding.current),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "header") {
            Column(Modifier.padding(horizontal = 16.dp)) {
                ThemedBackButton(onClick = onBack)
                Spacer(Modifier.height(14.dp))
                DetailHeader(
                    title = details?.title?.ifBlank { null } ?: content.item.title,
                    subtitle = details?.subtitle?.ifBlank { null } ?: content.item.subtitle,
                    seen = seen
                ) { size, radius, modifier ->
                    val shape = RoundedCornerShape(radius)
                    SizedArtworkImage(
                        url = coverUrl,
                        targetSize = size,
                        contentDescription = null,
                        modifier = modifier.size(size).clip(shape).background(tokens.secondaryFill).glassEdge(shape)
                    )
                }
                Spacer(Modifier.height(18.dp))
                if (details != null && tracks.isNotEmpty()) {
                    PlayAllRow { shuffle -> onPlayAll(tracks, shuffle) }
                    Spacer(Modifier.height(10.dp))
                    ThemedSecondaryButton(
                        text = tr("Guardar en Unheard", "Save to Unheard", "Salvar no Unheard", "Simpan ke Unheard", "Сохранить в Unheard"),
                        onClick = { onSaveCopy(details) }
                    )
                    Spacer(Modifier.height(18.dp))
                }
            }
        }
        if (content.failed) {
            item(key = "failed") { LoadFailed(onRetry) }
        } else if (details == null) {
            item(key = "loading") { HomeSkeletonLoader() }
        }
        itemsIndexed(tracks, key = { index, track -> "${track.videoId}_$index" }, contentType = { _, _ -> 1 }) { index, track ->
            TrackRowItem(
                track = track,
                isActiveTrack = track.videoId == activeTrackId,
                isFavorite = track.videoId in favoriteIds,
                onPlayClick = { onPlayTrack(track, tracks) },
                onToggleFavorite = { onToggleFavorite(track) },
                index = index,
                count = tracks.size,
                modifier = Modifier
                    .padding(start = 12.dp, end = 12.dp, bottom = 2.dp)
                    .focusIn("row_$index", seen, order = index.coerceAtMost(5))
            )
        }
        val related = details?.related.orEmpty()
        if (related.isNotEmpty()) {
            item(key = "related") {
                Column(Modifier.padding(top = 24.dp).focusIn("related", seen)) {
                    ThemedSectionBadge(
                        text = tr("También te puede gustar", "You might also like", "Talvez você goste", "Mungkin kamu suka", "Вам может понравиться"),
                        modifier = Modifier.padding(horizontal = 16.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    CollectionRow(related, "related", seen, onOpenCollection)
                }
            }
        }
    }
}

/** Shelf of cards inside something that comes into focus as [key]. Cards reached later do it on their own. */
@Composable
internal fun CollectionRow(
    items: List<MediaCollectionItem>,
    key: String,
    seen: MutableSet<Any>,
    onOpen: (MediaCollectionItem) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        itemsIndexed(items, key = { index, item -> "${item.browseId}_$index" }) { index, item ->
            CollectionCardItem(item, { onOpen(item) }, Modifier.focusIn("$key/$index", seen, order = index.coerceAtMost(3), blurred = key in seen))
        }
    }
}

/** Everything behind one shelf of an artist, as a grid. */
@Composable
internal fun ShelfPage(
    content: PageContent.Shelf,
    seen: MutableSet<Any>,
    activeTrackId: String?,
    favoriteIds: Set<String>,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (MediaCollectionItem) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val items = content.items.orEmpty()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val columns = (maxWidth / 170.dp).toInt().coerceAtLeast(2)
        val side = (maxWidth - 32.dp - 12.dp * (columns - 1)) / columns
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp + LocalChromePadding.current),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            val full: LazyGridItemSpanScope.() -> GridItemSpan = { GridItemSpan(maxLineSpan) }
            item(key = "header", span = full) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ThemedBackButton(onClick = onBack)
                    Spacer(Modifier.width(14.dp))
                    Text(
                        text = content.title,
                        style = MaterialTheme.typography.headlineMedium,
                        color = tokens.textPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (content.failed) {
                item(key = "failed", span = full) { LoadFailed(onRetry) }
            } else if (content.items == null) {
                item(key = "loading", span = full) { HomeSkeletonLoader() }
            }
            itemsIndexed(content.tracks, key = { index, _ -> "track_$index" }, span = { _, _ -> GridItemSpan(maxLineSpan) }) { index, track ->
                TrackRowItem(
                    track = track,
                    isActiveTrack = track.videoId == activeTrackId,
                    isFavorite = track.videoId in favoriteIds,
                    onPlayClick = { onPlayTrack(track, content.tracks) },
                    onToggleFavorite = { onToggleFavorite(track) }
                )
            }
            itemsIndexed(items, key = { index, item -> "${item.browseId}_$index" }) { index, item ->
                Box(contentAlignment = Alignment.TopCenter) {
                    CollectionCardItem(
                        item = item,
                        onClick = { onOpen(item) },
                        width = side,
                        modifier = Modifier.focusIn("card_$index", seen, order = index.coerceAtMost(5))
                    )
                }
            }
        }
    }
}
