package com.chose.unheard.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.HttpDataSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.chose.unheard.core.Thumbnail
import com.chose.unheard.core.Track
import com.chose.unheard.data.YoutubeCookieBridge
import com.chose.unheard.data.bestThumbnailUrl
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.net.UnknownHostException
import kotlin.math.abs

@Immutable
data class PlaybackUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = 0,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val positionAnchorElapsedMs: Long = SystemClock.elapsedRealtime(),
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val errorMessage: String? = null,
) {
    fun interpolatedPositionMs(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Long {
        val liveMs = if (isPlaying && !isBuffering) {
            (positionMs + (nowElapsedMs - positionAnchorElapsedMs).coerceAtLeast(0L))
                .coerceAtMost(if (durationMs > 0L) durationMs else Long.MAX_VALUE)
        } else {
            positionMs
        }
        return liveMs.coerceAtLeast(0L)
    }

    fun interpolatedPositionSec(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Double =
        interpolatedPositionMs(nowElapsedMs).toDouble() / 1000.0
}

class PlayerController(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private val vault = com.chose.unheard.data.SecureVault(appContext)
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var isConnecting: Boolean = false
    private var pendingCommand: ((MediaController) -> Unit)? = null
    private var pendingRadioAppend: Pair<String, List<Track>>? = null
    private var tickerJob: Job? = null
    private var prefetchJob: Job? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    init {
        connectService()
    }

    private fun connectService() {
        if (controller != null || isConnecting) return
        isConnecting = true

        val token = SessionToken(
            appContext,
            ComponentName(appContext, UnheardPlaybackService::class.java)
        )
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                isConnecting = false
                runCatching { future.get() }
                    .onSuccess { mc ->
                        controller = mc
                        attachListener(mc)
                        val queued = pendingCommand
                        pendingCommand = null
                        if (queued != null) {
                            queued.invoke(mc)
                        } else {
                            syncFullSnapshot(mc)
                        }
                        pendingRadioAppend?.let { (vid, tracks) ->
                            pendingRadioAppend = null
                            appendRadioQueue(vid, tracks)
                        }
                        updateProgressTicker(mc.isPlaying)
                    }
                    .onFailure { err ->
                        _state.update {
                            it.copy(
                                isBuffering = false,
                                errorMessage = "Error de servicio (${err.javaClass.simpleName})"
                            )
                        }
                    }
            },
            ContextCompat.getMainExecutor(appContext)
        )
    }

    private fun attachListener(mc: MediaController) {
        mc.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncFullSnapshot(mc)
                updateProgressTicker(isPlaying)
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                syncFullSnapshot(mc)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                syncFullSnapshot(mc)
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                syncFullSnapshot(mc)
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                syncFullSnapshot(mc)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                syncFullSnapshot(mc)
            }

            override fun onPlayerError(error: PlaybackException) {
                val shortReason = formatShortPlaybackError(error)
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = shortReason
                    )
                }
            }
        })
    }

    private fun formatShortPlaybackError(error: PlaybackException): String {
        var cursor: Throwable? = error
        while (cursor != null) {
            when (cursor) {
                is UnheardStreamException -> return cursor.technicalTag
                is HttpDataSource.InvalidResponseCodeException -> return "HTTP ${cursor.responseCode}"
                is UnknownHostException -> return "Sin red"
            }
            val msg = (cursor.message ?: "").uppercase()
            when {
                msg.contains("HTTP 403") || msg.contains("RESPONSE CODE: 403") -> return "HTTP 403"
                msg.contains("LOGIN_REQUIRED") -> return "LOGIN_REQUIRED"
                msg.contains("AGE_RESTRICTED") -> return "AGE_RESTRICTED"
                msg.contains("UNPLAYABLE") -> return "UNPLAYABLE"
                msg.contains("SIN RED") || msg.contains("UNABLE TO RESOLVE HOST") -> return "Sin red"
            }
            cursor = cursor.cause
        }
        return when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Sin red"
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "HTTP 403"
            else -> error.errorCodeName.removePrefix("ERROR_CODE_")
        }
    }

    fun dismissError() {
        _state.update { it.copy(errorMessage = null) }
    }

    /**
     * Drift-only clock supervisor: avoids mutating `PlaybackUiState` every 450ms (which previously
     * recomposed `MainShellScreen` and the entire player tree twice per second!).
     * Leaf seek bars & lyrics interpolate locally from `(positionMs, positionAnchorElapsedMs)`, and
     * `_state` only updates if duration resolves late or audio hardware clock drifts by >650ms.
     */
    private fun updateProgressTicker(playing: Boolean) {
        tickerJob?.cancel()
        if (!playing) return
        tickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                delay(1_800L)
                val mc = controller ?: break
                val actualPos = mc.currentPosition.coerceAtLeast(0L)
                val actualDur = mc.duration.takeIf { it > 0L }
                val snap = _state.value
                val nowElapsed = SystemClock.elapsedRealtime()
                val predictedPos = snap.interpolatedPositionMs(nowElapsed)
                val durChanged = actualDur != null && actualDur != snap.durationMs
                val drifted = abs(actualPos - predictedPos) > 650L
                if (durChanged || drifted) {
                    _state.update { prev ->
                        prev.copy(
                            positionMs = actualPos,
                            positionAnchorElapsedMs = nowElapsed,
                            durationMs = actualDur ?: prev.durationMs,
                        )
                    }
                }
            }
        }
    }

    private fun syncFullSnapshot(mc: MediaController) {
        val count = mc.mediaItemCount
        val items = buildList(count) {
            for (i in 0 until count) {
                mediaItemToTrack(mc.getMediaItemAt(i))?.let { add(it) }
            }
        }
        val currentIdx = mc.currentMediaItemIndex.coerceAtLeast(0)
        val activeTrack = mc.currentMediaItem?.let(::mediaItemToTrack)
            ?: items.getOrNull(currentIdx)
            ?: _state.value.currentTrack
        val fallbackDurMs = (activeTrack?.durationSeconds?.toLong() ?: 0L) * 1000L
        val resolvedDurMs = mc.duration.takeIf { it > 0L } ?: fallbackDurMs

        _state.update {
            it.copy(
                currentTrack = activeTrack,
                queue = if (items.isNotEmpty()) items else it.queue,
                currentIndex = currentIdx,
                isPlaying = mc.isPlaying,
                isBuffering = mc.playbackState == Player.STATE_BUFFERING,
                durationMs = resolvedDurMs,
                positionMs = mc.currentPosition.coerceAtLeast(0L),
                positionAnchorElapsedMs = SystemClock.elapsedRealtime(),
                shuffleEnabled = mc.shuffleModeEnabled,
                repeatMode = mc.repeatMode,
                errorMessage = if (mc.playbackState == Player.STATE_READY || mc.isPlaying) null else it.errorMessage
            )
        }
    }

    fun playTracks(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        val targetTrack = tracks[safeIdx]

        // Immediate optimistic UI update so Mini-Player responds on the exact tap frame
        _state.update {
            it.copy(
                currentTrack = targetTrack,
                queue = tracks,
                currentIndex = safeIdx,
                isBuffering = true,
                positionMs = 0L,
                positionAnchorElapsedMs = SystemClock.elapsedRealtime(),
                durationMs = targetTrack.durationSeconds.toLong() * 1000L,
                errorMessage = null
            )
        }

        val action: (MediaController) -> Unit = { mc ->
            val mediaItems = tracks.map(::trackToMediaItem)
            mc.shuffleModeEnabled = shuffle
            mc.setMediaItems(mediaItems, safeIdx, 0L)
            mc.prepare()
            mc.play()
            syncFullSnapshot(mc)
        }

        // Lookahead prefetch for the next 2 tracks in the queue on Dispatchers.IO
        val nextTwoIds = tracks.drop(safeIdx + 1).take(2).map { it.videoId }
        if (nextTwoIds.isNotEmpty()) {
            prefetchJob?.cancel()
            prefetchJob = scope.launch(Dispatchers.IO) {
                StreamResolverCache.prefetch(nextTwoIds, YoutubeCookieBridge.getEffectiveCookies(vault))
            }
        }

        val mc = controller
        if (mc != null) {
            action(mc)
        } else {
            pendingCommand = action
            connectService()
        }
    }

    fun appendRadioQueue(currentVideoId: String, radioTracks: List<Track>) {
        val mc = controller
        if (mc == null) {
            pendingRadioAppend = currentVideoId to radioTracks
            return
        }
        val activeId = mc.currentMediaItem?.mediaId ?: _state.value.currentTrack?.videoId
        if (activeId != currentVideoId) return

        val existingIds = buildSet {
            for (i in 0 until mc.mediaItemCount) {
                add(mc.getMediaItemAt(i).mediaId)
            }
            add(currentVideoId)
        }
        val freshTracks = radioTracks
            .filter { it.videoId.length == 11 && it.videoId !in existingIds }
            .take(25)
        val fresh = freshTracks.map(::trackToMediaItem)
        if (fresh.isNotEmpty()) {
            mc.addMediaItems(fresh)
            syncFullSnapshot(mc)
            val upcomingTwo = freshTracks.take(2).map { it.videoId }
            prefetchJob?.cancel()
            prefetchJob = scope.launch(Dispatchers.IO) {
                StreamResolverCache.prefetch(upcomingTwo, YoutubeCookieBridge.getEffectiveCookies(vault))
            }
        }
    }

    /**
     * Puts a song right after the current one. Starts it when nothing is loaded.
     * Returns whether it really is the next one: with shuffle on, the player picks its place.
     */
    fun playNext(track: Track): Boolean {
        val mc = controller
        if (mc == null || mc.mediaItemCount == 0) {
            playTracks(listOf(track))
            return true
        }
        mc.addMediaItem(mc.currentMediaItemIndex + 1, trackToMediaItem(track))
        syncFullSnapshot(mc)
        return !mc.shuffleModeEnabled
    }

    fun togglePlayPause() {
        val mc = controller
        if (mc == null) {
            val current = _state.value.currentTrack
            if (current != null) {
                playTracks(_state.value.queue.ifEmpty { listOf(current) }, _state.value.currentIndex)
            } else {
                connectService()
            }
            return
        }
        if (mc.isPlaying) {
            mc.pause()
        } else {
            _state.update { it.copy(errorMessage = null) }
            if (mc.playbackState == Player.STATE_IDLE || mc.playbackState == Player.STATE_ENDED) {
                if (mc.playbackState == Player.STATE_ENDED) mc.seekTo(0L)
                mc.prepare()
            }
            mc.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val mc = controller ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        mc.seekTo(clamped)
        _state.update {
            it.copy(
                positionMs = clamped,
                positionAnchorElapsedMs = SystemClock.elapsedRealtime()
            )
        }
    }

    fun skipNext() {
        val mc = controller ?: return
        if (mc.hasNextMediaItem()) {
            _state.update { it.copy(errorMessage = null, isBuffering = true) }
            mc.seekToNextMediaItem()
            mc.play()
        }
    }

    fun skipPrevious() {
        val mc = controller ?: return
        _state.update { it.copy(errorMessage = null) }
        if (mc.currentPosition > 3_500L || !mc.hasPreviousMediaItem()) {
            mc.seekTo(0L)
        } else {
            mc.seekToPreviousMediaItem()
            mc.play()
        }
    }

    fun jumpToQueueIndex(index: Int) {
        val mc = controller ?: return
        if (index in 0 until mc.mediaItemCount) {
            _state.update { it.copy(errorMessage = null, isBuffering = true) }
            mc.seekTo(index, 0L)
            mc.prepare()
            mc.play()
        }
    }

    fun toggleShuffle() {
        val mc = controller ?: return
        mc.shuffleModeEnabled = !mc.shuffleModeEnabled
    }

    fun cycleRepeatMode() {
        val mc = controller ?: return
        mc.repeatMode = when (mc.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun release() {
        tickerJob?.cancel()
        prefetchJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        isConnecting = false
    }

    private fun trackToMediaItem(track: Track): MediaItem {
        val hiArt = track.bestThumbnailUrl(highRes = true)
        val loArt = track.bestThumbnailUrl(highRes = false)
        val extras = Bundle().apply {
            putString("video_id", track.videoId)
            putString("title", track.title)
            putString("artist", track.artist)
            putString("artist_id", track.artistId)
            putString("album", track.album)
            putString("album_id", track.albumId)
            putInt("duration_sec", track.durationSeconds.toInt())
            putString("duration_txt", track.durationText)
            putString("thumb_lo", loArt)
            putString("thumb_hi", hiArt)
            putBoolean("is_explicit", track.isExplicit)
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(Uri.parse(hiArt))
            .setExtras(extras)
            .build()

        return MediaItem.Builder()
            .setMediaId(track.videoId)
            .setUri(UnheardPlaybackService.buildTrackUri(track.videoId))
            .setMediaMetadata(metadata)
            .build()
    }

    private fun mediaItemToTrack(item: MediaItem): Track? {
        val meta = item.mediaMetadata
        val extras = meta.extras
        val vid = extras?.getString("video_id")?.takeIf { it.isNotBlank() }
            ?: item.mediaId.takeIf { it.isNotBlank() }
            ?: return null
        val title = extras?.getString("title")
            ?: meta.title?.toString()
            ?: return null
        val artist = extras?.getString("artist")
            ?: meta.artist?.toString()
            ?: "YouTube Music"
        val loArt = extras?.getString("thumb_lo").orEmpty()
        val hiArt = extras?.getString("thumb_hi")
            ?: meta.artworkUri?.toString().orEmpty()
        val thumbs = buildList {
            if (loArt.isNotBlank()) add(Thumbnail(loArt, 180u, 180u))
            if (hiArt.isNotBlank() && hiArt != loArt) add(Thumbnail(hiArt, 544u, 544u))
        }
        return Track(
            videoId = vid,
            title = title,
            artist = artist,
            artistId = extras?.getString("artist_id"),
            album = extras?.getString("album") ?: meta.albumTitle?.toString(),
            albumId = extras?.getString("album_id"),
            durationSeconds = (extras?.getInt("duration_sec", 0) ?: 0).coerceAtLeast(0).toUInt(),
            durationText = extras?.getString("duration_txt").orEmpty(),
            thumbnails = thumbs,
            isExplicit = extras?.getBoolean("is_explicit", false) ?: false,
        )
    }
}
