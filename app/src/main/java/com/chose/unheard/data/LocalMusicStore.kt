package com.chose.unheard.data

import android.content.Context
import com.chose.unheard.core.Thumbnail
import com.chose.unheard.core.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Lightweight local persistence for Favorites and Recently Played tracks using Android's built-in org.json.
 * Zero Room/SQLite bloat while keeping local history & favorites instant and atomic.
 */
class LocalMusicStore(context: Context) {

    private val recentFile = File(context.filesDir, "unheard_recent_v1.json")
    private val favoritesFile = File(context.filesDir, "unheard_favorites_v1.json")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()

    private val _recentTracks = MutableStateFlow<List<Track>>(emptyList())
    val recentTracks: StateFlow<List<Track>> = _recentTracks.asStateFlow()

    private val _favoriteTracks = MutableStateFlow<List<Track>>(emptyList())
    val favoriteTracks: StateFlow<List<Track>> = _favoriteTracks.asStateFlow()

    init {
        scope.launch {
            mutex.withLock {
                _recentTracks.value = readTrackList(recentFile)
                _favoriteTracks.value = readTrackList(favoritesFile)
            }
        }
    }

    fun recordPlayed(track: Track) {
        scope.launch {
            mutex.withLock {
                val updated = listOf(track) + _recentTracks.value.filterNot { it.videoId == track.videoId }
                val capped = updated.take(30)
                _recentTracks.value = capped
                writeTrackList(recentFile, capped)
            }
        }
    }

    fun toggleFavorite(track: Track) {
        scope.launch {
            mutex.withLock {
                val current = _favoriteTracks.value
                val exists = current.any { it.videoId == track.videoId }
                val updated = if (exists) {
                    current.filterNot { it.videoId == track.videoId }
                } else {
                    listOf(track) + current
                }
                _favoriteTracks.value = updated
                writeTrackList(favoritesFile, updated)
            }
        }
    }

    fun clearHistory() {
        scope.launch {
            mutex.withLock {
                _recentTracks.value = emptyList()
                runCatching { recentFile.delete() }
            }
        }
    }

    private fun readTrackList(file: File): List<Track> {
        if (!file.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readText())
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val vid = obj.optString("videoId")
                    val title = obj.optString("title")
                    if (vid.isBlank() || title.isBlank()) continue
                    val thumbUrl = obj.optString("thumbUrl")
                    val hiThumbUrl = obj.optString("hiThumbUrl").ifBlank { thumbUrl }
                    val thumbs = buildList {
                        if (thumbUrl.isNotBlank()) add(Thumbnail(thumbUrl, 180u, 180u))
                        if (hiThumbUrl.isNotBlank() && hiThumbUrl != thumbUrl) {
                            add(Thumbnail(hiThumbUrl, 544u, 544u))
                        }
                    }
                    add(
                        Track(
                            videoId = vid,
                            title = title,
                            artist = obj.optString("artist", "YouTube Music"),
                            artistId = obj.optString("artistId").takeIf { it.isNotBlank() },
                            album = obj.optString("album").takeIf { it.isNotBlank() },
                            albumId = obj.optString("albumId").takeIf { it.isNotBlank() },
                            durationSeconds = obj.optInt("durationSeconds", 0).coerceAtLeast(0).toUInt(),
                            durationText = obj.optString("durationText", ""),
                            thumbnails = thumbs,
                            isExplicit = obj.optBoolean("isExplicit", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeTrackList(file: File, tracks: List<Track>) {
        runCatching {
            val arr = JSONArray()
            for (t in tracks) {
                val smallThumb = t.thumbnails.firstOrNull()?.url.orEmpty()
                val bigThumb = t.thumbnails.lastOrNull()?.url.orEmpty()
                arr.put(
                    JSONObject().apply {
                        put("videoId", t.videoId)
                        put("title", t.title)
                        put("artist", t.artist)
                        put("artistId", t.artistId.orEmpty())
                        put("album", t.album.orEmpty())
                        put("albumId", t.albumId.orEmpty())
                        put("durationSeconds", t.durationSeconds.toInt())
                        put("durationText", t.durationText)
                        put("thumbUrl", smallThumb)
                        put("hiThumbUrl", bigThumb)
                        put("isExplicit", t.isExplicit)
                    }
                )
            }
            file.writeText(arr.toString())
        }
    }
}

fun Track.bestThumbnailUrl(highRes: Boolean = false): String {
    if (thumbnails.isEmpty()) return "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
    return if (highRes) {
        thumbnails.maxByOrNull { it.width }?.url ?: thumbnails.last().url
    } else {
        thumbnails.firstOrNull { it.width >= 160u }?.url ?: thumbnails.last().url
    }
}
