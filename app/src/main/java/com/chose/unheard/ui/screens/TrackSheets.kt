package com.chose.unheard.ui.screens

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.chose.unheard.core.Track
import com.chose.unheard.data.UserPlaylist
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.components.CheckmarkVector
import com.chose.unheard.ui.components.PlusGlyph
import com.chose.unheard.ui.components.SizedArtworkImage
import com.chose.unheard.ui.components.ThemedSwitchRow
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.theme.LocalUnheardTokens
import kotlinx.coroutines.launch

/** Themed bottom sheet. The content receives a function that runs something once the sheet is gone. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ThemedSheet(onDismiss: () -> Unit, content: @Composable ColumnScope.(close: (() -> Unit) -> Unit) -> Unit) {
    val tokens = LocalUnheardTokens.current
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val corner = if (tokens.isExpressive) 34.dp else 16.dp
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = state,
        shape = RoundedCornerShape(topStart = corner, topEnd = corner),
        containerColor = if (tokens.isExpressive) tokens.navSurface else tokens.cardSelectedSurface,
        contentColor = tokens.textPrimary,
        dragHandle = { BottomSheetDefaults.DragHandle(color = tokens.textMuted) },
    ) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 12.dp)) {
            content { then ->
                scope.launch { state.hide() }.invokeOnCompletion {
                    onDismiss()
                    then()
                }
            }
        }
    }
}

@Composable
internal fun SheetAction(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = LocalUnheardTokens.current.textPrimary,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 15.dp)
    )
}

@Composable
private fun SheetSongHeader(track: Track) {
    val tokens = LocalUnheardTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp)
    ) {
        SizedArtworkImage(
            url = track.bestThumbnailUrl(highRes = false),
            targetSize = 56.dp,
            contentDescription = null,
            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(tokens.thumbRadius))
        )
        Spacer(Modifier.width(14.dp))
        Column {
            Text(track.title, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun TrackMenuSheet(
    track: Track,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onToggleFavorite: () -> Unit,
    onPlayNext: () -> Unit,
    onRadio: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onOpenArtist: () -> Unit,
    onOpenAlbum: (() -> Unit)?,
) {
    val context = LocalContext.current
    ThemedSheet(onDismiss) { close ->
        SheetSongHeader(track)
        SheetAction(
            if (isFavorite) {
                tr("Quitar me gusta", "Remove like", "Remover curtida", "Batal suka", "Убрать отметку")
            } else {
                tr("Me gusta", "Like", "Curtir", "Suka", "Нравится")
            }
        ) { close(onToggleFavorite) }
        SheetAction(tr("Reproducir a continuación", "Play next", "Tocar a seguir", "Putar berikutnya", "Играть следующим")) { close(onPlayNext) }
        SheetAction(tr("Añadir a una lista", "Add to playlist", "Adicionar à playlist", "Tambah ke playlist", "Добавить в плейлист")) { close(onAddToPlaylist) }
        SheetAction(tr("Empezar radio", "Start radio", "Iniciar rádio", "Mulai radio", "Запустить радио")) { close(onRadio) }
        SheetAction(tr("Ver artista", "View artist", "Ver artista", "Lihat artis", "Открыть исполнителя")) { close(onOpenArtist) }
        if (onOpenAlbum != null) {
            SheetAction(tr("Ver álbum", "View album", "Ver álbum", "Lihat album", "Открыть альбом")) { close(onOpenAlbum) }
        }
        SheetAction(tr("Compartir", "Share", "Compartilhar", "Bagikan", "Поделиться")) {
            close {
                val send = Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_TEXT, "https://music.youtube.com/watch?v=${track.videoId}")
                context.startActivity(Intent.createChooser(send, null))
            }
        }
    }
}

@Composable
internal fun AddToPlaylistSheet(
    track: Track,
    playlists: List<UserPlaylist>,
    onDismiss: () -> Unit,
    onAdd: (UserPlaylist) -> Unit,
    onCreate: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    ThemedSheet(onDismiss) { close ->
        SheetSongHeader(track)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { close(onCreate) }
                .padding(horizontal = 24.dp, vertical = 10.dp)
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(52.dp)) { PlusGlyph(tokens.primaryFill, 26.dp) }
            Spacer(Modifier.width(14.dp))
            Text(newPlaylistLabel(), style = MaterialTheme.typography.titleMedium, color = tokens.primaryFill)
        }
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(playlists, key = { it.id }) { playlist ->
                val has = playlist.tracks.any { it.videoId == track.videoId }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { close { onAdd(playlist) } }
                        .padding(horizontal = 24.dp, vertical = 8.dp)
                ) {
                    PlaylistCover(playlist.tracks, 52.dp, tokens.thumbRadius)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(playlist.name, style = MaterialTheme.typography.titleMedium, color = tokens.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(playlistSummary(playlist), style = MaterialTheme.typography.bodyMedium, color = tokens.textSecondary, maxLines = 1)
                    }
                    if (has) CheckmarkVector(color = tokens.primaryFill, size = 18.dp)
                }
            }
        }
    }
}

@Composable
internal fun newPlaylistLabel(): String = tr("Nueva lista", "New playlist", "Nova playlist", "Playlist baru", "Новый плейлист")

/** Name of a playlist and, when it is a new one, whether YouTube Music should have it too. */
@Composable
internal fun PlaylistDialog(
    title: String,
    initialName: String,
    confirm: String,
    /** `null` hides the choice, for playlists that already exist. */
    ytmConnected: Boolean?,
    onDismiss: () -> Unit,
    onConfirm: (name: String, linked: Boolean) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    var name by remember { mutableStateOf(initialName) }
    var linked by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = if (tokens.isExpressive) tokens.navSurface else tokens.cardSelectedSurface,
        titleContentColor = tokens.textPrimary,
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                ThemedTextField(
                    value = name,
                    onValueChange = { name = it.take(100) },
                    placeholder = tr("Nombre de la lista", "Playlist name", "Nome da playlist", "Nama playlist", "Название плейлиста"),
                    useMonospace = false
                )
                when (ytmConnected) {
                    null -> Unit
                    true -> ThemedSwitchRow(
                        title = tr("Conectar con YouTube Music", "Connect to YouTube Music", "Conectar ao YouTube Music", "Hubungkan ke YouTube Music", "Связать с YouTube Music"),
                        description = tr(
                            "Se crea también en tu cuenta, como lista privada, y los cambios van en los dos sentidos",
                            "Also created in your account as a private playlist, with changes going both ways",
                            "Também é criada na sua conta, como playlist privada, com mudanças nos dois sentidos",
                            "Juga dibuat di akunmu sebagai playlist pribadi, perubahan berlaku dua arah",
                            "Создаётся и в вашем аккаунте как закрытый, изменения идут в обе стороны"
                        ),
                        checked = linked,
                        onCheckedChange = { linked = it }
                    )
                    false -> Text(
                        text = tr(
                            "Solo se guardará en Unheard. Para conectarla, inicia sesión en YouTube Music desde Ajustes.",
                            "It will only be saved in Unheard. To connect it, sign in to YouTube Music from Settings.",
                            "Só será salva no Unheard. Para conectá-la, entre no YouTube Music em Ajustes.",
                            "Hanya disimpan di Unheard. Untuk menghubungkannya, masuk ke YouTube Music dari Setelan.",
                            "Сохранится только в Unheard. Чтобы связать его, войдите в YouTube Music в настройках."
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                onDismiss()
                onConfirm(name.trim(), linked)
            }) {
                Text(confirm, color = if (name.isNotBlank()) tokens.primaryFill else tokens.textMuted, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(tr("Cancelar", "Cancel", "Cancelar", "Batal", "Отмена"), color = tokens.textSecondary)
            }
        }
    )
}
