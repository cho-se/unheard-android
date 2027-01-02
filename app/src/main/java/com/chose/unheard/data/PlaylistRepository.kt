package com.chose.unheard.data

import android.content.Context
import android.os.SystemClock
import android.util.AtomicFile
import androidx.compose.runtime.Immutable
import com.chose.unheard.core.Track
import com.chose.unheard.core.createYtmPlaylist
import com.chose.unheard.core.deleteYtmPlaylist
import com.chose.unheard.core.renameYtmPlaylist
import com.chose.unheard.core.syncYtmPlaylist
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Playlist made in Unheard. A [linked] one mirrors a playlist of the user's YouTube Music account: every
 * edit lands here first and waits in the pending fields until the account has it.
 */
@Immutable
data class UserPlaylist(
    val id: String,
    val name: String,
    val tracks: List<Track> = emptyList(),
    val linked: Boolean = false,
    /** `null` while a linked playlist has not been created in the account yet. */
    val ytmId: String? = null,
    val pendingAdd: List<String> = emptyList(),
    val pendingRemove: List<String> = emptyList(),
    val pendingRename: Boolean = false,
) {
    val isPending: Boolean
        get() = linked && (ytmId == null || pendingAdd.isNotEmpty() || pendingRemove.isNotEmpty() || pendingRename)
}

/** How long YouTube Music may keep answering with the state from before an edit. */
private const val SETTLE_MS = 120_000L

class PlaylistRepository(context: Context, private val cookies: () -> String?) {
    private val file = AtomicFile(File(context.filesDir, "unheard_playlists_v1.json"))
    private val stateLock = Mutex()
    private val syncLock = Mutex()
    private var loaded = false

    private val _playlists = MutableStateFlow<List<UserPlaylist>>(emptyList())
    val playlists: StateFlow<List<UserPlaylist>> = _playlists.asStateFlow()

    private val _syncing = MutableStateFlow<Set<String>>(emptySet())
    val syncing: StateFlow<Set<String>> = _syncing.asStateFlow()

    /** `playlist/song` to the moment its last edit was accepted by the account. */
    private val justSent = ConcurrentHashMap<String, Long>()

    suspend fun load() = edit { it }

    suspend fun create(name: String, linked: Boolean, tracks: List<Track> = emptyList()): UserPlaylist {
        val playlist = UserPlaylist(
            id = UUID.randomUUID().toString(),
            name = name.trim(),
            tracks = tracks.distinctBy { it.videoId },
            linked = linked
        )
        edit { listOf(playlist) + it }
        return playlist
    }

    /** Returns false when the song was already in the playlist. */
    suspend fun add(id: String, track: Track): Boolean {
        var added = false
        editOne(id) { p ->
            if (p.tracks.any { it.videoId == track.videoId }) return@editOne p
            added = true
            p.copy(
                tracks = p.tracks + track,
                pendingAdd = if (p.linked) p.pendingAdd + track.videoId else p.pendingAdd,
                pendingRemove = p.pendingRemove - track.videoId
            )
        }
        return added
    }

    suspend fun remove(id: String, videoId: String) = editOne(id) { p ->
        p.copy(
            tracks = p.tracks.filterNot { it.videoId == videoId },
            pendingAdd = p.pendingAdd - videoId,
            pendingRemove = if (p.linked) (p.pendingRemove - videoId) + videoId else p.pendingRemove
        )
    }

    suspend fun rename(id: String, name: String) = editOne(id) { p ->
        if (name.isBlank()) p else p.copy(name = name.trim(), pendingRename = p.linked && p.ytmId != null)
    }

    /** Turning the link off leaves the copy in YouTube Music as it is. */
    suspend fun setLinked(id: String, linked: Boolean) = editOne(id) { p ->
        if (p.linked == linked) p else p.copy(
            linked = linked, ytmId = null, pendingAdd = emptyList(), pendingRemove = emptyList(), pendingRename = false
        )
    }

    /** Returns false when the copy in the account could not be deleted. The local one is always gone. */
    suspend fun delete(id: String, alsoRemote: Boolean): Boolean = syncLock.withLock {
        val ytmId = _playlists.value.firstOrNull { it.id == id }?.ytmId
        edit { list -> list.filterNot { it.id == id } }
        if (!alsoRemote || ytmId == null) return true
        val cookie = cookies()?.takeIf { it.isNotBlank() } ?: return false
        return attempt { deleteYtmPlaylist(ytmId, cookie) } != null
    }

    /** Pushes what is pending and brings what changed in the account. Returns false if it has to be retried. */
    suspend fun sync(id: String): Boolean = syncLock.withLock {
        val p = _playlists.value.firstOrNull { it.id == id } ?: return true
        if (!p.linked) return true
        val cookie = cookies()?.takeIf { it.isNotBlank() } ?: return false
        _syncing.update { it + id }
        try {
            attempt { push(p, cookie) } != null
        } finally {
            _syncing.update { it - id }
        }
    }

    private suspend fun push(p: UserPlaylist, cookie: String) {
        val ytmId = p.ytmId
        if (ytmId == null) {
            val sent = p.tracks.map { it.videoId }
            val newId = withContext(Dispatchers.IO) { createYtmPlaylist(p.name, sent, cookie) }
            markSent(p.id, sent)
            editOne(p.id) { now ->
                // Songs edited while the request was on its way still have to be sent.
                val current = now.tracks.map { it.videoId }
                now.copy(
                    ytmId = newId,
                    pendingAdd = current - sent.toSet(),
                    pendingRemove = sent - current.toSet(),
                    pendingRename = now.name != p.name
                )
            }
            return
        }

        if (p.pendingRename) {
            withContext(Dispatchers.IO) { renameYtmPlaylist(ytmId, p.name, cookie) }
            editOne(p.id) { it.copy(pendingRename = it.name != p.name) }
        }
        val remote = withContext(Dispatchers.IO) { syncYtmPlaylist(ytmId, p.pendingAdd, p.pendingRemove, cookie) }
        markSent(p.id, p.pendingAdd + p.pendingRemove)
        editOne(p.id) { now -> now.mergedWith(remote, sent = p) }
    }

    private fun UserPlaylist.mergedWith(remote: List<Track>, sent: UserPlaylist): UserPlaylist {
        val rest = copy(
            pendingAdd = pendingAdd - sent.pendingAdd.toSet(),
            pendingRemove = pendingRemove - sent.pendingRemove.toSet()
        )
        // An empty answer is more likely a changed page than an emptied playlist, so it deletes nothing.
        if (remote.isEmpty()) return rest
        val now = SystemClock.elapsedRealtime()
        fun fresh(videoId: String) = justSent["$id/$videoId"]?.let { now - it < SETTLE_MS } == true
        val local = tracks.mapTo(HashSet()) { it.videoId }
        val known = remote.mapTo(HashSet()) { it.videoId }
        val kept = remote.filter { it.videoId in local || (it.videoId !in rest.pendingRemove && !fresh(it.videoId)) }
        val own = tracks.filter { it.videoId !in known && (it.videoId in rest.pendingAdd || fresh(it.videoId)) }
        return rest.copy(tracks = (kept + own).distinctBy { it.videoId })
    }

    private fun markSent(id: String, videoIds: List<String>) {
        val now = SystemClock.elapsedRealtime()
        videoIds.forEach { justSent["$id/$it"] = now }
    }

    private suspend fun <T : Any> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    private suspend fun editOne(id: String, change: (UserPlaylist) -> UserPlaylist) =
        edit { list -> list.map { if (it.id == id) change(it) else it } }

    private suspend fun edit(change: (List<UserPlaylist>) -> List<UserPlaylist>) = withContext(Dispatchers.IO) {
        stateLock.withLock {
            if (!loaded) {
                _playlists.value = read()
                loaded = true
            }
            val before = _playlists.value
            val after = change(before)
            if (after != before) {
                _playlists.value = after
                write(after)
            }
        }
    }

    private fun read(): List<UserPlaylist> {
        if (!file.baseFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(file.readFully().decodeToString())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                UserPlaylist(
                    id = o.getString("id"),
                    name = o.getString("name"),
                    tracks = o.getJSONArray("tracks").let { t ->
                        (0 until t.length()).mapNotNull { trackFromJson(t.optJSONObject(it)) }
                    },
                    linked = o.optBoolean("linked"),
                    ytmId = o.optString("ytmId").takeIf { it.isNotBlank() },
                    pendingAdd = o.strings("pendingAdd"),
                    pendingRemove = o.strings("pendingRemove"),
                    pendingRename = o.optBoolean("pendingRename"),
                )
            }
        }.getOrElse {
            // Kept aside, because the next edit would otherwise overwrite playlists that may be recoverable.
            file.baseFile.copyTo(File(file.baseFile.path + ".bad"), overwrite = true)
            emptyList()
        }
    }

    private fun JSONObject.strings(key: String): List<String> =
        optJSONArray(key)?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()

    private fun write(list: List<UserPlaylist>) {
        val json = JSONArray(
            list.map { p ->
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("tracks", JSONArray(p.tracks.map { it.toJson() }))
                    .put("linked", p.linked)
                    .put("ytmId", p.ytmId.orEmpty())
                    .put("pendingAdd", JSONArray(p.pendingAdd))
                    .put("pendingRemove", JSONArray(p.pendingRemove))
                    .put("pendingRename", p.pendingRename)
            }
        )
        val out = file.startWrite()
        try {
            out.write(json.toString().toByteArray())
            file.finishWrite(out)
        } catch (e: java.io.IOException) {
            file.failWrite(out)
        }
    }
}
