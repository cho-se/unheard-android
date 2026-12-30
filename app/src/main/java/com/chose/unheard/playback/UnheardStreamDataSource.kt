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
import androidx.media3.datasource.BaseDataSource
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
import androidx.media3.exoplayer.source.ProgressiveMediaSource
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
import kotlin.math.min

class UnheardStreamException(
    val technicalTag: String,
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Dynamic Media3 `MediaSource.Factory` that:
 * 1. Resolves tracks asynchronously on `Dispatchers.IO` (`0 ms` on Rust RAM cache hit).
 * 2. Streams progressive `googlevideo.com` URLs via `ChunkedRangeDataSource` (`512 KiB` `&range=start-end`
 *    URL query chunks + `Accept-Encoding: identity`), eliminating CDN throttling and wasted pre-probe opens.
 * 3. Transparently auto-refreshes stale/403 URLs mid-stream or on replay without surfacing `! HTTP 403`.
 * 4. Switches cleanly to `HlsMediaSource` (`MimeTypes.APPLICATION_M3U8`) when `stream.isHls` is active.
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
                resolveInitialStream(videoId)
            }

            playbackHandler.post {
                if (isReleased) return@post

                outcome.fold(
                    onSuccess = { stream ->
                        val isHls = stream.isHls ||
                            stream.mimeType.equals("application/x-mpegURL", ignoreCase = true)

                        val child: MediaSource = if (isHls) {
                            val hlsHttpFactory = buildHlsHttpFactory(stream)
                            val delegateFactory = DefaultMediaSourceFactory(hlsHttpFactory).also { f ->
                                drmProvider?.let(f::setDrmSessionManagerProvider)
                                loadErrorPolicy?.let(f::setLoadErrorHandlingPolicy)
                            }
                            val hlsItem = originalMediaItem.buildUpon()
                                .setUri(Uri.parse(stream.url))
                                .setMimeType(MimeTypes.APPLICATION_M3U8)
                                .build()
                            delegateFactory.createMediaSource(hlsItem)
                        } else {
                            val chunkedFactory = DataSource.Factory {
                                ChunkedRangeDataSource(
                                    videoId = videoId,
                                    initialStream = stream,
                                    vault = vault
                                )
                            }
                            val progFactory = ProgressiveMediaSource.Factory(chunkedFactory).also { f ->
                                drmProvider?.let(f::setDrmSessionManagerProvider)
                                loadErrorPolicy?.let(f::setLoadErrorHandlingPolicy)
                            }
                            val progItem = originalMediaItem.buildUpon()
                                .setUri(Uri.parse(stream.url))
                                .setMimeType(null)
                                .build()
                            progFactory.createMediaSource(progItem)
                        }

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

    private fun buildHlsHttpFactory(stream: StreamInfo): DefaultHttpDataSource.Factory =
        DefaultHttpDataSource.Factory()
            .setUserAgent(stream.userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setKeepPostFor302Redirects(true)
            .setConnectTimeoutMs(6_000)
            .setReadTimeoutMs(10_000)
            .setDefaultRequestProperties(mapOf("Connection" to "keep-alive"))

    private suspend fun resolveInitialStream(videoId: String): StreamInfo {
        if (videoId.length != 11) {
            throw UnheardStreamException("INVALID_ID", "Invalid videoId: $videoId")
        }

        val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
        var lastCode: String
        var lastError: Throwable? = null

        try {
            val stream = StreamResolverCache.resolveOrGet(
                videoId = videoId,
                cookie = cookie,
                excludedClients = emptyList()
            )
            if (stream.isHls) {
                // Verify HLS manifest reachability once before committing to HlsMediaSource
                try {
                    val probe = buildHlsHttpFactory(stream).createDataSource()
                    try {
                        probe.open(DataSpec.Builder().setUri(Uri.parse(stream.url)).build())
                    } finally {
                        runCatching { probe.close() }
                    }
                    return stream
                } catch (hlsErr: HttpDataSource.InvalidResponseCodeException) {
                    if (hlsErr.responseCode == 403 || hlsErr.responseCode == 410) {
                        val refreshed = StreamResolverCache.refresh(
                            videoId = videoId,
                            failedClient = stream.clientUsed,
                            excludeFailedClient = true,
                            cookie = cookie
                        )
                        return refreshed
                    }
                    throw hlsErr
                }
            }
            return stream
        } catch (ce: CoreException) {
            lastCode = classifyCoreException(ce)
            lastError = ce
        } catch (httpErr: HttpDataSource.InvalidResponseCodeException) {
            StreamResolverCache.invalidate(videoId)
            lastCode = "HTTP ${httpErr.responseCode}"
            lastError = httpErr
        } catch (t: Throwable) {
            lastCode = "Error de servicio"
            lastError = t
        }

        // Last-resort anti-BotGuard 4G fallback via attached 1dp x 1dp WebView on m.youtube.com
        if (lastCode != "Sin red") {
            val webViewStream = runCatching {
                WebViewStreamFallback.resolve(appContext, vault, videoId)
            }.getOrNull()

            if (webViewStream != null) {
                return webViewStream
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

/**
 * Clean-room `512 KiB` `&range={start}-{end}` chunked progressive `DataSource` for `googlevideo.com`:
 * - Appends `&range=start-end` directly to the stream URL with `Accept-Encoding: identity` (no open-ended
 *   `Range: bytes=0-` requests that trigger `googlevideo.com` throttling or 2nd-play `HTTP 403`).
 * - Transparently catches `HTTP 403` / `410` on any chunk (including cached replays and mid-song IP changes),
 *   refreshes/rotates the stream URL via `unheard-core`, and resumes at the exact byte offset `readPosition`
 *   so ExoPlayer's extractor never sees an interruption.
 */
@OptIn(UnstableApi::class)
private class ChunkedRangeDataSource(
    private val videoId: String,
    initialStream: StreamInfo,
    private val vault: SecureVault,
) : BaseDataSource(/* isNetwork = */ true) {

    companion object {
        private const val CHUNK_BYTES = 512L * 1024L
        private const val MAX_REFRESH_RETRIES = 5
        private val RANGE_QUERY_REGEX = Regex("""([?&])range=\d+-\d+(&?)""")
    }

    private var currentStream: StreamInfo = initialStream
    private var totalBytes: Long = initialStream.contentLength?.toLong() ?: C.LENGTH_UNSET.toLong()
    private val refreshedSameClientOnce = HashSet<String>()

    private var activeHttp: DefaultHttpDataSource? = null
    private var activeSpec: DataSpec? = null
    private var readPosition: Long = 0L
    private var endPositionExclusive: Long = C.LENGTH_UNSET.toLong()
    private var chunkEndInclusive: Long = -1L
    private var isOpened: Boolean = false

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        activeSpec = dataSpec
        readPosition = dataSpec.position

        endPositionExclusive = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> readPosition + dataSpec.length
            totalBytes != C.LENGTH_UNSET.toLong() -> totalBytes
            else -> C.LENGTH_UNSET.toLong()
        }

        openNextChunk()

        isOpened = true
        transferStarted(dataSpec)

        return when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.length
            totalBytes != C.LENGTH_UNSET.toLong() -> (totalBytes - dataSpec.position).coerceAtLeast(0L)
            else -> C.LENGTH_UNSET.toLong()
        }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (endPositionExclusive != C.LENGTH_UNSET.toLong() && readPosition >= endPositionExclusive) {
            return C.RESULT_END_OF_INPUT
        }

        if (activeHttp == null || readPosition > chunkEndInclusive) {
            closeActiveChunkQuietly()
            if (!openNextChunk()) {
                return C.RESULT_END_OF_INPUT
            }
        }

        val http = activeHttp ?: return C.RESULT_END_OF_INPUT
        val remainingInChunk = (chunkEndInclusive - readPosition + 1L).coerceAtLeast(1L)
        val toRead = min(length.toLong(), remainingInChunk).toInt()
        val bytesRead = http.read(buffer, offset, toRead)

        if (bytesRead == C.RESULT_END_OF_INPUT) {
            val reachedBeforeChunkEnd = readPosition <= chunkEndInclusive
            closeActiveChunkQuietly()
            if (reachedBeforeChunkEnd && totalBytes == C.LENGTH_UNSET.toLong()) {
                // Server returned fewer bytes than the 512 KiB chunk because true EOF was reached
                totalBytes = readPosition
                endPositionExclusive = readPosition
                return C.RESULT_END_OF_INPUT
            }
            if (!openNextChunk()) {
                return C.RESULT_END_OF_INPUT
            }
            val retryHttp = activeHttp ?: return C.RESULT_END_OF_INPUT
            val retryToRead = min(length.toLong(), (chunkEndInclusive - readPosition + 1L).coerceAtLeast(1L)).toInt()
            val retryRead = retryHttp.read(buffer, offset, retryToRead)
            if (retryRead == C.RESULT_END_OF_INPUT) return C.RESULT_END_OF_INPUT
            readPosition += retryRead
            bytesTransferred(retryRead)
            return retryRead
        }

        readPosition += bytesRead
        bytesTransferred(bytesRead)
        return bytesRead
    }

    override fun getUri(): Uri? = activeHttp?.uri ?: Uri.parse(currentStream.url)

    override fun close() {
        closeActiveChunkQuietly()
        if (isOpened) {
            isOpened = false
            transferEnded()
        }
        activeSpec = null
    }

    private fun openNextChunk(): Boolean {
        val maxEndInclusive = when {
            endPositionExclusive != C.LENGTH_UNSET.toLong() -> endPositionExclusive - 1L
            totalBytes != C.LENGTH_UNSET.toLong() -> totalBytes - 1L
            else -> Long.MAX_VALUE
        }
        if (readPosition > maxEndInclusive) {
            return false
        }

        var lastHttpError: IOException? = null

        for (attempt in 0 until MAX_REFRESH_RETRIES) {
            val recomputedMaxEnd = when {
                endPositionExclusive != C.LENGTH_UNSET.toLong() -> endPositionExclusive - 1L
                totalBytes != C.LENGTH_UNSET.toLong() -> totalBytes - 1L
                else -> Long.MAX_VALUE
            }
            if (readPosition > recomputedMaxEnd) return false

            val targetEnd = min(readPosition + CHUNK_BYTES - 1L, recomputedMaxEnd)
            val chunkUrl = buildRangeQueryUrl(currentStream.url, readPosition, targetEnd)
            val chunkSpec = DataSpec.Builder()
                .setUri(Uri.parse(chunkUrl))
                .build()

            val http = DefaultHttpDataSource.Factory()
                .setUserAgent(currentStream.userAgent)
                .setAllowCrossProtocolRedirects(true)
                .setKeepPostFor302Redirects(true)
                .setConnectTimeoutMs(6_000)
                .setReadTimeoutMs(10_000)
                .setDefaultRequestProperties(
                    mapOf(
                        "Accept-Encoding" to "identity",
                        "Connection" to "keep-alive"
                    )
                )
                .createDataSource()

            try {
                val reportedLen = http.open(chunkSpec)
                if (reportedLen == 0L) {
                    runCatching { http.close() }
                    totalBytes = readPosition
                    endPositionExclusive = readPosition
                    return false
                }
                if (reportedLen > 0L && reportedLen < (targetEnd - readPosition + 1L)) {
                    // Last partial chunk of a stream whose total contentLength wasn't declared upfront
                    chunkEndInclusive = readPosition + reportedLen - 1L
                    if (totalBytes == C.LENGTH_UNSET.toLong()) {
                        totalBytes = readPosition + reportedLen
                        if (endPositionExclusive == C.LENGTH_UNSET.toLong()) {
                            endPositionExclusive = totalBytes
                        }
                    }
                } else {
                    chunkEndInclusive = targetEnd
                }
                activeHttp = http
                return true
            } catch (codeErr: HttpDataSource.InvalidResponseCodeException) {
                runCatching { http.close() }
                lastHttpError = codeErr
                if (codeErr.responseCode != 403 && codeErr.responseCode != 410) {
                    throw codeErr
                }

                // Transparently invalidate & refresh stream URL in-place!
                val failedClient = currentStream.clientUsed
                val excludeFailed = !refreshedSameClientOnce.add(failedClient)
                val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
                val fresh = try {
                    StreamResolverCache.refresh(
                        videoId = videoId,
                        failedClient = failedClient,
                        excludeFailedClient = excludeFailed,
                        cookie = cookie
                    )
                } catch (_: Throwable) {
                    throw codeErr
                }

                if (fresh.isHls) {
                    // Cache HLS stream so UnheardPlaybackService's instant recovery switches to HlsMediaSource
                    StreamResolverCache.cacheExternal(fresh)
                    throw codeErr
                }

                currentStream = fresh
                if (totalBytes == C.LENGTH_UNSET.toLong() && fresh.contentLength != null) {
                    totalBytes = fresh.contentLength!!.toLong()
                    if (activeSpec?.length == C.LENGTH_UNSET.toLong()) {
                        endPositionExclusive = totalBytes
                    }
                }
            } catch (ioErr: IOException) {
                runCatching { http.close() }
                throw ioErr
            }
        }

        throw lastHttpError ?: IOException("Stream chunk refresh exhausted for $videoId")
    }

    private fun buildRangeQueryUrl(rawUrl: String, start: Long, endInclusive: Long): String {
        val stripped = rawUrl.replace(RANGE_QUERY_REGEX) { match ->
            val lead = match.groupValues[1]
            val trail = match.groupValues[2]
            if (lead == "?" && trail == "&") "?" else if (trail == "&") lead else ""
        }
        val sep = if (stripped.contains('?')) '&' else '?'
        return "${stripped}${sep}range=${start}-${endInclusive}"
    }

    private fun closeActiveChunkQuietly() {
        val existing = activeHttp ?: return
        activeHttp = null
        chunkEndInclusive = -1L
        runCatching { existing.close() }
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
