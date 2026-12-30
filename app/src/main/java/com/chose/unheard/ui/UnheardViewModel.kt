package com.chose.unheard.ui

import android.app.Application
import android.webkit.CookieManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.chose.unheard.core.BrowseDetails
import com.chose.unheard.core.CoreException
import com.chose.unheard.core.HomeSection
import com.chose.unheard.core.LyricDocument
import com.chose.unheard.core.LyricSourceProvider
import com.chose.unheard.core.MediaCollectionItem
import com.chose.unheard.core.RegisterResponse
import com.chose.unheard.core.SearchFilter
import com.chose.unheard.core.Track
import com.chose.unheard.core.UnheardProfile
import com.chose.unheard.core.clearLyricsCache
import com.chose.unheard.core.fetchLyricsBundle
import com.chose.unheard.core.getBrowseDetails
import com.chose.unheard.core.getHomeFeed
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
import com.chose.unheard.data.PreferencesRepository
import com.chose.unheard.data.SecureVault
import com.chose.unheard.data.UserPreferencesState
import com.chose.unheard.data.YoutubeCookieBridge
import com.chose.unheard.playback.PlaybackUiState
import com.chose.unheard.playback.PlayerController
import com.chose.unheard.playback.StreamResolverCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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

@Immutable
data class BrowseUiState(
    val isLoading: Boolean = false,
    val details: BrowseDetails? = null,
)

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

    private val _browseState = MutableStateFlow(BrowseUiState())
    val browseState: StateFlow<BrowseUiState> = _browseState.asStateFlow()

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private var suggestionJob: Job? = null
    private var searchJob: Job? = null
    private var radioJob: Job? = null
    private var lyricsJob: Job? = null

    val coreVersion: String by lazy {
        runCatching { unheardCoreVersion() }.getOrDefault("0.2.0")
    }

    init {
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

        viewModelScope.launch(Dispatchers.IO) {
            _homeState.update { it.copy(isLoading = true, hasError = false) }
            val langCode = uiPrefs.value.language.code
            val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
            runCatching { getHomeFeed(cookie, langCode) }
                .onSuccess { feed ->
                    _homeState.update {
                        it.copy(
                            isLoading = false,
                            sections = feed.sections,
                            hasError = feed.sections.isEmpty()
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
                        it.copy(isSearching = false, hasSearchedOnce = true)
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

    fun openBrowseCollection(item: MediaCollectionItem) {
        val targetId = item.browseId.ifBlank { item.playlistId.orEmpty() }
        if (targetId.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            _browseState.value = BrowseUiState(isLoading = true, details = null)
            val cookie = YoutubeCookieBridge.getEffectiveCookies(vault)
            runCatching { getBrowseDetails(targetId, cookie) }
                .onSuccess { det ->
                    _browseState.value = BrowseUiState(isLoading = false, details = det)
                }
                .onFailure {
                    _browseState.value = BrowseUiState(isLoading = false, details = null)
                }
        }
    }

    fun closeBrowseCollection() {
        _browseState.value = BrowseUiState()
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
        fun isConflictError(t: Throwable?): Boolean = t is CoreException.Conflict
        fun isInvalidOrUnauthorized(t: Throwable?): Boolean =
            t is CoreException.InvalidInput || t is CoreException.Unauthorized
    }
}
