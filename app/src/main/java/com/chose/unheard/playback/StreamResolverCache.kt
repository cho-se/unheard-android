package com.chose.unheard.playback

import com.chose.unheard.core.StreamInfo
import com.chose.unheard.core.cacheExternalStream
import com.chose.unheard.core.clearStreamCache
import com.chose.unheard.core.invalidateCachedStream
import com.chose.unheard.core.prefetchStreams
import com.chose.unheard.core.refreshAudioStream
import com.chose.unheard.core.resolveAudioStream
import com.chose.unheard.core.resolveAudioStreamExcluding

/**
 * Bridge to the Rust 4-hour 200-entry in-memory stream URL cache (`0 ms` cache hits)
 * with lookahead prefetching, WebView session caching, and client-exclusion retry support.
 */
object StreamResolverCache {

    fun resolveOrGet(
        videoId: String,
        cookie: String?,
        excludedClients: List<String> = emptyList(),
    ): StreamInfo {
        val cleanCookie = cookie?.takeIf { it.isNotBlank() }
        return if (excludedClients.isEmpty()) {
            resolveAudioStream(videoId = videoId, cookie = cleanCookie)
        } else {
            resolveAudioStreamExcluding(
                videoId = videoId,
                cookie = cleanCookie,
                excludedClients = excludedClients
            )
        }
    }

    fun refresh(
        videoId: String,
        failedClient: String?,
        excludeFailedClient: Boolean,
        cookie: String?,
    ): StreamInfo {
        return refreshAudioStream(
            videoId = videoId,
            failedClient = failedClient?.takeIf { it.isNotBlank() },
            excludeFailedClient = excludeFailedClient,
            cookie = cookie?.takeIf { it.isNotBlank() }
        )
    }

    fun cacheExternal(stream: StreamInfo) {
        runCatching { cacheExternalStream(stream) }
    }

    fun prefetch(videoIds: List<String>, cookie: String?) {
        val distinctIds = videoIds
            .map { it.trim() }
            .filter { it.length == 11 }
            .distinct()
        if (distinctIds.isEmpty()) return
        runCatching {
            prefetchStreams(
                videoIds = distinctIds,
                cookie = cookie?.takeIf { it.isNotBlank() }
            )
        }
    }

    fun invalidate(videoId: String) {
        runCatching { invalidateCachedStream(videoId) }
    }

    fun clearAll() {
        runCatching { clearStreamCache() }
    }
}
