package com.chose.unheard.playback

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.source.CompositeMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ForwardingTimeline
import androidx.media3.exoplayer.source.MediaPeriod
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.upstream.Allocator
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.chose.unheard.core.CoreException
import com.chose.unheard.core.StreamInfo
import com.chose.unheard.data.SecureVault
import com.chose.unheard.data.YoutubeCookieBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.IOException

class UnheardStreamException(
    val technicalTag: String,
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Dynamic Media3 `MediaSource.Factory` that resolves each track asynchronously on `Dispatchers.IO`
 * (0 ms on Rust RAM cache hit), verifies CDN reachability before selecting the container pipeline,
 * automatically switches between `HlsMediaSource` (`MimeTypes.APPLICATION_M3U8` when `stream.isHls`)
 * and `ProgressiveMediaSource` (`audio/webm` / `audio/mp4`), rotates across InnerTube clients on
 * HTTP 403/410 without ever dropping `IOS` from diagnostics, and falls back to `WebViewStreamFallback`
 * (`https://m.youtube.com/watch?v={id}`) when carrier 4G enforces BotGuard.
 */
@OptIn(UnstableApi::class)
class UnheardMediaSourceFactory(
    context: Context,
    private val vault: SecureVault,
) : MediaSource.Factory {

    private val appContext = context.applicationContext
    private var drmProvider: DrmSessionManagerProvider? = null
    private var loadErrorPolicy: LoadErrorHandlingPolicy? = null

    override fun setDrmSessionManagerProvider(
        drmSessionManagerProvider: DrmSessionManagerProvider,
    ): MediaSource.Factory {
        this.drmProvider = drmSessionManagerProvider
        return this
    }

    override fun setLoadErrorHandlingPolicy(
        loadErrorHandlingPolicy: LoadErrorHandlingPolicy,
    ): MediaSource.Factory {
        this.loadErrorPolicy = loadErrorHandlingPolicy
        return this
    }

    override fun getSupportedTypes(): IntArray =
        intArrayOf(C.CONTENT_TYPE_OTHER, C.CONTENT_TYPE_HLS)

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val uri = mediaItem.localConfiguration?.uri
        val isUnheardTrack = uri != null &&
            uri.scheme == UnheardPlaybackService.UNHEARD_SCHEME &&
            uri.host == UnheardPlaybackService.UNHEARD_TRACK_HOST

        if (!isUnheardTrack) {
            val directFactory = DefaultMediaSourceFactory(
                DefaultHttpDataSource.Factory()
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(8_000)
                    .setReadTimeoutMs(12_000)
            )
            drmProvider?.let(directFactory::setDrmSessionManagerProvider)
            loadErrorPolicy?.let(directFactory::setLoadErrorHandlingPolicy)
            return directFactory.createMediaSource(mediaItem)
        }

        return UnheardResolvingMediaSource(
            appContext = appContext,
            vault = vault,
            originalMediaItem = mediaItem,
            drmProvider = drmProvider,
            loadErrorPolicy = loadErrorPolicy
        )
    }
}

@OptIn(UnstableApi::class)
private class UnheardResolvingMediaSource(
    private val appContext: Context,
    private val vault: SecureVault,
    private val originalMediaItem: MediaItem,
    private val drmProvider: DrmSessionManagerProvider?,
    private val loadErrorPolicy: LoadErrorHandlingPolicy?,
) : CompositeMediaSource<Unit>() {

    private val resolveScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var resolveJob: Job? = null
    private var activeChild: MediaSource? = null
    private var isReleased: Boolean = true

    override fun getMediaItem(): MediaItem = originalMediaItem

    override fun prepareSourceInternal(mediaTransferListener: TransferListener?) {
        super.prepareSourceInternal(mediaTransferListener)
        isReleased = false
        val playbackHandler = Handler(Looper.myLooper() ?: Looper.getMainLooper())
        val videoId = originalMediaItem.mediaId.trim()
            .ifBlank { originalMediaItem.localConfiguration?.uri?.lastPathSegment?.trim().orEmpty() }

        resolveJob?.cancel()
        resolveJob = resolveScope.launch {
            val outcome = runCatching {
                resolveAndVerifyStream(videoId)
            }

            playbackHandler.post {
                if (isReleased) return@post

                outcome.fold(
                    onSuccess = { stream ->
                        val httpFactory = buildHttpFactoryForStream(stream)
                        val delegateFactory = DefaultMediaSourceFactory(httpFactory).also { f ->
                            drmProvider?.let(f::setDrmSessionManagerProvider)
                            loadErrorPolicy?.let(f::setLoadErrorHandlingPolicy)
                        }

                        val builder = originalMediaItem.buildUpon()
                            .setUri(Uri.parse(stream.url))
                        if (stream.isHls || stream.mimeType.equals("application/x-mpegURL", ignoreCase = true)) {
                            builder.setMimeType(MimeTypes.APPLICATION_M3U8)
                        } else {
                            builder.setMimeType(null)
                        }

                        val child = delegateFactory.createMediaSource(builder.build())
                        activeChild = child
                        prepareChildSource(Unit, child)
                    },
                    onFailure = { err ->
                        val streamErr = err as? UnheardStreamException
                            ?: UnheardStreamException("Error de servicio", err.message ?: "Stream error", err)
                        val failingFactory = DefaultMediaSourceFactory(
                            DataSource.Factory { FailingDataSource(streamErr) }
                        )
                        val dummyItem = originalMediaItem.buildUpon()
                            .setUri(Uri.parse("https://localhost/unheard_error"))
                            .setMimeType(null)
                            .build()
                        val child = failingFactory.createMediaSource(dummyItem)
                        activeChild = child
                        prepareChildSource(Unit, child)
                    }
                )
            }
        }
    }

    override fun onChildSourceInfoRefreshed(
        childSourceId: Unit,
        mediaSource: MediaSource,
        newTimeline: Timeline,
    ) {
        refreshSourceInfo(
            object : ForwardingTimeline(newTimeline) {
                override fun getWindow(
                    windowIndex: Int,
                    window: Window,
                    defaultPositionProjectionUs: Long,
                ): Window {
                    super.getWindow(windowIndex, window, defaultPositionProjectionUs)
                    window.mediaItem = originalMediaItem
                    return window
                }
            }
        )
    }

    override fun createPeriod(
        id: MediaSource.MediaPeriodId,
        allocator: Allocator,
        startPositionUs: Long,
    ): MediaPeriod = checkNotNull(activeChild).createPeriod(id, allocator, startPositionUs)

    override fun releasePeriod(mediaPeriod: MediaPeriod) {
        activeChild?.releasePeriod(mediaPeriod)
    }

    override fun releaseSourceInternal() {
        isReleased = true
        resolveJob?.cancel()
        resolveJob = null
        activeChild = null
        super.releaseSourceInternal()
    }

    private fun buildHttpFactoryForStream(stream: StreamInfo): DefaultHttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            .setUserAgent(stream.userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setKeepPostFor302Redirects(true)
            .setConnectTimeoutMs(6_000)
            .setReadTimeoutMs(10_000)
            .setDefaultRequestProperties(mapOf("Connection" to "keep-alive"))

    /**
     * Probes 2 bytes (for progressive audio) or manifest header (for HLS) to confirm `googlevideo.com`
     * returns HTTP 200/206 before building `HlsMediaSource` vs `ProgressiveMediaSource`.
     */
    private fun probeStreamReachable(stream: StreamInfo) {
        val probeSource = buildHttpFactoryForStream(stream).createDataSource()
        val specBuilder = DataSpec.Builder().setUri(Uri.parse(stream.url))
        if (!stream.isHls) {
            specBuilder.setPosition(0L).setLength(2L)
        }
        try {
            probeSource.open(specBuilder.build())
        } finally {
            runCatching { probeSource.close() }
        }
    }

    private suspend fun resolveAndVerifyStream(videoId: String): StreamInfo {
        if (videoId.length != 11) {
            throw UnheardStreamException("INVALID_ID", "Invalid videoId: $videoId")
        }

        val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
        val excludedClients = mutableListOf<String>()
        val refreshedOnceClients = HashSet<String>()
        var lastCode = "UNPLAYABLE"
        var lastError: Throwable? = null

        for (attempt in 0 until 7) {
            val stream = try {
                StreamResolverCache.resolveOrGet(
                    videoId = videoId,
                    cookie = cookie,
                    excludedClients = excludedClients
                )
            } catch (ce: CoreException) {
                lastCode = classifyCoreException(ce)
                lastError = ce
                break
            } catch (t: Throwable) {
                lastCode = "Error de servicio"
                lastError = t
                break
            }

            try {
                probeStreamReachable(stream)
                return stream
            } catch (httpErr: HttpDataSource.InvalidResponseCodeException) {
                StreamResolverCache.invalidate(videoId)
                lastCode = "${stream.clientUsed}:CDN_${httpErr.responseCode}"
                lastError = httpErr
                if (httpErr.responseCode == 403 || httpErr.responseCode == 410) {
                    if (!refreshedOnceClients.add(stream.clientUsed)) {
                        excludedClients.add(stream.clientUsed)
                    }
                    continue
                } else {
                    break
                }
            } catch (ioErr: IOException) {
                StreamResolverCache.invalidate(videoId)
                lastCode = "Sin red"
                lastError = ioErr
                excludedClients.add(stream.clientUsed)
                if (attempt >= 1) break
            }
        }

        // Anti-BotGuard 4G fallback via attached 1dp x 1dp WebView on https://m.youtube.com/watch?v={id}
        if (lastCode != "Sin red") {
            val webViewStream = runCatching {
                WebViewStreamFallback.resolve(appContext, vault, videoId)
            }.getOrNull()

            if (webViewStream != null) {
                try {
                    probeStreamReachable(webViewStream)
                    return webViewStream
                } catch (wvErr: HttpDataSource.InvalidResponseCodeException) {
                    StreamResolverCache.invalidate(videoId)
                    lastCode = "$lastCode | WV:${wvErr.responseCode}"
                    lastError = wvErr
                } catch (wvIo: Throwable) {
                    StreamResolverCache.invalidate(videoId)
                    lastCode = "$lastCode | WV:ERR"
                    lastError = wvIo
                }
            } else {
                lastCode = "$lastCode | WV:TIMEOUT"
            }
        }

        throw UnheardStreamException(
            technicalTag = lastCode,
            message = "$lastCode ($videoId)",
            cause = lastError
        )
    }

    private fun classifyCoreException(ce: CoreException): String {
        val raw = (ce.message ?: "").trim()
        val upper = raw.uppercase()
        if (ce is CoreException.Network || upper.contains("DNS") || upper.contains("CONNECT")) {
            return "Sin red"
        }
        val cleaned = raw
            .removePrefix("Not available:")
            .removePrefix("API error:")
            .trim()
        if (cleaned.contains(":") && cleaned.length <= 130) {
            return cleaned
        }
        return when {
            upper.contains("LOGIN_REQUIRED") -> "LOGIN_REQUIRED"
            upper.contains("AGE_") || upper.contains("CONTENT_CHECK") -> "AGE_RESTRICTED"
            upper.contains("403") -> "HTTP 403"
            else -> "UNPLAYABLE"
        }
    }
}

@OptIn(UnstableApi::class)
private class FailingDataSource(private val error: IOException) : DataSource {
    override fun addTransferListener(transferListener: TransferListener) = Unit
    override fun open(dataSpec: DataSpec): Long = throw error
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int = C.RESULT_END_OF_INPUT
    override fun getUri(): Uri? = null
    override fun close() = Unit
}
