package com.chose.unheard.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.chose.unheard.core.Thumbnail
import com.chose.unheard.core.Track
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
    /**
     * Exact 60fps interpolated playback position in seconds without polling ExoPlayer every 16ms.
     */
    fun interpolatedPositionSec(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Double {
        val liveMs = if (isPlaying && !isBuffering) {
            (positionMs + (nowElapsedMs - positionAnchorElapsedMs).coerceAtLeast(0L))
                .coerceAtMost(if (durationMs > 0L) durationMs else Long.MAX_VALUE)
        } else {
            positionMs
        }
        return (liveMs.coerceAtLeast(0L)).toDouble() / 1000.0
    }
}

class PlayerController(
    context: Context,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var tickerJob: Job? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    init {
        connectService()
    }

    private fun connectService() {
        val token = SessionToken(
            appContext,
            ComponentName(appContext, UnheardPlaybackService::class.java)
        )
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { mc ->
                    controller = mc
                    attachListener(mc)
                    syncFullSnapshot(mc)
                    updateProgressTicker(mc.isPlaying)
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
                _state.update {
                    it.copy(
                        isBuffering = false,
                        errorMessage = error.localizedMessage ?: "Playback error"
                    )
                }
            }
        })
    }

    private fun updateProgressTicker(playing: Boolean) {
        tickerJob?.cancel()
        if (!playing) return
        tickerJob = scope.launch(Dispatchers.Main) {
            while (isActive) {
                delay(500L)
                val mc = controller ?: break
                _state.update { prev ->
                    prev.copy(
                        positionMs = mc.currentPosition.coerceAtLeast(0L),
                        positionAnchorElapsedMs = SystemClock.elapsedRealtime(),
                        durationMs = mc.duration.takeIf { it > 0L } ?: prev.durationMs,
                    )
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
        val fallbackDurMs = (activeTrack?.durationSeconds?.toLong() ?: 0L) * 1000L
        val resolvedDurMs = mc.duration.takeIf { it > 0L } ?: fallbackDurMs

        _state.update {
            it.copy(
                currentTrack = activeTrack,
                queue = items,
                currentIndex = currentIdx,
                isPlaying = mc.isPlaying,
                isBuffering = mc.playbackState == Player.STATE_BUFFERING,
                durationMs = resolvedDurMs,
                positionMs = mc.currentPosition.coerceAtLeast(0L),
                positionAnchorElapsedMs = SystemClock.elapsedRealtime(),
                shuffleEnabled = mc.shuffleModeEnabled,
                repeatMode = mc.repeatMode,
                errorMessage = if (mc.playbackState == Player.STATE_READY) null else it.errorMessage
            )
        }
    }

    fun playTracks(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val safeIdx = startIndex.coerceIn(0, tracks.lastIndex)
        val mediaItems = tracks.map(::trackToMediaItem)
        val mc = controller
        if (mc == null) {
            connectService()
            return
        }
        mc.shuffleModeEnabled = shuffle
        mc.setMediaItems(mediaItems, safeIdx, 0L)
        mc.prepare()
        mc.play()
        syncFullSnapshot(mc)
    }

    fun appendRadioQueue(currentVideoId: String, radioTracks: List<Track>) {
        val mc = controller ?: return
        if (mc.currentMediaItem?.mediaId != currentVideoId) return
        val existingIds = buildSet {
            for (i in 0 until mc.mediaItemCount) {
                add(mc.getMediaItemAt(i).mediaId)
            }
        }
        val fresh = radioTracks
            .filter { it.videoId.length == 11 && it.videoId !in existingIds }
            .take(25)
            .map(::trackToMediaItem)
        if (fresh.isNotEmpty()) {
            mc.addMediaItems(fresh)
            syncFullSnapshot(mc)
        }
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.isPlaying) {
            mc.pause()
        } else {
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
            mc.seekToNextMediaItem()
        }
    }

    fun skipPrevious() {
        val mc = controller ?: return
        if (mc.currentPosition > 3_500L || !mc.hasPreviousMediaItem()) {
            mc.seekTo(0L)
        } else {
            mc.seekToPreviousMediaItem()
        }
    }

    fun jumpToQueueIndex(index: Int) {
        val mc = controller ?: return
        if (index in 0 until mc.mediaItemCount) {
            mc.seekTo(index, 0L)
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
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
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
