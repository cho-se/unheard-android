package com.chose.unheard.ui

import android.app.Application
import android.webkit.CookieManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.chose.unheard.core.ArtistPage
import com.chose.unheard.core.BrowseDetails
import com.chose.unheard.core.CoreException
import com.chose.unheard.core.HomeSection
import com.chose.unheard.core.LyricDocument
import com.chose.unheard.core.LyricSourceProvider
import com.chose.unheard.core.MediaCollectionItem
import com.chose.unheard.core.MediaItemKind
import com.chose.unheard.core.RegisterResponse
import com.chose.unheard.core.SearchFilter
import com.chose.unheard.core.Track
import com.chose.unheard.core.UnheardProfile
import com.chose.unheard.core.clearLyricsCache
import com.chose.unheard.core.fetchLyricsBundle
import com.chose.unheard.core.getArtistPage
import com.chose.unheard.core.getArtistShelf
import com.chose.unheard.core.getBrowseDetails
import com.chose.unheard.core.getBrowseShelves
import com.chose.unheard.core.getHomeFeed
import com.chose.unheard.core.getHomeFeedPage
import com.chose.unheard.core.getPlaylistTracks
import com.chose.unheard.core.getSearchSuggestions
import com.chose.unheard.core.getUpNext
import com.chose.unheard.core.getUserLibrary
import com.chose.unheard.core.registerUnheardAccount
import com.chose.unheard.core.searchMusic
import com.chose.unheard.core.toggleLyricVote
import com.chose.unheard.core.unheardCoreVersion
import com.chose.unheard.core.verifyUnheardToken
import com.chose.unheard.data.AppLanguage
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.LocalMusicStore
import com.chose.unheard.data.PlaylistRepository
import com.chose.unheard.data.PreferencesRepository
import com.chose.unheard.data.SecureVault
import com.chose.unheard.data.UiSettings
import com.chose.unheard.data.UserPlaylist
import com.chose.unheard.data.UserPreferencesState
import com.chose.unheard.data.YoutubeCookieBridge
import com.chose.unheard.i18n.translate
import com.chose.unheard.playback.PlaybackUiState
import com.chose.unheard.playback.PlayerController
import com.chose.unheard.playback.StreamResolverCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.runtime.Immutable

@Immutable
data class HomeUiState(
    val isLoading: Boolean = false,
    val sections: List<HomeSection> = emptyList(),
    val hasError: Boolean = false,
    val isLoadingMore: Boolean = false,
    val loadMoreFailed: Boolean = false,
    val endReached: Boolean = false,
    /** Grows with every completed load, so the screen can tell a fresh feed from a longer one. */
    val revision: Int = 0,
)

@Immutable
data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter.ALL,
    val suggestions: List<String> = emptyList(),
    val isSearching: Boolean = false,
    val tracks: List<Track> = emptyList(),
    val collections: List<MediaCollectionItem> = emptyList(),
    val hasSearchedOnce: Boolean = false,
)

@Immutable
data class LibraryUiState(
    val isLoadingYtm: Boolean = false,
    val ytmSections: List<HomeSection> = emptyList(),
)

/** A screen on top of the tabs. Pages stack, so an album opened from an artist leads back to the artist. */
@Immutable
data class PageEntry(val id: Int, val content: PageContent)

sealed interface PageContent {
    @Immutable
    data class Collection(
        val item: MediaCollectionItem,
        val details: BrowseDetails? = null,
        val failed: Boolean = false,
    ) : PageContent

    /** [name] and [thumbUrl] are what the previous screen knew, shown until [page] arrives. */
    @Immutable
    data class Artist(
        val name: String,
        val browseId: String?,
        val thumbUrl: String?,
        val page: ArtistPage? = null,
        val failed: Boolean = false,
    ) : PageContent

    /** Everything behind one shelf of an artist. */
    @Immutable
    data class Shelf(
        val title: String,
        val browseId: String,
        val params: String?,
        val items: List<MediaCollectionItem>? = null,
        val tracks: List<Track> = emptyList(),
        val failed: Boolean = false,
    ) : PageContent

    @Immutable
    data class Playlist(val playlistId: String) : PageContent
}

@Immutable
data class LyricsUiState(
    val trackId: String = "",
    val isLoading: Boolean = false,
    val document: LyricDocument? = null,
    val alternatives: List<LyricDocument> = emptyList(),
    val voteNoticeRequired: Boolean = false,
)

class UnheardViewModel(application: Application) : AndroidViewModel(application) {

    private val appCtx = application.applicationContext
    private val prefsRepo = PreferencesRepository(appCtx)
    private val vault = SecureVault(appCtx)
    private val localStore = LocalMusicStore(appCtx)
    val playerController = PlayerController(appCtx, viewModelScope)

    val uiPrefs: StateFlow<UserPreferencesState> = prefsRepo.preferencesFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = UserPreferencesState(isLoaded = false)
    )

    val playbackState: StateFlow<PlaybackUiState> = playerController.state
    val recentTracks: StateFlow<List<Track>> = localStore.recentTracks
    val favoriteTracks: StateFlow<List<Track>> = localStore.favoriteTracks

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _libraryState = MutableStateFlow(LibraryUiState())
    val libraryState: StateFlow<LibraryUiState> = _libraryState.asStateFlow()

    private val _pages = MutableStateFlow<List<PageEntry>>(emptyList())
    val pages: StateFlow<List<PageEntry>> = _pages.asStateFlow()
    // Seeded by the clock: saved scroll positions are keyed by it and must not match after a restart.
    private var nextPageId = (System.currentTimeMillis() / 1000L % 1_000_000_000L).toInt()

    private val playlistRepo = PlaylistRepository(appCtx) { YoutubeCookieBridge.getEffectiveCookies(vault) }
    val playlists: StateFlow<List<UserPlaylist>> = playlistRepo.playlists
    val syncingPlaylists: StateFlow<Set<String>> = playlistRepo.syncing

    private var noticeJob: Job? = null
    private val _notice = MutableStateFlow<String?>(null)
    /** Short confirmation shown over the navigation bar for a moment. */
    val notice: StateFlow<String?> = _notice.asStateFlow()

    val themes = ThemeManager(viewModelScope, prefsRepo, vault, ::say)
    val ai = AiManager(appCtx, viewModelScope, prefsRepo, vault, themes, { uiPrefs.value }, ::say)

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private var suggestionJob: Job? = null
    private var searchJob: Job? = null
    private var radioJob: Job? = null
    private var lyricsJob: Job? = null

    private var homeMoreJob: Job? = null
    private var homeToken: String? = null
    private val homePages = ArrayDeque<String>()
    private val homeSeedsUsed = mutableSetOf<String>()

    private var sleepJob: Job? = null
    private val _sleepMinutes = MutableStateFlow(0)
    /** Minutes the running sleep timer was set to, `0` when there is none. */
    val sleepMinutes: StateFlow<Int> = _sleepMinutes.asStateFlow()

    val coreVersion: String by lazy {
        runCatching { unheardCoreVersion() }.getOrDefault("0.2.0")
    }

    init {
        viewModelScope.launch {
            playlistRepo.load()
            playlists.value.filter { it.isPending }.forEach { playlistRepo.sync(it.id) }
        }
        // Automatically record played tracks & load synced lyrics whenever active song changes
        viewModelScope.launch {
            playbackState
                .map { it.currentTrack }
                .distinctUntilChanged { a, b -> a?.videoId == b?.videoId }
                .collect { track ->
                    if (track != null) {
                        localStore.recordPlayed(track)
                        loadLyricsForTrack(track)
                    } else {
                        _lyricsState.value = LyricsUiState()
                    }
                }
        }
    }

    fun getSavedUnheardToken(): String = vault.unheardToken.orEmpty()

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { prefsRepo.setLanguage(language) }
    }

    fun setThemeStyle(style: AppThemeStyle) {
        viewModelScope.launch { prefsRepo.setThemeStyle(style) }
    }

    fun setShaderEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShaderEnabled(enabled) }
    }

    fun updateUi(transform: (UiSettings) -> UiSettings) {
        viewModelScope.launch { prefsRepo.updateUi(transform) }
    }

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        _sleepMinutes.value = minutes
        if (minutes <= 0) return
        sleepJob = viewModelScope.launch {
            delay(minutes * 60_000L)
            if (playbackState.value.isPlaying) playerController.togglePlayPause()
            _sleepMinutes.value = 0
        }
    }

    fun skipOnboardingWithSimple(onDone: () -> Unit) {
        viewModelScope.launch {
            prefsRepo.skipOnboardingWithSimpleDefault()
            onDone()
        }
    }

    fun completeOnboarding(onDone: () -> Unit) {
        viewModelScope.launch {
            prefsRepo.setOnboardingCompleted(true)
            onDone()
        }
    }

    fun restartOnboarding(onDone: () -> Unit) {
        viewModelScope.launch {
            prefsRepo.setOnboardingCompleted(false)
            onDone()
        }
    }

    // ========================================================================
    // Accounts (Unheard + Google YouTube Music)
    // ========================================================================

    suspend fun verifyAndSaveUnheardCode(rawCode: String): Result<UnheardProfile> =
        withContext(Dispatchers.IO) {
            try {
                val cleaned = rawCode.trim().uppercase()
                val profile = verifyUnheardToken(cleaned)
                vault.unheardToken = cleaned
                prefsRepo.saveUnheardAccount(
                    userId = profile.id,
                    username = profile.username,
                    avatarUrl = profile.avatarUrl
                )
                Result.success(profile)
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

    suspend fun createQuickUnheardAccount(
        username: String,
        avatarPreset: String,
    ): Result<RegisterResponse> = withContext(Dispatchers.IO) {
        try {
            val res = registerUnheardAccount(
                username = username.trim(),
                avatarPreset = avatarPreset.ifBlank { null }
            )
            vault.unheardToken = res.token
            prefsRepo.saveUnheardAccount(
                userId = res.profile.id,
                username = res.profile.username,
                avatarUrl = res.profile.avatarUrl
            )
            Result.success(res)
        } catch (e: Throwable) {
            Result.failure(e)
        }
    }

    fun disconnectUnheardAccount() {
        viewModelScope.launch(Dispatchers.IO) {
            vault.unheardToken = null
            prefsRepo.clearUnheardAccount()
        }
    }

    fun saveYoutubeMusicCookies(cookies: String) {
        if (cookies.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val merged = YoutubeCookieBridge.captureFromCookieManager(cookies).ifBlank { cookies }
            vault.ytmCookies = merged
            StreamResolverCache.clearAll()
            prefsRepo.setYtmConnected(true)
            loadHomeFeed(force = true)
            loadYoutubeLibrary(force = true)
        }
    }

    fun disconnectYoutubeMusic() {
        viewModelScope.launch(Dispatchers.IO) {
            vault.ytmCookies = null
            prefsRepo.setYtmConnected(false)
            _libraryState.update { it.copy(ytmSections = emptyList()) }
            withContext(Dispatchers.Main) {
                runCatching {
                    CookieManager.getInstance().removeAllCookies(null)
                    CookieManager.getInstance().flush()
                }
            }
            loadHomeFeed(force = true)
        }
    }

    // ========================================================================
    // Streaming Discovery (Home, Search, Browse Details, Library)
    // ========================================================================

    fun loadHomeFeed(force: Boolean = false) {
        val current = _homeState.value
        if (current.isLoading || (!force && current.sections.isNotEmpty())) return

        homeMoreJob?.cancel()
        _homeState.update { it.copy(isLoading = true, hasError = false, isLoadingMore = false) }
        viewModelScope.launch(Dispatchers.IO) {
            val langCode = uiPrefs.value.language.code
            val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
            runCatching { getHomeFeed(cookie, langCode) }
                .onSuccess { feed ->
                    homeToken = feed.continuationToken
                    homePages.clear()
                    homePages.addAll(listOf("FEmusic_explore", "FEmusic_new_releases", "FEmusic_charts"))
                    homeSeedsUsed.clear()
                    _homeState.update {
                        it.copy(
                            isLoading = false,
                            sections = feed.sections,
                            hasError = feed.sections.isEmpty(),
                            loadMoreFailed = false,
                            endReached = false,
                            revision = it.revision + 1
                        )
                    }
                    // Pre-resolve top 3 tracks from Recently Played + top 3 from Quick Picks
                    val recentIds = recentTracks.value.take(3).map { it.videoId }
                    val quickPickIds = feed.sections
                        .firstOrNull { it.tracks.isNotEmpty() }
                        ?.tracks
                        ?.take(3)
                        ?.map { it.videoId }
                        .orEmpty()
                    StreamResolverCache.prefetch(recentIds + quickPickIds, cookie)
                }
                .onFailure {
                    _homeState.update { it.copy(isLoading = false, hasError = true) }
                }
        }
    }

    /** Adds shelves below the ones on screen. Called when the user gets close to the end. */
    fun loadMoreHome() {
        val state = _homeState.value
        if (state.isLoading || state.isLoadingMore || state.endReached || state.sections.isEmpty()) return
        _homeState.update { it.copy(isLoadingMore = true, loadMoreFailed = false) }
        homeMoreJob = viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { nextHomeSections() }
            ensureActive()
            _homeState.update {
                val fresh = result.getOrDefault(emptyList())
                it.copy(
                    isLoadingMore = false,
                    loadMoreFailed = result.isFailure,
                    endReached = result.isSuccess && (fresh.isEmpty() || it.sections.size + fresh.size >= MAX_HOME_SHELVES),
                    sections = it.sections + fresh
                )
            }
        }
    }

    /**
     * Rest of the personal feed first, then the explore, releases and charts pages, then one radio shelf
     * per song the user knows. Every source is spent before it is tried, so a broken one is skipped on retry.
     */
    private suspend fun nextHomeSections(): List<HomeSection> {
        val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
        val lang = uiPrefs.value.language
        while (true) {
            val token = homeToken
            homeToken = null
            val raw = when {
                token != null -> {
                    val feed = getHomeFeedPage(token, cookie, lang.code)
                    // A reload may have replaced the feed while this page was on its way.
                    currentCoroutineContext().ensureActive()
                    homeToken = feed.continuationToken
                    feed.sections
                }
                !uiPrefs.value.ui.endlessHome -> return emptyList()
                homePages.isNotEmpty() -> getBrowseShelves(homePages.removeFirst(), cookie, lang.code).sections
                else -> listOf(nextRadioShelf(cookie, lang) ?: return emptyList())
            }
            currentCoroutineContext().ensureActive()
            val known = _homeState.value.sections.mapTo(HashSet()) { it.title }
            val fresh = raw.filter { (it.tracks.isNotEmpty() || it.collections.isNotEmpty()) && it.title !in known }
            if (fresh.isNotEmpty()) return fresh
        }
    }

    private fun nextRadioShelf(cookie: String?, lang: AppLanguage): HomeSection? {
        val shelves = _homeState.value.sections
        val seed = sequence {
            yieldAll(recentTracks.value)
            yieldAll(favoriteTracks.value)
            // One song per shelf first, so the radios do not all come from the same list.
            for (i in 0 until 4) shelves.forEach { s -> s.tracks.getOrNull(i)?.let { yield(it) } }
        }.firstOrNull { it.videoId !in homeSeedsUsed } ?: return null
        homeSeedsUsed += seed.videoId
        val title = translate(
            lang,
            es = "Más como ${seed.title}",
            en = "More like ${seed.title}",
            pt = "Mais como ${seed.title}",
            id = "Mirip dengan ${seed.title}",
            ru = "Похоже на ${seed.title}",
        )
        val tracks = getUpNext(seed.videoId, cookie).filter { it.videoId != seed.videoId }.distinctBy { it.videoId }
        return HomeSection(title = title, tracks = tracks, collections = emptyList())
    }

    fun onSearchQueryChange(newQuery: String) {
        _searchState.update { it.copy(query = newQuery) }
        suggestionJob?.cancel()
        if (newQuery.trim().length < 2) {
            _searchState.update { it.copy(suggestions = emptyList()) }
            return
        }
        suggestionJob = viewModelScope.launch(Dispatchers.IO) {
            delay(220L)
            val list = runCatching { getSearchSuggestions(newQuery.trim()) }
                .getOrDefault(emptyList())
            _searchState.update { it.copy(suggestions = list) }
        }
    }

    fun submitSearch(explicitQuery: String? = null, filterOverride: SearchFilter? = null) {
        val q = (explicitQuery ?: _searchState.value.query).trim()
        val f = filterOverride ?: _searchState.value.filter
        _searchState.update {
            it.copy(query = q, filter = f, suggestions = emptyList())
        }
        if (q.isEmpty()) return

        searchJob?.cancel()
        searchJob = viewModelScope.launch(Dispatchers.IO) {
            _searchState.update { it.copy(isSearching = true) }
            val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
            runCatching { searchMusic(q, f, cookie) }
                .onSuccess { res ->
                    _searchState.update {
                        it.copy(
                            isSearching = false,
                            tracks = res.tracks,
                            collections = res.collections,
                            hasSearchedOnce = true
                        )
                    }
                }
                .onFailure {
                    _searchState.update {
                        it.copy(isSearching = false, hasSearchedOnce = true, tracks = emptyList(), collections = emptyList())
                    }
                }
        }
    }

    fun loadYoutubeLibrary(force: Boolean = false) {
        val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
        if (cookie.isNullOrBlank()) {
            _libraryState.value = LibraryUiState()
            return
        }
        val curr = _libraryState.value
        if (curr.isLoadingYtm || (!force && curr.ytmSections.isNotEmpty())) return

        viewModelScope.launch(Dispatchers.IO) {
            _libraryState.update { it.copy(isLoadingYtm = true) }
            val langCode = uiPrefs.value.language.code
            runCatching { getUserLibrary(cookie, langCode) }
                .onSuccess { feed ->
                    _libraryState.update {
                        it.copy(isLoadingYtm = false, ytmSections = feed.sections)
                    }
                }
                .onFailure {
                    _libraryState.update { it.copy(isLoadingYtm = false) }
                }
        }
    }

    private fun push(content: PageContent): Int {
        val id = nextPageId++
        _pages.update { it + PageEntry(id, content) }
        loadPage(id)
        return id
    }

    /** Also the retry action of a page that failed. */
    fun loadPage(id: Int) {
        val content = _pages.value.firstOrNull { it.id == id }?.content ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
            val lang = uiPrefs.value.language.code
            val loading = when (content) {
                is PageContent.Collection -> content.copy(failed = false)
                is PageContent.Artist -> content.copy(failed = false)
                is PageContent.Shelf -> content.copy(failed = false)
                is PageContent.Playlist -> content
            }
            replacePage(id, loading)
            val loaded = when (content) {
                is PageContent.Collection -> {
                    val target = content.item.browseId.ifBlank { content.item.playlistId.orEmpty() }
                    val details = runCatching { getBrowseDetails(target, cookie) }.getOrNull()
                    content.copy(details = details, failed = details == null)
                }

                is PageContent.Artist -> {
                    val browseId = content.browseId ?: runCatching {
                        // Radio songs come without a link to the artist, so look the name up.
                        searchMusic(content.name, SearchFilter.ARTISTS, cookie).collections.firstOrNull()?.browseId
                    }.getOrNull()
                    val page = browseId?.let { runCatching { getArtistPage(it, cookie, lang) }.getOrNull() }
                    content.copy(browseId = browseId, page = page, failed = page == null)
                }

                is PageContent.Shelf -> {
                    val feed = runCatching { getArtistShelf(content.browseId, content.params, cookie, lang) }.getOrNull()
                    content.copy(
                        items = feed?.sections?.flatMap { it.collections }?.distinctBy { it.browseId },
                        tracks = feed?.sections?.flatMap { it.tracks }?.distinctBy { it.videoId }.orEmpty(),
                        failed = feed == null
                    )
                }

                is PageContent.Playlist -> {
                    playlistRepo.sync(content.playlistId)
                    return@launch
                }
            }
            replacePage(id, loaded)
        }
    }

    private fun replacePage(id: Int, content: PageContent) =
        _pages.update { list -> list.map { if (it.id == id) it.copy(content = content) else it } }

    fun openCollection(item: MediaCollectionItem) {
        if (item.browseId.isBlank() && item.playlistId.isNullOrBlank()) return
        if (item.kind == MediaItemKind.ARTIST) {
            openArtist(item.title, item.browseId, item.thumbnails.maxByOrNull { it.width }?.url)
        } else {
            push(PageContent.Collection(item))
        }
    }

    fun openArtist(name: String, browseId: String?, thumbUrl: String?) {
        val top = _pages.value.lastOrNull()?.content
        if (top is PageContent.Artist && top.name == name) return
        push(PageContent.Artist(name, browseId?.takeIf { it.isNotBlank() }, thumbUrl))
    }

    fun openAlbum(title: String, browseId: String) = openCollection(
        MediaCollectionItem(browseId, null, MediaItemKind.ALBUM, title, "", emptyList())
    )

    /** A playlist opens as a list of songs, anything else as a grid. */
    fun openShelf(title: String, browseId: String, params: String?) {
        if (browseId.startsWith("VL")) {
            openCollection(MediaCollectionItem(browseId, null, MediaItemKind.PLAYLIST, title, "", emptyList()))
        } else {
            push(PageContent.Shelf(title, browseId, params))
        }
    }

    fun openPlaylist(id: String) {
        push(PageContent.Playlist(id))
    }

    fun closePage() = _pages.update { it.dropLast(1) }

    fun closeAllPages() {
        _pages.value = emptyList()
    }

    // ========================================================================
    // Playlists
    // ========================================================================

    private fun say(es: String, en: String, pt: String, id: String, ru: String) {
        noticeJob?.cancel()
        _notice.value = translate(uiPrefs.value.language, es, en, pt, id, ru)
        noticeJob = viewModelScope.launch {
            delay(2_600L)
            _notice.value = null
        }
    }

    private suspend fun syncOrSay(playlistId: String) {
        if (playlistRepo.sync(playlistId)) return
        say(
            "Guardado aquí. YouTube Music se actualizará cuando haya conexión",
            "Saved here. YouTube Music will update when there is a connection",
            "Salvo aqui. O YouTube Music será atualizado quando houver conexão",
            "Tersimpan di sini. YouTube Music diperbarui saat ada koneksi",
            "Сохранено здесь. YouTube Music обновится при подключении"
        )
    }

    fun createPlaylist(name: String, linked: Boolean, first: Track? = null, open: Boolean = false) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val playlist = playlistRepo.create(name, linked, listOfNotNull(first))
            if (open) push(PageContent.Playlist(playlist.id))
            say(
                "Lista \"${playlist.name}\" creada", "Playlist \"${playlist.name}\" created",
                "Playlist \"${playlist.name}\" criada", "Playlist \"${playlist.name}\" dibuat",
                "Плейлист «${playlist.name}» создан"
            )
            // An open page syncs on its own.
            if (linked && !open) syncOrSay(playlist.id)
        }
    }

    fun addToPlaylist(playlist: UserPlaylist, track: Track) {
        viewModelScope.launch {
            if (playlistRepo.add(playlist.id, track)) {
                say(
                    "Añadida a ${playlist.name}", "Added to ${playlist.name}", "Adicionada a ${playlist.name}",
                    "Ditambahkan ke ${playlist.name}", "Добавлено в ${playlist.name}"
                )
                if (playlist.linked) syncOrSay(playlist.id)
            } else {
                say(
                    "Ya estaba en ${playlist.name}", "Already in ${playlist.name}", "Já estava em ${playlist.name}",
                    "Sudah ada di ${playlist.name}", "Уже есть в ${playlist.name}"
                )
            }
        }
    }

    fun removeFromPlaylist(playlist: UserPlaylist, track: Track) {
        viewModelScope.launch {
            playlistRepo.remove(playlist.id, track.videoId)
            if (playlist.linked) syncOrSay(playlist.id)
        }
    }

    fun renamePlaylist(playlist: UserPlaylist, name: String) {
        viewModelScope.launch {
            playlistRepo.rename(playlist.id, name)
            if (playlist.linked) syncOrSay(playlist.id)
        }
    }

    fun setPlaylistLinked(playlist: UserPlaylist, linked: Boolean) {
        viewModelScope.launch {
            playlistRepo.setLinked(playlist.id, linked)
            if (linked) syncOrSay(playlist.id)
        }
    }

    fun syncPlaylist(playlist: UserPlaylist) {
        viewModelScope.launch { syncOrSay(playlist.id) }
    }

    fun deletePlaylist(playlist: UserPlaylist, alsoRemote: Boolean) {
        _pages.update { list -> list.filterNot { (it.content as? PageContent.Playlist)?.playlistId == playlist.id } }
        viewModelScope.launch {
            if (!playlistRepo.delete(playlist.id, alsoRemote)) {
                say(
                    "Borrada aquí, pero no se pudo borrar en YouTube Music",
                    "Deleted here, but YouTube Music could not delete it",
                    "Apagada aqui, mas não foi possível apagar no YouTube Music",
                    "Dihapus di sini, tetapi gagal dihapus di YouTube Music",
                    "Удалено здесь, но не удалось удалить в YouTube Music"
                )
            }
        }
    }

    /** Copies someone else's playlist or an album into a local one, with all of its pages. */
    fun saveCopy(details: BrowseDetails) {
        viewModelScope.launch {
            val all = withContext(Dispatchers.IO) {
                if (!details.browseId.startsWith("VL")) return@withContext null
                runCatching { getPlaylistTracks(details.browseId, YoutubeCookieBridge.getEffectiveCookies(vault)) }
                    .getOrNull()
            }
            val tracks = all?.takeIf { it.size >= details.tracks.size } ?: details.tracks
            playlistRepo.create(details.title, linked = false, tracks = tracks)
            say(
                "Guardada en tu biblioteca", "Saved to your library", "Salva na sua biblioteca",
                "Disimpan ke koleksimu", "Сохранено в медиатеке"
            )
        }
    }

    /** Plays the artist's whole song list, or the few songs on the page when it cannot be read. */
    fun playArtist(page: ArtistPage, shuffle: Boolean) {
        viewModelScope.launch {
            val all = withContext(Dispatchers.IO) {
                page.topSongsBrowseId?.let { id ->
                    runCatching { getBrowseDetails(id, YoutubeCookieBridge.getEffectiveCookies(vault)).tracks }.getOrNull()
                }
            }
            playCollectionTracks(all?.takeIf { it.isNotEmpty() } ?: page.topSongs, shuffle)
        }
    }

    // ========================================================================
    // Playback Actions + Automix Up Next + Favorites
    // ========================================================================

    fun playSingleTrackWithRadio(track: Track, contextTracks: List<Track> = emptyList()) {
        localStore.recordPlayed(track)
        if (contextTracks.size > 1) {
            val idx = contextTracks.indexOfFirst { it.videoId == track.videoId }.coerceAtLeast(0)
            playerController.playTracks(contextTracks, startIndex = idx, shuffle = false)
        } else {
            playerController.playTracks(listOf(track), startIndex = 0, shuffle = false)
            radioJob?.cancel()
            radioJob = viewModelScope.launch(Dispatchers.IO) {
                val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
                val upNext = runCatching { getUpNext(track.videoId, cookie) }.getOrDefault(emptyList())
                if (upNext.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        playerController.appendRadioQueue(track.videoId, upNext)
                    }
                }
            }
        }
    }

    fun playCollectionTracks(tracks: List<Track>, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val startIdx = if (shuffle) tracks.indices.random() else 0
        localStore.recordPlayed(tracks[startIdx])
        playerController.playTracks(tracks, startIndex = startIdx, shuffle = shuffle)
    }

    fun playNext(track: Track) {
        if (playerController.playNext(track)) {
            say("Sonará a continuación", "Playing next", "Tocará a seguir", "Diputar berikutnya", "Прозвучит следующей")
        } else {
            say("Añadida a la cola", "Added to the queue", "Adicionada à fila", "Ditambahkan ke antrean", "Добавлено в очередь")
        }
    }

    fun toggleFavorite(track: Track) {
        localStore.toggleFavorite(track)
    }

    // ========================================================================
    // Multi-Provider Lyrics (Unheard > LyricsPlus > LRCLIB > YTM) & Upvoting
    // ========================================================================

    private fun loadLyricsForTrack(track: Track) {
        lyricsJob?.cancel()
        _lyricsState.value = LyricsUiState(trackId = track.videoId, isLoading = true)
        lyricsJob = viewModelScope.launch(Dispatchers.IO) {
            val token = vault.unheardToken
            val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
            val bundle = runCatching {
                fetchLyricsBundle(
                    trackId = track.videoId,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    durationSeconds = track.durationSeconds,
                    unheardToken = token,
                    ytmCookie = cookie
                )
            }.getOrNull()

            _lyricsState.value = LyricsUiState(
                trackId = track.videoId,
                isLoading = false,
                document = bundle?.primary,
                alternatives = bundle?.alternatives.orEmpty(),
                voteNoticeRequired = false
            )
        }
    }

    /** Asks every provider again, for lyrics that were uploaded after the song started. */
    fun reloadLyrics() {
        val track = playbackState.value.currentTrack ?: return
        runCatching { clearLyricsCache() }
        loadLyricsForTrack(track)
    }

    fun selectLyricProvider(provider: LyricSourceProvider) {
        _lyricsState.update { curr ->
            val chosen = curr.alternatives.firstOrNull { it.provider == provider } ?: return@update curr
            curr.copy(document = chosen, voteNoticeRequired = false)
        }
    }

    fun toggleCurrentLyricVote() {
        val doc = _lyricsState.value.document ?: return
        if (doc.provider != LyricSourceProvider.UNHEARD) return
        val token = vault.unheardToken
        if (token.isNullOrBlank()) {
            _lyricsState.update { it.copy(voteNoticeRequired = true) }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { toggleLyricVote(doc.id, token) }
                .onSuccess { res ->
                    _lyricsState.update { curr ->
                        val updatedDoc = curr.document?.copy(
                            userVoted = res.voted,
                            votesCount = res.votesCount
                        )
                        val updatedAlts = curr.alternatives.map { alt ->
                            if (alt.id == doc.id && alt.provider == LyricSourceProvider.UNHEARD) {
                                alt.copy(userVoted = res.voted, votesCount = res.votesCount)
                            } else {
                                alt
                            }
                        }
                        curr.copy(
                            voteNoticeRequired = false,
                            document = updatedDoc,
                            alternatives = updatedAlts
                        )
                    }
                }
        }
    }

    @OptIn(ExperimentalCoilApi::class)
    fun clearCacheAndHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            StreamResolverCache.clearAll()
            runCatching { clearLyricsCache() }
            localStore.clearHistory()
            ai.clearSaved()
            runCatching {
                appCtx.imageLoader.memoryCache?.clear()
                appCtx.imageLoader.diskCache?.clear()
            }
        }
    }

    override fun onCleared() {
        playerController.release()
        super.onCleared()
    }

    companion object {
        private const val MAX_HOME_SHELVES = 60

        fun isConflictError(t: Throwable?): Boolean = t is CoreException.Conflict
        fun isInvalidOrUnauthorized(t: Throwable?): Boolean =
            t is CoreException.InvalidInput || t is CoreException.Unauthorized
    }
}
