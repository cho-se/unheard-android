package com.chose.unheard.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.VisibilityThreshold
import com.chose.unheard.core.Track
import com.chose.unheard.data.UserPlaylist
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.components.IconTapTarget
import com.chose.unheard.ui.components.LyricsGlyph
import com.chose.unheard.ui.components.MoreGlyph
import com.chose.unheard.ui.components.PlusGlyph
import com.chose.unheard.ui.components.SizedArtworkImage
import com.chose.unheard.ui.components.ThemedBackButton
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.components.ThemedSwitchRow
import com.chose.unheard.ui.components.TrackRowItem
import com.chose.unheard.ui.components.focusIn
import com.chose.unheard.ui.components.glassEdge
import com.chose.unheard.ui.components.scaledCorner
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.themedInteractivePress

/** Four covers in a grid, one when there are fewer, a few lines of text when there is none. */
@Composable
internal fun PlaylistCover(tracks: List<Track>, size: Dp, radius: Dp, modifier: Modifier = Modifier) {
    val tokens = LocalUnheardTokens.current
    val covers = remember(tracks) { tracks.map { it.bestThumbnailUrl(highRes = false) }.distinct().take(4) }
    val shape = RoundedCornerShape(radius)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(size).clip(shape).background(tokens.secondaryFill).glassEdge(shape)
    ) {
        when {
            covers.isEmpty() -> LyricsGlyph(tokens.textMuted, size * 0.34f)
            covers.size < 4 -> SizedArtworkImage(covers.first(), size, null, Modifier.fillMaxSize())
            else -> Column {
                covers.chunked(2).forEach { pair ->
                    Row { pair.forEach { SizedArtworkImage(it, size / 2, null, Modifier.size(size / 2)) } }
                }
            }
        }
    }
}

@Composable
internal fun songCount(count: Int): String =
    if (count == 1) tr("1 canción", "1 song", "1 música", "1 lagu", "1 песня") else
    tr("$count canciones", "$count songs", "$count músicas", "$count lagu", "Песен: $count")

@Composable
internal fun playlistSummary(playlist: UserPlaylist): String =
    songCount(playlist.tracks.size) + if (playlist.linked) " · YouTube Music" else ""

/** The user's own playlists in the library: covers side by side, or plain rows in Simple. */
@Composable
internal fun PlaylistShelf(playlists: List<UserPlaylist>, onOpen: (UserPlaylist) -> Unit, onCreate: () -> Unit) {
    val tokens = LocalUnheardTokens.current
    Column(Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 8.dp)
        ) {
            ThemedSectionBadge(
                text = tr("Tus listas", "Your playlists", "Suas playlists", "Playlist kamu", "Ваши плейлисты"),
                modifier = Modifier.weight(1f)
            )
            val label = newPlaylistLabel()
            IconTapTarget(onClick = onCreate, modifier = Modifier.semantics { contentDescription = label }) {
                PlusGlyph(tokens.textPrimary)
            }
        }
        Spacer(Modifier.height(6.dp))
        if (!tokens.isExpressive) {
            playlists.forEach { playlist ->
                PlaylistRow(playlist.name, playlistSummary(playlist), { onOpen(playlist) }) {
                    PlaylistCover(playlist.tracks, 56.dp, tokens.thumbRadius)
                }
            }
            if (playlists.isEmpty()) {
                PlaylistRow(newPlaylistLabel(), emptyPlaylistsHint(), onCreate) { NewPlaylistTile(56.dp, tokens.thumbRadius) }
            }
        } else {
            val side = 138.dp * LocalUiSettings.current.cardScale
            val radius = scaledCorner(26.dp)
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item(key = "new") {
                    PlaylistCard(newPlaylistLabel(), if (playlists.isEmpty()) emptyPlaylistsHint() else "", side, onCreate) {
                        NewPlaylistTile(side, radius)
                    }
                }
                items(playlists, key = { it.id }) { playlist ->
                    PlaylistCard(playlist.name, playlistSummary(playlist), side, { onOpen(playlist) }, Modifier.animateItem()) {
                        PlaylistCover(playlist.tracks, side, radius)
                    }
                }
            }
        }
    }
}

@Composable
private fun emptyPlaylistsHint(): String =
    tr("Junta tus canciones", "Gather your songs", "Junte suas músicas", "Kumpulkan lagumu", "Соберите свои песни")

@Composable
private fun NewPlaylistTile(size: Dp, radius: Dp) {
    val tokens = LocalUnheardTokens.current
    val shape = RoundedCornerShape(radius)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).background(tokens.secondaryFill, shape).glassEdge(shape)
    ) { PlusGlyph(tokens.primaryFill, size * 0.28f) }
}

@Composable
private fun PlaylistCard(
    title: String,
    subtitle: String,
    side: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    cover: @Composable () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val interaction = remember { MutableInteractionSource() }
    Column(
        modifier
            .width(side)
            .themedInteractivePress(tokens.style, interaction)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
    ) {
        cover()
        Spacer(Modifier.height(9.dp))
        PlaylistCaption(title, subtitle)
    }
}

@Composable
private fun PlaylistRow(title: String, subtitle: String, onClick: () -> Unit, cover: @Composable () -> Unit) {
    val tokens = LocalUnheardTokens.current
    val interaction = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .themedInteractivePress(tokens.style, interaction)
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 7.dp)
    ) {
        cover()
        Spacer(Modifier.width(14.dp))
        Column { PlaylistCaption(title, subtitle) }
    }
}

@Composable
private fun PlaylistCaption(title: String, subtitle: String) {
    val tokens = LocalUnheardTokens.current
    Text(title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    if (subtitle.isNotEmpty()) {
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun PlaylistPage(
    playlist: UserPlaylist,
    isSyncing: Boolean,
    ytmConnected: Boolean,
    seen: MutableSet<Any>,
    activeTrackId: String?,
    favoriteIds: Set<String>,
    onBack: () -> Unit,
    onPlayAll: (shuffle: Boolean) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    onRemove: (Track) -> Unit,
    onRename: (String) -> Unit,
    onSetLinked: (Boolean) -> Unit,
    onSync: () -> Unit,
    onDelete: (alsoRemote: Boolean) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    var menuOpen by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val renameLabel = tr("Cambiar nombre", "Rename", "Renomear", "Ganti nama", "Переименовать")
    val deleteLabel = tr("Borrar lista", "Delete playlist", "Apagar playlist", "Hapus playlist", "Удалить плейлист")

    if (menuOpen) {
        ThemedSheet(onDismiss = { menuOpen = false }) { close ->
            SheetAction(renameLabel) { close { renaming = true } }
            if (playlist.linked) {
                SheetAction(tr("Sincronizar ahora", "Sync now", "Sincronizar agora", "Sinkronkan sekarang", "Синхронизировать")) { close(onSync) }
                SheetAction(tr("Desconectar de YouTube Music", "Disconnect from YouTube Music", "Desconectar do YouTube Music", "Putuskan dari YouTube Music", "Отвязать от YouTube Music")) {
                    close { onSetLinked(false) }
                }
            } else if (ytmConnected) {
                SheetAction(tr("Conectar con YouTube Music", "Connect to YouTube Music", "Conectar ao YouTube Music", "Hubungkan ke YouTube Music", "Связать с YouTube Music")) {
                    close { onSetLinked(true) }
                }
            }
            SheetAction(deleteLabel) { close { deleting = true } }
        }
    }
    if (renaming) {
        PlaylistDialog(renameLabel, playlist.name, tr("Guardar", "Save", "Salvar", "Simpan", "Сохранить"), null, { renaming = false }) { name, _ -> onRename(name) }
    }
    if (deleting) {
        DeletePlaylistDialog(playlist, deleteLabel, { deleting = false }, onDelete)
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp + LocalChromePadding.current),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "header") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ThemedBackButton(onClick = onBack)
                Spacer(Modifier.weight(1f))
                val label = tr("Opciones de la lista", "Playlist options", "Opções da playlist", "Opsi playlist", "Параметры плейлиста")
                IconTapTarget(onClick = { menuOpen = true }, modifier = Modifier.semantics { contentDescription = label }) {
                    MoreGlyph(tokens.textPrimary)
                }
            }
            Spacer(Modifier.height(14.dp))
            val status = when {
                !playlist.linked -> tr("Solo en Unheard", "Only in Unheard", "Só no Unheard", "Hanya di Unheard", "Только в Unheard")
                isSyncing -> tr("Sincronizando con YouTube Music", "Syncing with YouTube Music", "Sincronizando com o YouTube Music", "Menyinkronkan dengan YouTube Music", "Синхронизация с YouTube Music")
                playlist.isPending -> tr("Pendiente de sincronizar", "Waiting to sync", "Aguardando sincronização", "Menunggu sinkronisasi", "Ожидает синхронизации")
                else -> tr("Conectada a YouTube Music", "Connected to YouTube Music", "Conectada ao YouTube Music", "Terhubung ke YouTube Music", "Связан с YouTube Music")
            }
            DetailHeader(playlist.name, songCount(playlist.tracks.size) + " · " + status, seen) { size, radius, modifier ->
                PlaylistCover(playlist.tracks, size, radius, modifier)
            }
            Spacer(Modifier.height(18.dp))
            if (playlist.tracks.isEmpty()) {
                Text(
                    text = tr(
                        "Mantén pulsada cualquier canción y elige \"Añadir a una lista\".",
                        "Press and hold any song and choose \"Add to playlist\".",
                        "Toque e segure qualquer música e escolha \"Adicionar à playlist\".",
                        "Tekan lama lagu apa pun dan pilih \"Tambah ke playlist\".",
                        "Удерживайте любую песню и выберите «Добавить в плейлист»."
                    ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = tokens.textSecondary,
                    textAlign = if (tokens.isGlass) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                PlayAllRow(onPlayAll)
            }
            Spacer(Modifier.height(18.dp))
        }
        itemsIndexed(playlist.tracks, key = { _, track -> track.videoId }) { index, track ->
            TrackRowItem(
                track = track,
                isActiveTrack = track.videoId == activeTrackId,
                isFavorite = track.videoId in favoriteIds,
                onPlayClick = { onPlayTrack(track) },
                onToggleFavorite = { onToggleFavorite(track) },
                onRemove = { onRemove(track) },
                index = index,
                count = playlist.tracks.size,
                modifier = Modifier
                    .animateItem(fadeInSpec = null, placementSpec = UnheardMotion.expand(tokens.style, IntOffset.VisibilityThreshold))
                    .padding(bottom = 2.dp)
                    .focusIn("row/${track.videoId}", seen, order = index.coerceAtMost(5))
            )
        }
    }
}

@Composable
private fun DeletePlaylistDialog(playlist: UserPlaylist, title: String, onDismiss: () -> Unit, onDelete: (Boolean) -> Unit) {
    val tokens = LocalUnheardTokens.current
    var alsoRemote by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (tokens.isExpressive) tokens.navSurface else tokens.cardSelectedSurface,
        titleContentColor = tokens.textPrimary,
        textContentColor = tokens.textSecondary,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    tr(
                        "\"${playlist.name}\" se borrará de Unheard. No se puede deshacer.",
                        "\"${playlist.name}\" will be deleted from Unheard. This cannot be undone.",
                        "\"${playlist.name}\" será apagada do Unheard. Não é possível desfazer.",
                        "\"${playlist.name}\" akan dihapus dari Unheard. Tidak bisa dibatalkan.",
                        "«${playlist.name}» будет удалён из Unheard. Это нельзя отменить."
                    ),
                    style = MaterialTheme.typography.bodyLarge
                )
                if (playlist.ytmId != null) {
                    ThemedSwitchRow(
                        title = tr("Borrar también en YouTube Music", "Also delete in YouTube Music", "Apagar também no YouTube Music", "Hapus juga di YouTube Music", "Удалить и в YouTube Music"),
                        description = "",
                        checked = alsoRemote,
                        onCheckedChange = { alsoRemote = it }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                onDelete(alsoRemote)
            }) { Text(title, color = tokens.primaryFill, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancelar", "Cancel", "Cancelar", "Batal", "Отмена"), color = tokens.textSecondary)
            }
        }
    )
}
