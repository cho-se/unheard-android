package com.chose.unheard.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.chose.unheard.MainActivity
import com.chose.unheard.data.SecureVault
import java.io.IOException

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

        // Moderate buffer profile tuned for 3–4 GB RAM devices (e.g. Moto G04s)
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 12_000,
                /* maxBufferMs = */ 30_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val upstreamHttpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(15_000)

        // Just-in-time stream URL resolver calling Rust unheard-core right when ExoPlayer loads each track
        val resolvingFactory = ResolvingDataSource.Factory(upstreamHttpFactory) { dataSpec: DataSpec ->
            val uri = dataSpec.uri
            if (uri.scheme == UNHEARD_SCHEME && uri.host == UNHEARD_TRACK_HOST) {
                val videoId = uri.lastPathSegment?.trim().orEmpty()
                if (videoId.length != 11) {
                    throw IOException("Invalid videoId in URI: $uri")
                }
                try {
                    val stream = StreamResolverCache.resolveOrGet(videoId, vault.ytmCookies)
                    val mergedHeaders = HashMap(dataSpec.httpRequestHeaders).apply {
                        put("User-Agent", stream.userAgent)
                    }
                    dataSpec.buildUpon()
                        .setUri(Uri.parse(stream.streamUrl))
                        .setHttpRequestHeaders(mergedHeaders)
                        .build()
                } catch (e: Throwable) {
                    throw IOException("Failed to resolve stream for $videoId", e)
                }
            } else {
                dataSpec
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        // Automatically evict & re-resolve once if an upstream googlevideo link expired (HTTP 403)
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val currentId = player.currentMediaItem?.mediaId ?: return
                val isHttpExpiry = error.cause is HttpDataSource.InvalidResponseCodeException ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
                    error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED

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

        exoPlayer = player
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(sessionActivityPi)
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
