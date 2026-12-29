package com.chose.unheard.playback

import com.chose.unheard.core.StreamInfo
import com.chose.unheard.core.resolveAudioStreamExcluding
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe in-memory cache of resolved direct audio stream URLs.
 * Supports client-exclusion retries whenever an upstream URL returns HTTP 403.
 */
object StreamResolverCache {

    private val cache = ConcurrentHashMap<String, StreamInfo>()

    fun resolveOrGet(
        videoId: String,
        cookie: String?,
        excludedClients: List<String> = emptyList(),
    ): StreamInfo {
        val nowUnix = (System.currentTimeMillis() / 1000L).toULong()
        if (excludedClients.isEmpty()) {
            val existing = cache[videoId]
            if (existing != null && existing.expiresAtUnix > nowUnix + 120u) {
                return existing
            }
        }

        val fresh = resolveAudioStreamExcluding(
            videoId = videoId,
            cookie = cookie?.takeIf { it.isNotBlank() },
            excludedClients = excludedClients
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
