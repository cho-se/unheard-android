package com.chose.unheard.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.chose.unheard.MainActivity
import com.chose.unheard.data.SecureVault
import com.chose.unheard.data.YoutubeCookieBridge
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

@OptIn(UnstableApi::class)
class UnheardPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private val retryCountsByTrack = HashMap<String, Int>()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var lookaheadJob: Job? = null

    companion object {
        const val UNHEARD_SCHEME = "unheard"
        const val UNHEARD_TRACK_HOST = "track"

        fun buildTrackUri(videoId: String): Uri =
            Uri.parse("$UNHEARD_SCHEME://$UNHEARD_TRACK_HOST/$videoId")
    }

    override fun onCreate() {
        super.onCreate()
        val vault = SecureVault(applicationContext)

        // Sub-500ms instant start profile (Metrolist / Aeri style) tuned for Moto G04s RAM
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 30_000,
                /* bufferForPlaybackMs = */ 400,
                /* bufferForPlaybackAfterRebufferMs = */ 1_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val mediaSourceFactory = UnheardMediaSourceFactory(applicationContext, vault)

        // Disable video tracks so HLS (.m3u8) manifests strictly stream audio-only on 4G mobile data
        val trackSelector = DefaultTrackSelector(this).apply {
            parameters = buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
                .build()
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        fun scheduleQueueLookahead() {
            val total = player.mediaItemCount
            val currIdx = player.currentMediaItemIndex
            if (currIdx < 0 || total <= 1) return
            val upcomingIds = buildList {
                for (offset in 1..2) {
                    val idx = currIdx + offset
                    if (idx in 0 until total) {
                        val id = player.getMediaItemAt(idx).mediaId.trim()
                        if (id.length == 11) add(id)
                    }
                }
            }
            if (upcomingIds.isEmpty()) return
            lookaheadJob?.cancel()
            lookaheadJob = serviceScope.launch {
                StreamResolverCache.prefetch(upcomingIds, YoutubeCookieBridge.getEffectiveCookies(vault))
            }
        }

        // Automatic silent recovery on HTTP 403/410 (up to 3 silent retries per track, preserving exact ms)
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val currentId = player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() } ?: return
                val isRecoverableHttp = isRecoverableHttpExpiry(error)
                val attemptsSoFar = retryCountsByTrack[currentId] ?: 0

                if (isRecoverableHttp && attemptsSoFar < 3) {
                    retryCountsByTrack[currentId] = attemptsSoFar + 1
                    val resumePos = player.currentPosition.coerceAtLeast(0L)
                    val targetIdx = player.currentMediaItemIndex.coerceAtLeast(0)
                    serviceScope.launch {
                        // Pre-warm replacement stream (excluding previous client on retry >= 2) before re-preparing
                        val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
                        runCatching {
                            StreamResolverCache.refresh(
                                videoId = currentId,
                                failedClient = if (attemptsSoFar >= 1) "VISIONOS" else null,
                                excludeFailedClient = attemptsSoFar >= 1,
                                cookie = cookie
                            )
                        }.onFailure {
                            StreamResolverCache.invalidate(currentId)
                        }
                        kotlinx.coroutines.withContext(Dispatchers.Main) {
                            if (exoPlayer === player && player.currentMediaItem?.mediaId == currentId) {
                                player.seekTo(targetIdx, resumePos)
                                player.prepare()
                                player.play()
                            }
                        }
                    }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                scheduleQueueLookahead()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    player.currentMediaItem?.mediaId?.let(retryCountsByTrack::remove)
                    scheduleQueueLookahead()
                }
            }
        })

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivityPi = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        // CRITICAL Media3 fix: MediaItem.localConfiguration (uri) is stripped across MediaController Binder IPC.
        // Hydrating each MediaItem's URI in onAddMediaItems ensures ExoPlayer always receives unheard://track/{id}.
        val sessionCallback = object : MediaSession.Callback {
            override fun onAddMediaItems(
                mediaSession: MediaSession,
                controller: MediaSession.ControllerInfo,
                mediaItems: MutableList<MediaItem>,
            ): ListenableFuture<MutableList<MediaItem>> {
                val hydrated = mediaItems.map { item ->
                    if (item.localConfiguration?.uri != null) {
                        item
                    } else {
                        val vid = item.mediaId.trim()
                            .ifBlank { item.mediaMetadata.extras?.getString("video_id").orEmpty() }
                        item.buildUpon()
                            .setMediaId(vid)
                            .setUri(buildTrackUri(vid))
                            .build()
                    }
                }.toMutableList()
                return Futures.immediateFuture(hydrated)
            }
        }

        exoPlayer = player
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPi)
            .setCallback(sessionCallback)
            .build()
    }

    private fun isRecoverableHttpExpiry(error: PlaybackException): Boolean {
        if (error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS) return true
        var cursor: Throwable? = error
        while (cursor != null) {
            if (cursor is HttpDataSource.InvalidResponseCodeException) {
                return cursor.responseCode == 403 || cursor.responseCode == 410 || cursor.responseCode == 503
            }
            val msg = (cursor.message ?: "").uppercase()
            if (msg.contains("403") || msg.contains("410")) return true
            cursor = cursor.cause
        }
        return false
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        lookaheadJob?.cancel()
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        exoPlayer = null
        super.onDestroy()
    }
}
