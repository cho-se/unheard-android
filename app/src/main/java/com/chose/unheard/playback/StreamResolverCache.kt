package com.chose.unheard.playback

import com.chose.unheard.core.StreamInfo
import com.chose.unheard.core.resolveAudioStream
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe in-memory cache of resolved direct audio stream URLs.
 * Automatically re-resolves via Rust when a link is within 2 minutes of expiring or evicted on HTTP 403.
 */
object StreamResolverCache {

    private val cache = ConcurrentHashMap<String, StreamInfo>()

    fun resolveOrGet(videoId: String, cookie: String?): StreamInfo {
        val nowUnix = (System.currentTimeMillis() / 1000L).toULong()
        val existing = cache[videoId]
        if (existing != null && existing.expiresAtUnix > nowUnix + 120u) {
            return existing
        }

        val fresh = resolveAudioStream(
            videoId = videoId,
            cookie = cookie?.takeIf { it.isNotBlank() }
        )
        cache[videoId] = fresh
        return fresh
    }

    fun invalidate(videoId: String) {
        cache.remove(videoId)
    }

    fun clearAll() {
        cache.clear()
    }
}
