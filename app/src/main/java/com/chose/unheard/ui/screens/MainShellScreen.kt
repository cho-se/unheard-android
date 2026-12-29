package com.chose.unheard.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.R
import com.chose.unheard.core.MediaCollectionItem
import com.chose.unheard.core.SearchFilter
import com.chose.unheard.core.Track
import com.chose.unheard.data.AppLanguage
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.UserPreferencesState
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.HomeUiState
import com.chose.unheard.ui.LibraryUiState
import com.chose.unheard.ui.SearchUiState
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.components.BrowseDetailsContent
import com.chose.unheard.ui.components.CollectionCardItem
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.components.TrackRowItem
import com.chose.unheard.ui.components.YtmLoginWebViewDialog
import com.chose.unheard.ui.theme.LocalUnheardTokens
import kotlinx.coroutines.launch

private enum class MainTab {
    HOME,
    SEARCH,
    LIBRARY,
    SETTINGS,
}

@Composable
fun MainShellScreen(
    viewModel: UnheardViewModel,
    prefs: UserPreferencesState,
    onRestartOnboarding: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current

    val playbackState by viewModel.playbackState.collectAsState()
    val homeState by viewModel.homeState.collectAsState()
    val searchState by viewModel.searchState.collectAsState()
    val libraryState by viewModel.libraryState.collectAsState()
    val browseState by viewModel.browseState.collectAsState()
    val lyricsState by viewModel.lyricsState.collectAsState()
    val recentTracks by viewModel.recentTracks.collectAsState()
    val favoriteTracks by viewModel.favoriteTracks.collectAsState()

    val favoriteIds = remember(favoriteTracks) {
        favoriteTracks.mapTo(HashSet()) { it.videoId }
    }

    var activeTab by rememberSaveable { mutableStateOf(MainTab.HOME) }
    var isFullPlayerOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.loadHomeFeed(force = false)
    }

    LaunchedEffect(activeTab, prefs.ytmConnected) {
        if (activeTab == MainTab.LIBRARY && prefs.ytmConnected) {
            viewModel.loadYoutubeLibrary(force = false)
        }
    }

    val showingBrowseOverlay = browseState.isLoading || browseState.details != null
    BackHandler(enabled = showingBrowseOverlay && !isFullPlayerOpen) {
        viewModel.closeBrowseCollection()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Content area (uses statusBarsPadding at top, NO bottom inset padding so bottom bar owns physical edge)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .statusBarsPadding()
            ) {
                if (showingBrowseOverlay) {
                    BrowseDetailsContent(
                        isLoading = browseState.isLoading,
                        details = browseState.details,
                        activeTrackId = playbackState.currentTrack?.videoId,
                        favoriteIds = favoriteIds,
                        onBack = { viewModel.closeBrowseCollection() },
                        onPlayAll = { list, shuffle -> viewModel.playCollectionTracks(list, shuffle) },
                        onPlayTrack = { track, list -> viewModel.playSingleTrackWithRadio(track, list) },
                        onToggleFavorite = { viewModel.toggleFavorite(it) },
                        bottomContentPadding = 16.dp
                    )
                } else {
                    when (activeTab) {
                        MainTab.HOME -> HomeTabContent(
                            homeState = homeState,
                            recentTracks = recentTracks,
                            activeTrackId = playbackState.currentTrack?.videoId,
                            favoriteIds = favoriteIds,
                            onRefresh = { viewModel.loadHomeFeed(force = true) },
                            onPlayTrack = { track, ctx -> viewModel.playSingleTrackWithRadio(track, ctx) },
                            onOpenCollection = { viewModel.openBrowseCollection(it) },
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                        )

                        MainTab.SEARCH -> SearchTabContent(
                            searchState = searchState,
                            activeTrackId = playbackState.currentTrack?.videoId,
                            favoriteIds = favoriteIds,
                            onQueryChange = { viewModel.onSearchQueryChange(it) },
                            onSubmitSearch = { q, f -> viewModel.submitSearch(q, f) },
                            onPlayTrack = { track -> viewModel.playSingleTrackWithRadio(track) },
                            onOpenCollection = { viewModel.openBrowseCollection(it) },
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                        )

                        MainTab.LIBRARY -> LibraryTabContent(
                            viewModel = viewModel,
                            prefs = prefs,
                            libraryState = libraryState,
                            favoriteTracks = favoriteTracks,
                            favoriteIds = favoriteIds,
                            activeTrackId = playbackState.currentTrack?.videoId,
                            onPlayAllFavorites = { shuffle ->
                                viewModel.playCollectionTracks(favoriteTracks, shuffle)
                            },
                            onPlayTrack = { track, list ->
                                viewModel.playSingleTrackWithRadio(track, list)
                            },
                            onOpenCollection = { viewModel.openBrowseCollection(it) },
                            onToggleFavorite = { viewModel.toggleFavorite(it) },
                        )

                        MainTab.SETTINGS -> SettingsTabContent(
                            viewModel = viewModel,
                            prefs = prefs,
                            onRestartOnboarding = onRestartOnboarding
                        )
                    }
                }
            }

            // Docked bottom stack: Persistent Mini-Player flush right above Edge-to-Edge Nav Bar
            val currentTrack = playbackState.currentTrack
            if (currentTrack != null) {
                PersistentMiniPlayerBar(
                    playbackState = playbackState,
                    isFavorite = currentTrack.videoId in favoriteIds,
                    onExpand = { isFullPlayerOpen = true },
                    onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                    onSkipNext = { viewModel.playerController.skipNext() },
                    onToggleFavorite = { viewModel.toggleFavorite(it) }
                )
            }

            ThemedBottomNavBar(
                activeTab = activeTab,
                onSelectTab = { tab ->
                    if (showingBrowseOverlay) viewModel.closeBrowseCollection()
                    activeTab = tab
                }
            )
        }

        // Full-Screen Player Overlay (expands seamlessly over shell)
        FullScreenPlayerOverlay(
            visible = isFullPlayerOpen && playbackState.currentTrack != null,
            shaderEnabled = prefs.shaderEnabled,
            playbackState = playbackState,
            lyricsState = lyricsState,
            favoriteIds = favoriteIds,
            onCollapse = { isFullPlayerOpen = false },
            onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
            onSeekToMs = { viewModel.playerController.seekTo(it) },
            onSkipNext = { viewModel.playerController.skipNext() },
            onSkipPrevious = { viewModel.playerController.skipPrevious() },
            onToggleShuffle = { viewModel.playerController.toggleShuffle() },
            onCycleRepeat = { viewModel.playerController.cycleRepeatMode() },
            onJumpToQueueIndex = { viewModel.playerController.jumpToQueueIndex(it) },
            onToggleFavorite = { viewModel.toggleFavorite(it) },
            onToggleLyricVote = { viewModel.toggleCurrentLyricVote() },
        )
    }
}

// ============================================================================
// 1. HOME TAB (Quick Picks, Recently Played & YouTube Music Shelves)
// ============================================================================

@Composable
private fun HomeTabContent(
    homeState: HomeUiState,
    recentTracks: List<Track>,
    activeTrackId: String?,
    favoriteIds: Set<String>,
    onRefresh: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onOpenCollection: (MediaCollectionItem) -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val brandIcon = if (tokens.style == AppThemeStyle.EXPRESIVO) {
        R.drawable.ic_unheard_material
    } else {
        R.drawable.ic_unheard_guitar
    }

    LazyColumn(
        contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Brand Header
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        painter = painterResource(id = brandIcon),
                        contentDescription = "Unheard",
                        colorFilter = ColorFilter.tint(Color.White),
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = tokens.formatHeading("Unheard"),
                        style = MaterialTheme.typography.headlineMedium,
                        color = tokens.textPrimary,
                    )
                }

                ThemedActionPillButton(
                    text = strings.homeRefreshBtn,
                    showArrowUpRight = false,
                    onClick = onRefresh
                )
            }
            Spacer(Modifier.height(14.dp))
        }

        // Recently Played (local lightweight history)
        if (recentTracks.isNotEmpty()) {
            item {
                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    ThemedSectionBadge(text = strings.homeRecentlyPlayed)
                    Spacer(Modifier.height(10.dp))
                }
                Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                    recentTracks.take(4).forEach { track ->
                        TrackRowItem(
                            track = track,
                            isActiveTrack = track.videoId == activeTrackId,
                            isFavorite = track.videoId in favoriteIds,
                            onPlayClick = { onPlayTrack(track, recentTracks) },
                            onToggleFavorite = { onToggleFavorite(track) }
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }

        if (homeState.isLoading && homeState.sections.isEmpty()) {
            item {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 64.dp)
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = strings.homeLoading,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary
                        )
                    }
                }
            }
        } else if (homeState.hasError && homeState.sections.isEmpty()) {
            item {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 48.dp)
                ) {
                    ThemedActionPillButton(
                        text = strings.homeOfflineRetry,
                        showArrowUpRight = false,
                        onClick = onRefresh
                    )
                }
            }
        }

        itemsIndexed(
            items = homeState.sections,
            key = { index, sec -> "${sec.title}_$index" }
        ) { index, section ->
            val headerLabel = section.title.ifBlank {
                if (index == 0) strings.homeQuickPicks else "YouTube Music"
            }
            Column(modifier = Modifier.padding(bottom = 22.dp)) {
                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                    ThemedSectionBadge(text = headerLabel)
                }
                Spacer(Modifier.height(12.dp))

                if (section.tracks.isNotEmpty()) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                        section.tracks.take(6).forEach { track ->
                            TrackRowItem(
                                track = track,
                                isActiveTrack = track.videoId == activeTrackId,
                                isFavorite = track.videoId in favoriteIds,
                                onPlayClick = { onPlayTrack(track, emptyList()) },
                                onToggleFavorite = { onToggleFavorite(track) }
                            )
                        }
                    }
                }

                if (section.collections.isNotEmpty()) {
                    if (section.tracks.isNotEmpty()) Spacer(Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(
                            items = section.collections,
                            key = { "${it.browseId}_${it.title}" }
                        ) { col ->
                            CollectionCardItem(
                                item = col,
                                onClick = { onOpenCollection(col) }
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 2. SEARCH TAB (Instant Search Bar, Live Suggestions & Type Filters)
// ============================================================================

@Composable
private fun SearchTabContent(
    searchState: SearchUiState,
    activeTrackId: String?,
    favoriteIds: Set<String>,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String?, SearchFilter?) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onOpenCollection: (MediaCollectionItem) -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val focusManager = LocalFocusManager.current

    val filters = listOf(
        SearchFilter.All to strings.filterAll,
        SearchFilter.Songs to strings.filterSongs,
        SearchFilter.Albums to strings.filterAlbums,
        SearchFilter.Artists to strings.filterArtists,
        SearchFilter.Playlists to strings.filterPlaylists,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 14.dp)
    ) {
        Box(modifier = Modifier.padding(horizontal = 20.dp)) {
            ThemedTextField(
                value = searchState.query,
                onValueChange = onQueryChange,
                placeholder = strings.searchPlaceholder,
                useMonospace = false,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        onSubmitSearch(null, null)
                    }
                ),
                trailingContent = {
                    if (searchState.query.isNotEmpty()) {
                        Text(
                            text = "✕",
                            color = tokens.textMuted,
                            fontSize = 15.sp,
                            modifier = Modifier
                                .clickable { onQueryChange("") }
                                .padding(4.dp)
                        )
                    }
                }
            )
        }

        Spacer(Modifier.height(12.dp))

        // Filter Chips
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
        ) {
            filters.forEach { (filter, label) ->
                val selected = searchState.filter == filter
                val chipShape = RoundedCornerShape(tokens.buttonRadius)
                Box(
                    modifier = Modifier
                        .clip(chipShape)
                        .background(if (selected) Color.White else Color.Transparent, chipShape)
                        .border(
                            BorderStroke(
                                width = if (tokens.style == AppThemeStyle.BRUTALISTA) 2.dp else 1.dp,
                                color = if (selected) Color.White else tokens.borderSubtle
                            ),
                            chipShape
                        )
                        .clickable {
                            focusManager.clearFocus()
                            onSubmitSearch(null, filter)
                        }
                        .padding(horizontal = 14.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = tokens.formatHeading(label),
                        color = if (selected) Color.Black else tokens.textSecondary,
                        fontFamily = tokens.headingFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Live Autocomplete Suggestions
        if (searchState.suggestions.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                searchState.suggestions.take(5).forEach { suggestion ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                focusManager.clearFocus()
                                onSubmitSearch(suggestion, null)
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp)
                    ) {
                        Text(
                            text = "↗",
                            color = tokens.textMuted,
                            fontFamily = tokens.monoFont,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = suggestion,
                            color = tokens.textPrimary,
                            fontFamily = tokens.bodyFont,
                            fontSize = 14.sp,
                        )
                    }
                }
                HorizontalDivider(color = tokens.borderSubtle)
            }
        }

        if (searchState.isSearching) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
            }
        } else if (!searchState.hasSearchedOnce) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp)
            ) {
                Text(
                    text = strings.searchIdlePrompt,
                    style = MaterialTheme.typography.bodyLarge,
                    color = tokens.textMuted,
                    textAlign = TextAlign.Center,
                )
            }
        } else if (searchState.tracks.isEmpty() && searchState.collections.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 28.dp)
            ) {
                Text(
                    text = strings.searchNoResults,
                    style = MaterialTheme.typography.bodyLarge,
                    color = tokens.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (searchState.collections.isNotEmpty()) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(
                                items = searchState.collections,
                                key = { "${it.browseId}_${it.title}" }
                            ) { col ->
                                CollectionCardItem(
                                    item = col,
                                    onClick = { onOpenCollection(col) }
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }

                items(
                    items = searchState.tracks,
                    key = { it.videoId }
                ) { track ->
                    Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                        TrackRowItem(
                            track = track,
                            isActiveTrack = track.videoId == activeTrackId,
                            isFavorite = track.videoId in favoriteIds,
                            onPlayClick = { onPlayTrack(track) },
                            onToggleFavorite = { onToggleFavorite(track) }
                        )
                    }
                }
            }
        }
    }
}

// ============================================================================
// 3. LIBRARY TAB (Local Favorites + Google YouTube Music Playlists & Liked)
// ============================================================================

@Composable
private fun LibraryTabContent(
    viewModel: UnheardViewModel,
    prefs: UserPreferencesState,
    libraryState: LibraryUiState,
    favoriteTracks: List<Track>,
    favoriteIds: Set<String>,
    activeTrackId: String?,
    onPlayAllFavorites: (Boolean) -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onOpenCollection: (MediaCollectionItem) -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    var showYtmWebView by remember { mutableStateOf(false) }

    if (showYtmWebView) {
        YtmLoginWebViewDialog(
            onDismiss = { showYtmWebView = false },
            onCookiesCaptured = { cookies ->
                viewModel.saveYoutubeMusicCookies(cookies)
                showYtmWebView = false
            }
        )
    }

    LazyColumn(
        contentPadding = PaddingValues(top = 16.dp, bottom = 24.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                text = tokens.formatHeading(strings.navLibrary),
                style = MaterialTheme.typography.displayMedium,
                color = tokens.textPrimary,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Spacer(Modifier.height(20.dp))
        }

        // Local Favorites Section
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
            ) {
                ThemedSectionBadge(text = "${strings.libraryFavoritesTitle} (${favoriteTracks.size})")
                if (favoriteTracks.isNotEmpty()) {
                    ThemedActionPillButton(
                        text = strings.shuffleBtn,
                        showArrowUpRight = false,
                        onClick = { onPlayAllFavorites(true) }
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        if (favoriteTracks.isEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                    ThemedCard(contentPadding = PaddingValues(18.dp)) {
                        Text(
                            text = strings.libraryFavoritesEmpty,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                        )
                    }
                }
            }
        } else {
            items(
                items = favoriteTracks,
                key = { "fav_${it.videoId}" }
            ) { track ->
                Box(modifier = Modifier.padding(horizontal = 12.dp)) {
                    TrackRowItem(
                        track = track,
                        isActiveTrack = track.videoId == activeTrackId,
                        isFavorite = true,
                        onPlayClick = { onPlayTrack(track, favoriteTracks) },
                        onToggleFavorite = { onToggleFavorite(track) }
                    )
                }
            }
        }

        // YouTube Music Account Library Section
        item {
            Spacer(Modifier.height(24.dp))
            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                ThemedSectionBadge(text = strings.libraryYtmTitle)
            }
            Spacer(Modifier.height(12.dp))
        }

        if (!prefs.ytmConnected) {
            item {
                Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                    ThemedCard(contentPadding = PaddingValues(18.dp)) {
                        Text(
                            text = strings.libraryConnectYtmDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            horizontalArrangement = Arrangement.End,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            ThemedActionPillButton(
                                text = strings.settingsConnectBtn,
                                showArrowUpRight = true,
                                onClick = { showYtmWebView = true }
                            )
                        }
                    }
                }
            }
        } else if (libraryState.isLoadingYtm) {
            item {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp)
                ) {
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                }
            }
        } else {
            itemsIndexed(
                items = libraryState.ytmSections,
                key = { idx, sec -> "ytm_lib_${sec.title}_$idx" }
            ) { _, sec ->
                if (sec.collections.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(
                            items = sec.collections,
                            key = { "libcol_${it.browseId}" }
                        ) { col ->
                            CollectionCardItem(
                                item = col,
                                onClick = { onOpenCollection(col) }
                            )
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                }

                if (sec.tracks.isNotEmpty()) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp)) {
                        sec.tracks.take(15).forEach { track ->
                            TrackRowItem(
                                track = track,
                                isActiveTrack = track.videoId == activeTrackId,
                                isFavorite = track.videoId in favoriteIds,
                                onPlayClick = { onPlayTrack(track, sec.tracks) },
                                onToggleFavorite = { onToggleFavorite(track) }
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 4. SETTINGS TAB (Themes, 5 Languages, Shader, Accounts, Clear Cache, Restart)
// ============================================================================

@Composable
private fun SettingsTabContent(
    viewModel: UnheardViewModel,
    prefs: UserPreferencesState,
    onRestartOnboarding: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val scope = rememberCoroutineScope()

    var showYtmWebView by remember { mutableStateOf(false) }
    var unheardCodeField by remember { mutableStateOf("") }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }

    if (showYtmWebView) {
        YtmLoginWebViewDialog(
            onDismiss = { showYtmWebView = false },
            onCookiesCaptured = { cookies ->
                viewModel.saveYoutubeMusicCookies(cookies)
                showYtmWebView = false
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp)
    ) {
        Text(
            text = tokens.formatHeading(strings.settingsHeader),
            style = MaterialTheme.typography.displayMedium,
            color = tokens.textPrimary,
        )

        Spacer(Modifier.height(20.dp))

        // 1. Appearance & Language
        ThemedCard(contentPadding = PaddingValues(18.dp)) {
            ThemedSectionBadge(text = strings.settingsAppearanceSection)

            Spacer(Modifier.height(16.dp))

            Text(
                text = strings.settingsLanguageLabel,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                AppLanguage.entries.forEach { lang ->
                    val active = prefs.language == lang
                    val shape = RoundedCornerShape(tokens.buttonRadius)
                    Box(
                        modifier = Modifier
                            .clip(shape)
                            .background(if (active) Color.White else Color.Transparent, shape)
                            .border(
                                BorderStroke(
                                    width = if (tokens.style == AppThemeStyle.BRUTALISTA) 2.dp else 1.dp,
                                    color = if (active) Color.White else tokens.borderSubtle
                                ),
                                shape
                            )
                            .clickable { viewModel.setLanguage(lang) }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "${lang.badge} · ${lang.nativeName}",
                            color = if (active) Color.Black else tokens.textSecondary,
                            fontFamily = tokens.headingFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = strings.settingsThemeLabel,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                val themes = listOf(
                    AppThemeStyle.EXPRESIVO to strings.themeExpressiveName,
                    AppThemeStyle.SIMPLE to strings.themeSimpleName,
                    AppThemeStyle.BRUTALISTA to strings.themeBrutalistName,
                )
                themes.forEach { (style, label) ->
                    val active = prefs.themeStyle == style
                    val shape = RoundedCornerShape(tokens.buttonRadius)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .clip(shape)
                            .background(if (active) Color.White else Color.Transparent, shape)
                            .border(
                                BorderStroke(
                                    width = if (tokens.style == AppThemeStyle.BRUTALISTA) 2.dp else 1.dp,
                                    color = if (active) Color.White else tokens.borderSubtle
                                ),
                                shape
                            )
                            .clickable { viewModel.setThemeStyle(style) }
                            .padding(vertical = 10.dp, horizontal = 6.dp)
                    ) {
                        Text(
                            text = tokens.formatHeading(label),
                            color = if (active) Color.Black else tokens.textSecondary,
                            fontFamily = tokens.headingFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            HorizontalDivider(color = tokens.borderSubtle)
            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tokens.formatHeading(strings.shaderToggleTitle),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = strings.shaderToggleDesc,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                    )
                }
                Switch(
                    checked = prefs.shaderEnabled,
                    onCheckedChange = { viewModel.setShaderEnabled(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.Black,
                        checkedTrackColor = Color.White,
                        uncheckedThumbColor = Color(0xFF9E9EA6),
                        uncheckedTrackColor = Color(0xFF232327),
                    )
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // 2. Connected Accounts
        ThemedCard(contentPadding = PaddingValues(18.dp)) {
            ThemedSectionBadge(text = strings.settingsAccountsSection)

            Spacer(Modifier.height(14.dp))

            Text(
                text = tokens.formatHeading("Unheard"),
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
            )
            Spacer(Modifier.height(4.dp))
            if (prefs.unheardUsername.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = String.format(strings.loginUnheardConnectedAs, prefs.unheardUsername),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                    )
                    ThemedActionPillButton(
                        text = strings.settingsDisconnectBtn,
                        showArrowUpRight = false,
                        onClick = { viewModel.disconnectUnheardAccount() }
                    )
                }
            } else {
                Text(
                    text = strings.settingsUnheardNotConnected,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textSecondary,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemedTextField(
                        value = unheardCodeField,
                        onValueChange = { unheardCodeField = formatUnheardTokenInput(it) },
                        placeholder = strings.loginUnheardCodePlaceholder,
                        modifier = Modifier.weight(1f)
                    )
                    ThemedActionPillButton(
                        text = strings.settingsConnectBtn,
                        showArrowUpRight = false,
                        enabled = unheardCodeField.length == 13,
                        onClick = {
                            scope.launch {
                                val res = viewModel.verifyAndSaveUnheardCode(unheardCodeField)
                                feedbackMessage = if (res.isSuccess) {
                                    unheardCodeField = ""
                                    null
                                } else {
                                    strings.loginUnheardInvalidCode
                                }
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = tokens.borderSubtle)
            Spacer(Modifier.height(14.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tokens.formatHeading("YouTube Music"),
                        style = MaterialTheme.typography.titleMedium,
                        color = tokens.textPrimary,
                    )
                    Text(
                        text = if (prefs.ytmConnected) strings.settingsYtmConnected else strings.settingsYtmNotConnected,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tokens.textSecondary,
                    )
                }
                Spacer(Modifier.width(10.dp))
                ThemedActionPillButton(
                    text = if (prefs.ytmConnected) strings.settingsDisconnectBtn else strings.settingsConnectBtn,
                    showArrowUpRight = !prefs.ytmConnected,
                    onClick = {
                        if (prefs.ytmConnected) {
                            viewModel.disconnectYoutubeMusic()
                        } else {
                            showYtmWebView = true
                        }
                    }
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // 3. Memory & Cache
        ThemedCard(contentPadding = PaddingValues(18.dp)) {
            ThemedSectionBadge(text = strings.settingsStorageSection)
            Spacer(Modifier.height(10.dp))
            Text(
                text = strings.settingsClearCacheDesc,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary,
            )
            Spacer(Modifier.height(12.dp))
            ThemedActionPillButton(
                text = strings.settingsClearCacheBtn,
                showArrowUpRight = false,
                onClick = {
                    viewModel.clearCacheAndHistory()
                    feedbackMessage = strings.settingsCacheClearedMsg
                }
            )
            if (feedbackMessage != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = feedbackMessage.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        // 4. Restart 4-Screen Onboarding Flow
        ThemedCard(contentPadding = PaddingValues(18.dp)) {
            ThemedSectionBadge(text = strings.settingsOnboardingSection)
            Spacer(Modifier.height(10.dp))
            Text(
                text = strings.settingsRestartOnboardingDesc,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary,
            )
            Spacer(Modifier.height(14.dp))
            ThemedSecondaryButton(
                text = strings.settingsRestartOnboardingBtn,
                onClick = onRestartOnboarding
            )
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = "Unheard v0.2.0 · unheard-core v${viewModel.coreVersion}",
            color = tokens.textMuted,
            fontFamily = tokens.monoFont,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        )
    }
}

// ============================================================================
// TRUE EDGE-TO-EDGE BOTTOM NAVIGATION BAR (Zero Black Strip on Android 14)
// ============================================================================

@Composable
private fun ThemedBottomNavBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA

    val items = listOf(
        MainTab.HOME to strings.navHome,
        MainTab.SEARCH to strings.navSearch,
        MainTab.LIBRARY to strings.navLibrary,
        MainTab.SETTINGS to strings.navSettings,
    )

    val barSurfaceColor = if (tokens.style == AppThemeStyle.EXPRESIVO) {
        Color(0xFF161619)
    } else {
        Color.Black
    }

    // Outer background extends all the way down behind the gesture navigation pill;
    // navigationBarsPadding() is applied EXCLUSIVELY inside the inner Row!
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(barSurfaceColor)
    ) {
        HorizontalDivider(
            thickness = if (isBrutal) 2.2.dp else 1.dp,
            color = if (isBrutal) Color.White else tokens.borderSubtle
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceAround,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 8.dp)
        ) {
            items.forEach { (tab, label) ->
                val selected = tab == activeTab
                val pillShape = RoundedCornerShape(if (isBrutal) 0.dp else 999.dp)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clip(pillShape)
                        .background(
                            when {
                                selected && isBrutal -> Color.White
                                selected && tokens.style == AppThemeStyle.EXPRESIVO -> Color(0xFF2B2B31)
                                else -> Color.Transparent
                            },
                            pillShape
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(vertical = 7.dp, horizontal = 4.dp)
                ) {
                    NavTabGlyph(
                        tab = tab,
                        color = when {
                            selected && isBrutal -> Color.Black
                            selected -> Color.White
                            else -> tokens.textMuted
                        }
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = tokens.formatHeading(label),
                        color = when {
                            selected && isBrutal -> Color.Black
                            selected -> Color.White
                            else -> tokens.textMuted
                        },
                        fontFamily = tokens.headingFont,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        fontSize = 11.sp,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun NavTabGlyph(tab: MainTab, color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        when (tab) {
            MainTab.HOME -> {
                val p = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w * 0.5f, h * 0.14f)
                    lineTo(w * 0.88f, h * 0.46f)
                    lineTo(w * 0.88f, h * 0.86f)
                    lineTo(w * 0.12f, h * 0.86f)
                    lineTo(w * 0.12f, h * 0.46f)
                    close()
                }
                drawPath(p, color, style = Stroke(width = stroke))
            }
            MainTab.SEARCH -> {
                drawCircle(color, radius = w * 0.30f, center = Offset(w * 0.44f, h * 0.44f), style = Stroke(width = stroke))
                drawLine(color, Offset(w * 0.66f, h * 0.66f), Offset(w * 0.88f, h * 0.88f), strokeWidth = stroke, cap = StrokeCap.Round)
            }
            MainTab.LIBRARY -> {
                drawLine(color, Offset(w * 0.22f, h * 0.18f), Offset(w * 0.22f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.48f, h * 0.18f), Offset(w * 0.48f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.68f, h * 0.22f), Offset(w * 0.84f, h * 0.82f), strokeWidth = stroke, cap = StrokeCap.Round)
            }
            MainTab.SETTINGS -> {
                drawCircle(color, radius = w * 0.24f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(width = stroke))
                drawLine(color, Offset(w * 0.5f, h * 0.10f), Offset(w * 0.5f, h * 0.22f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.5f, h * 0.78f), Offset(w * 0.5f, h * 0.90f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.10f, h * 0.5f), Offset(w * 0.22f, h * 0.5f), strokeWidth = stroke, cap = StrokeCap.Round)
                drawLine(color, Offset(w * 0.78f, h * 0.5f), Offset(w * 0.90f, h * 0.5f), strokeWidth = stroke, cap = StrokeCap.Round)
            }
        }
    }
}
