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
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.chose.unheard.MainActivity
import com.chose.unheard.data.SecureVault
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

@OptIn(UnstableApi::class)
class UnheardPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private var retriedVideoId: String? = null

    companion object {
        const val UNHEARD_SCHEME = "unheard"
        const val UNHEARD_TRACK_HOST = "track"

        fun buildTrackUri(videoId: String): Uri =
            Uri.parse("$UNHEARD_SCHEME://$UNHEARD_TRACK_HOST/$videoId")
    }

    override fun onCreate() {
        super.onCreate()
        val vault = SecureVault(applicationContext)

        // Moderate buffer profile tuned for 3–4 GB RAM devices (Moto G04s / Unisoc T606)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 12_000,
                /* maxBufferMs = */ 30_000,
                /* bufferForPlaybackMs = */ 1_200,
                /* bufferForPlaybackAfterRebufferMs = */ 2_500
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val streamDataSourceFactory = UnheardStreamDataSource.Factory(vault)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(streamDataSourceFactory))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        // Mid-stream link expiry recovery: re-resolve fresh URL once if googlevideo returns HTTP 403 mid-song
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val currentId = player.currentMediaItem?.mediaId ?: return
                val isHttpExpiry = error.cause is HttpDataSource.InvalidResponseCodeException ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS

                if (isHttpExpiry && retriedVideoId != currentId) {
                    retriedVideoId = currentId
                    StreamResolverCache.invalidate(currentId)
                    val resumePos = player.currentPosition.coerceAtLeast(0L)
                    player.seekTo(player.currentMediaItemIndex, resumePos)
                    player.prepare()
                    player.play()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    retriedVideoId = null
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

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        exoPlayer = null
        super.onDestroy()
    }
}
