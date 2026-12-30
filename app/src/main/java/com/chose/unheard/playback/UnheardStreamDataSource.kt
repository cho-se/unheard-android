package com.chose.unheard.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import com.chose.unheard.core.CoreException
import com.chose.unheard.core.StreamInfo
import com.chose.unheard.data.SecureVault
import com.chose.unheard.data.YoutubeCookieBridge
import kotlinx.coroutines.runBlocking
import java.io.IOException

class UnheardStreamException(
    val technicalTag: String,
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Custom Media3 DataSource that resolves YouTube Music streams via Rust's 4-step InnerTube
 * resolver (with 0 ms RAM cache), automatically falls back to an invisible Android WebView
 * session resolver when a mobile carrier IP requires BotGuard / PO Token, and rotates across
 * backup clients on HTTP 403/410.
 */
@OptIn(UnstableApi::class)
class UnheardStreamDataSource(
    private val appContext: Context,
    private val vault: SecureVault,
) : DataSource {

    class Factory(
        context: Context,
        private val vault: SecureVault,
    ) : DataSource.Factory {
        private val appCtx = context.applicationContext
        override fun createDataSource(): DataSource = UnheardStreamDataSource(appCtx, vault)
    }

    private val extraTransferListeners = mutableListOf<TransferListener>()
    private var activeDelegate: HttpDataSource? = null
    private var openedUri: Uri? = null

    override fun addTransferListener(transferListener: TransferListener) {
        extraTransferListeners.add(transferListener)
        activeDelegate?.addTransferListener(transferListener)
    }

    private fun openDirectStream(dataSpec: DataSpec, stream: StreamInfo): Long {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent(stream.userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setKeepPostFor302Redirects(true)
            .setConnectTimeoutMs(6_000)
            .setReadTimeoutMs(10_000)
            .setDefaultRequestProperties(mapOf("Connection" to "keep-alive"))

        val delegate = httpFactory.createDataSource()
        extraTransferListeners.forEach(delegate::addTransferListener)

        val resolvedSpec = dataSpec.buildUpon()
            .setUri(Uri.parse(stream.url))
            .build()

        return try {
            val bytesToRead = delegate.open(resolvedSpec)
            activeDelegate = delegate
            openedUri = delegate.uri ?: Uri.parse(stream.url)
            bytesToRead
        } catch (t: Throwable) {
            runCatching { delegate.close() }
            throw t
        }
    }

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        if (uri.scheme != UnheardPlaybackService.UNHEARD_SCHEME ||
            uri.host != UnheardPlaybackService.UNHEARD_TRACK_HOST
        ) {
            val direct = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(8_000)
                .setReadTimeoutMs(12_000)
                .createDataSource()
            extraTransferListeners.forEach(direct::addTransferListener)
            activeDelegate = direct
            val len = direct.open(dataSpec)
            openedUri = direct.uri
            return len
        }

        val videoId = uri.lastPathSegment?.trim().orEmpty()
        if (videoId.length != 11) {
            throw UnheardStreamException("INVALID_ID", "Invalid videoId: $videoId")
        }

        val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
        val excludedClients = mutableListOf<String>()
        val refreshedOnceClients = HashSet<String>()
        var lastCode = "UNPLAYABLE"
        var lastError: Throwable? = null

        for (attempt in 0 until 6) {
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
                return openDirectStream(dataSpec, stream)
            } catch (httpErr: HttpDataSource.InvalidResponseCodeException) {
                StreamResolverCache.invalidate(videoId)
                lastCode = "${stream.clientUsed}:HTTP ${httpErr.responseCode}"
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

        // Anti-BotGuard / PO Token fallback: execute official YouTube JS in invisible off-screen WebView
        if (lastCode != "Sin red") {
            val webViewStream = runCatching {
                runBlocking {
                    WebViewStreamFallback.resolve(appContext, vault, videoId)
                }
            }.getOrNull()

            if (webViewStream != null) {
                try {
                    return openDirectStream(dataSpec, webViewStream)
                } catch (wvErr: Throwable) {
                    StreamResolverCache.invalidate(videoId)
                    lastCode = "$lastCode | WV:403"
                    lastError = wvErr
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

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val delegate = activeDelegate ?: return C.RESULT_END_OF_INPUT
        return delegate.read(buffer, offset, length)
    }

    override fun getUri(): Uri? = activeDelegate?.uri ?: openedUri

    override fun getResponseHeaders(): Map<String, List<String>> =
        activeDelegate?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            activeDelegate?.close()
        } finally {
            activeDelegate = null
            openedUri = null
        }
    }

    private fun classifyCoreException(ce: CoreException): String {
        val raw = (ce.message ?: "").trim()
        val upper = raw.uppercase()
        if (ce is CoreException.Network || upper.contains("DNS") || upper.contains("CONNECT")) {
            return "Sin red"
        }
        // Preserve compact per-client diagnostic breakdown from Rust (e.g. "VR:LOGIN_REQUIRED | TV:UNPLAYABLE")
        val cleaned = raw
            .removePrefix("Not available:")
            .removePrefix("API error:")
            .trim()
        if (cleaned.contains(":") && cleaned.length <= 96) {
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
