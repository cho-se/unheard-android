package com.chose.unheard.playback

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
import com.chose.unheard.data.SecureVault
import java.io.IOException

class UnheardStreamException(
    val technicalTag: String,
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

/**
 * Custom Media3 DataSource that resolves YouTube Music streams via Rust just-in-time,
 * configures DefaultHttpDataSource.Factory().setUserAgent(stream.userAgent) directly,
 * and automatically rotates through backup InnerTube clients if a stream returns HTTP 403/410.
 */
@OptIn(UnstableApi::class)
class UnheardStreamDataSource(
    private val vault: SecureVault,
) : DataSource {

    class Factory(private val vault: SecureVault) : DataSource.Factory {
        override fun createDataSource(): DataSource = UnheardStreamDataSource(vault)
    }

    private val extraTransferListeners = mutableListOf<TransferListener>()
    private var activeDelegate: HttpDataSource? = null
    private var openedUri: Uri? = null

    override fun addTransferListener(transferListener: TransferListener) {
        extraTransferListeners.add(transferListener)
        activeDelegate?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        if (uri.scheme != UnheardPlaybackService.UNHEARD_SCHEME ||
            uri.host != UnheardPlaybackService.UNHEARD_TRACK_HOST
        ) {
            val direct = DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(12_000)
                .setReadTimeoutMs(15_000)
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

        val cookie = vault.ytmCookies?.takeIf { it.isNotBlank() }
        val excludedClients = mutableListOf<String>()
        val refreshedOnceClients = HashSet<String>()
        var lastCode = "UNPLAYABLE"
        var lastError: Throwable? = null

        for (attempt in 0 until 5) {
            val stream = try {
                StreamResolverCache.resolveOrGet(
                    videoId = videoId,
                    cookie = cookie,
                    excludedClients = excludedClients
                )
            } catch (ce: CoreException) {
                val tag = classifyCoreException(ce)
                throw UnheardStreamException(tag, ce.message ?: tag, lastError ?: ce)
            } catch (t: Throwable) {
                throw UnheardStreamException("Error de servicio", t.message ?: "Rust FFI error", t)
            }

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

            try {
                val bytesToRead = delegate.open(resolvedSpec)
                activeDelegate = delegate
                openedUri = delegate.uri ?: Uri.parse(stream.url)
                return bytesToRead
            } catch (httpErr: HttpDataSource.InvalidResponseCodeException) {
                runCatching { delegate.close() }
                StreamResolverCache.invalidate(videoId)
                lastCode = "HTTP ${httpErr.responseCode}"
                lastError = httpErr
                if (httpErr.responseCode == 403 || httpErr.responseCode == 410) {
                    // First 403/410 may be an expired cached URL: re-resolve once with the same client,
                    // and if a freshly resolved URL also fails, rotate to the next fallback client.
                    if (!refreshedOnceClients.add(stream.clientUsed)) {
                        excludedClients.add(stream.clientUsed)
                    }
                    continue
                } else {
                    break
                }
            } catch (ioErr: IOException) {
                runCatching { delegate.close() }
                StreamResolverCache.invalidate(videoId)
                lastCode = "Sin red"
                lastError = ioErr
                excludedClients.add(stream.clientUsed)
                if (attempt >= 1) break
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
        val msg = (ce.message ?: "").uppercase()
        return when {
            ce is CoreException.Network || msg.contains("NETWORK") || msg.contains("DNS") || msg.contains("CONNECT") -> "Sin red"
            msg.contains("LOGIN_REQUIRED") -> "LOGIN_REQUIRED"
            msg.contains("AGE_") || msg.contains("CONTENT_CHECK") -> "AGE_RESTRICTED"
            msg.contains("403") -> "HTTP 403"
            msg.contains("UNPLAYABLE") -> "UNPLAYABLE"
            else -> "UNPLAYABLE"
        }
    }
}
