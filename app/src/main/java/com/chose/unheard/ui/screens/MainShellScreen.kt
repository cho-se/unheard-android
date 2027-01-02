package com.chose.unheard.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.BuildConfig
import com.chose.unheard.R
import com.chose.unheard.core.MediaCollectionItem
import com.chose.unheard.core.SearchFilter
import com.chose.unheard.core.Track
import com.chose.unheard.data.AppLanguage
import com.chose.unheard.data.AppThemeStyle
import com.chose.unheard.data.UserPreferencesState
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.ui.HomeUiState
import com.chose.unheard.ui.LibraryUiState
import com.chose.unheard.ui.SearchUiState
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.components.BrowseDetailsContent
import com.chose.unheard.ui.components.CollectionCardItem
import com.chose.unheard.ui.components.HomeSkeletonLoader
import com.chose.unheard.ui.components.LocalIsAudioPlaying
import com.chose.unheard.ui.components.PlaybackErrorBanner
import com.chose.unheard.ui.components.RecentTrackCard
import com.chose.unheard.ui.components.SearchGlyph
import com.chose.unheard.ui.components.ShaderPalette
import com.chose.unheard.ui.components.SlidingSegmentedControl
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedChip
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.components.ThemedSwitchRow
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.components.TrackRowItem
import com.chose.unheard.ui.components.YtmLoginWebViewDialog
import com.chose.unheard.ui.components.extractPaletteFromArtworkUrl
import com.chose.unheard.ui.components.focusIn
import com.chose.unheard.ui.components.rememberFocusBlur
import com.chose.unheard.ui.components.themedSurface
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.segment
import com.chose.unheard.ui.theme.themedInteractivePress
import com.chose.unheard.ui.theme.tintedBy
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class MainTab { HOME, SEARCH, LIBRARY, SETTINGS }

private enum class ShellSlot { CONTENT, SHEET, BOTTOM }

/**
 * Stacks tab content, player sheet and bottom chrome in one pass. The chrome is measured first so the
 * content ends exactly where it starts, and it is drawn above the sheet so it can slide away over it.
 * Sheet and chrome are only placed while they can be seen, which also keeps them out of touch handling.
 */
@Composable
private fun PlayerShellLayout(
    sheet: PlayerSheetState,
    content: @Composable () -> Unit,
    player: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
) {
    Layout(
        content = {
            Box(Modifier.layoutId(ShellSlot.CONTENT)) { content() }
            Box(Modifier.layoutId(ShellSlot.SHEET)) { player() }
            Column(Modifier.layoutId(ShellSlot.BOTTOM)) { bottom() }
        },
        modifier = Modifier.fillMaxSize().background(LocalUnheardTokens.current.background)
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        fun slot(id: ShellSlot) = measurables.first { it.layoutId == id }
        val chrome = slot(ShellSlot.BOTTOM).measure(Constraints(minWidth = w, maxWidth = w, maxHeight = h))
        val body = slot(ShellSlot.CONTENT).measure(Constraints.fixed(w, (h - chrome.height).coerceAtLeast(0)))
        val overlay = slot(ShellSlot.SHEET).measure(Constraints.fixed(w, h))
        // The mini player is the first thing in the chrome, so this is its resting top edge.
        sheet.travelPx = (h - chrome.height).coerceAtLeast(1).toFloat()
        layout(w, h) {
            body.place(0, 0)
            if (sheet.isVisible) overlay.place(0, 0)
            if (!sheet.isFullyOpen) chrome.place(0, h - chrome.height)
        }
    }
}

@Composable
fun MainShellScreen(
    viewModel: UnheardViewModel,
    prefs: UserPreferencesState,
    onRestartOnboarding: () -> Unit,
) {
    val baseTokens = LocalUnheardTokens.current
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val sheet = rememberPlayerSheetState(prefs.themeStyle)

    // Position ticks stay inside `livePlayback`; `playback` only changes when something else does.
    val playbackHolder = viewModel.playbackState.collectAsState()
    val livePlayback = remember(playbackHolder) { { playbackHolder.value } }
    val playback by remember(playbackHolder) {
        derivedStateOf { playbackHolder.value.copy(positionMs = 0L, positionAnchorElapsedMs = 0L) }
    }
    val isAudioPlaying = remember(playbackHolder) {
        { playbackHolder.value.isPlaying && !playbackHolder.value.isBuffering }
    }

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

    val currentTrack = playback.currentTrack
    val activeTrackId = currentTrack?.videoId
    LaunchedEffect(currentTrack == null) {
        // Without a track there is no sheet, and an open one would leave the navigation bar off screen.
        if (currentTrack == null) sheet.hideImmediately()
    }

    val artUrl = currentTrack?.bestThumbnailUrl(highRes = true)
    var palette by remember(baseTokens.style) { mutableStateOf(ShaderPalette.defaultFor(baseTokens.style)) }
    var songAccent by remember(baseTokens.style) { mutableStateOf<Color?>(null) }
    LaunchedEffect(artUrl, baseTokens.style) {
        val extracted = artUrl?.let { extractPaletteFromArtworkUrl(context, it) }
        palette = extracted ?: ShaderPalette.defaultFor(baseTokens.style)
        // Retinting the theme recomposes the whole shell once, so it waits for the cover to land.
        delay(600L)
        songAccent = extracted?.accent
    }
    val tokens = remember(baseTokens, songAccent) {
        songAccent?.takeIf { baseTokens.isExpressive }?.let { baseTokens.tintedBy(it) } ?: baseTokens
    }
    // Lives here so that coming back to Home does not replay entrances already seen.
    val homeSeen = remember { mutableSetOf<Any>() }
    val contentBlur = rememberFocusBlur(maxRadius = 10.dp, edge = TileMode.Clamp)
    // Equalizers behind a moving or open player would force the blurred layer to redraw every frame.
    val isContentPlaying = remember(isAudioPlaying, sheet) { { isAudioPlaying() && !sheet.isVisible } }

    LaunchedEffect(Unit) {
        viewModel.loadHomeFeed(force = false)
    }

    LaunchedEffect(activeTab, prefs.ytmConnected) {
        if (activeTab == MainTab.LIBRARY && prefs.ytmConnected) {
            viewModel.loadYoutubeLibrary(force = false)
        }
    }

    val showingBrowseOverlay = browseState.isLoading || browseState.details != null
    BackHandler(enabled = showingBrowseOverlay && !sheet.isExpanded) {
        viewModel.closeBrowseCollection()
    }

    CompositionLocalProvider(
        LocalUnheardTokens provides tokens,
        LocalIsAudioPlaying provides isAudioPlaying
    ) {
        PlayerShellLayout(
            sheet = sheet,
            content = {
                CompositionLocalProvider(LocalIsAudioPlaying provides isContentPlaying) { Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(tokens.background)
                        .graphicsLayer {
                            val p = sheet.progress()
                            val s = 1f - 0.06f * p
                            scaleX = s
                            scaleY = s
                            // A fully covered layer is skipped by the GPU.
                            alpha = if (p >= 0.999f) 0f else 1f
                            // Focus pull: pulling the player down brings the app back into focus.
                            renderEffect = contentBlur.at(segment(p, 0.04f, 0.65f))
                            clip = renderEffect != null
                        }
                        .statusBarsPadding()
                ) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        AnimatedContent(
                            targetState = if (showingBrowseOverlay) null else activeTab,
                            transitionSpec = {
                                val from = initialState
                                val to = targetState
                                // `null` is the collection page, one level deeper than any tab.
                                val forward = to == null || (from != null && to > from)
                                UnheardMotion.directional(tokens.style, forward)
                            },
                            modifier = Modifier.fillMaxSize(),
                            label = "main_tab"
                        ) { targetTab ->
                            when (targetTab) {
                                null -> BrowseDetailsContent(
                                    isLoading = browseState.isLoading,
                                    details = browseState.details,
                                    activeTrackId = activeTrackId,
                                    favoriteIds = favoriteIds,
                                    onBack = { viewModel.closeBrowseCollection() },
                                    onPlayAll = { list, shuffle -> viewModel.playCollectionTracks(list, shuffle) },
                                    onPlayTrack = { track, list -> viewModel.playSingleTrackWithRadio(track, list) },
                                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                                    bottomContentPadding = 8.dp
                                )

                                MainTab.HOME -> HomeTabContent(
                                    homeState = homeState,
                                    seen = homeSeen,
                                    prefs = prefs,
                                    recentTracks = recentTracks,
                                    activeTrackId = activeTrackId,
                                    favoriteIds = favoriteIds,
                                    onRefresh = { viewModel.loadHomeFeed(force = true) },
                                    onOpenProfileSettings = {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        activeTab = MainTab.SETTINGS
                                    },
                                    onPlayTrack = { track, ctx -> viewModel.playSingleTrackWithRadio(track, ctx) },
                                    onOpenCollection = { viewModel.openBrowseCollection(it) },
                                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                                )

                                MainTab.SEARCH -> SearchTabContent(
                                    searchState = searchState,
                                    activeTrackId = activeTrackId,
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
                                    activeTrackId = activeTrackId,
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

                    // Visible technical error banner (never fails silently!)
                    val activeErr = playback.errorMessage
                    if (activeErr != null) {
                        PlaybackErrorBanner(
                            errorTag = activeErr,
                            onRetry = {
                                playback.currentTrack?.let { t ->
                                    viewModel.playSingleTrackWithRadio(t, playback.queue)
                                }
                            },
                            onDismiss = { viewModel.playerController.dismissError() }
                        )
                    }
                } }
            },
            player = {
                FullScreenPlayerOverlay(
                    sheet = sheet,
                    shaderEnabled = prefs.shaderEnabled,
                    palette = palette,
                    playback = playback,
                    livePlayback = livePlayback,
                    lyricsState = lyricsState,
                    favoriteIds = favoriteIds,
                    onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                    onSeekToMs = { viewModel.playerController.seekTo(it) },
                    onSkipNext = { viewModel.playerController.skipNext() },
                    onSkipPrevious = { viewModel.playerController.skipPrevious() },
                    onToggleShuffle = { viewModel.playerController.toggleShuffle() },
                    onCycleRepeat = { viewModel.playerController.cycleRepeatMode() },
                    onJumpToQueueIndex = { viewModel.playerController.jumpToQueueIndex(it) },
                    onToggleFavorite = { viewModel.toggleFavorite(it) },
                    onToggleLyricVote = { viewModel.toggleCurrentLyricVote() },
                    onSelectLyricProvider = { viewModel.selectLyricProvider(it) },
                )
            },
            bottom = {
                if (currentTrack != null) {
                    PersistentMiniPlayerBar(
                        playback = playback,
                        livePlayback = livePlayback,
                        sheet = sheet,
                        isFavorite = currentTrack.videoId in favoriteIds,
                        onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                        onSkipNext = { viewModel.playerController.skipNext() },
                        onToggleFavorite = { viewModel.toggleFavorite(it) }
                    )
                    if (tokens.isExpressive) Spacer(Modifier.height(8.dp))
                }
                ThemedBottomNavBar(
                    activeTab = activeTab,
                    sheetProgress = sheet.progress,
                    onSelectTab = { tab ->
                        if (tab != activeTab) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        if (showingBrowseOverlay) viewModel.closeBrowseCollection()
                        activeTab = tab
                    }
                )
            }
        )
    }
}

// ============================================================================
// 1. REDESIGNED HOME TAB (PullToRefreshBox, Zero Gaps, YTM 4-Row Quick Picks)
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTabContent(
    homeState: HomeUiState,
    seen: MutableSet<Any>,
    prefs: UserPreferencesState,
    recentTracks: List<Track>,
    activeTrackId: String?,
    favoriteIds: Set<String>,
    onRefresh: () -> Unit,
    onOpenProfileSettings: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onOpenCollection: (MediaCollectionItem) -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val pullState = rememberPullToRefreshState()
    val listState = rememberLazyListState()
    val placement = UnheardMotion.expand(tokens.style, IntOffset.VisibilityThreshold)

    val brandIcon = if (tokens.style == AppThemeStyle.EXPRESIVO) {
        R.drawable.ic_unheard_material
    } else {
        R.drawable.ic_unheard_guitar
    }

    // Strict empty-shelf filtering so orphan titles or blank gaps NEVER appear
    val nonEmptySections = remember(homeState.sections) {
        homeState.sections.filter { it.tracks.isNotEmpty() || it.collections.isNotEmpty() }
    }

    val isPullRefreshing = homeState.isLoading && nonEmptySections.isNotEmpty()

    PullToRefreshBox(
        isRefreshing = isPullRefreshing,
        onRefresh = onRefresh,
        state = pullState,
        indicator = {
            ThemedPullRefreshIndicator(
                pullState = pullState,
                isRefreshing = isPullRefreshing,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(if (tokens.isExpressive) 30.dp else 26.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Compact Top Header (no "Actualizar" button; quick profile/session badge on right)
            item(key = "home_compact_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            // The header sinks and dissolves instead of being cut by the top edge.
                            val gone = if (listState.firstVisibleItemIndex > 0) {
                                1f
                            } else {
                                segment(listState.firstVisibleItemScrollOffset.toFloat(), 0f, size.height)
                            }
                            alpha = 1f - gone
                            translationY = gone * size.height * 0.45f
                        }
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = brandIcon),
                            contentDescription = "Unheard",
                            colorFilter = ColorFilter.tint(tokens.primaryFill),
                            modifier = Modifier.size(if (tokens.isExpressive) 34.dp else 26.dp)
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = "Unheard",
                            fontFamily = tokens.headingFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = if (tokens.isExpressive) 30.sp else 24.sp,
                            letterSpacing = (-0.8).sp,
                            color = tokens.textPrimary,
                        )
                    }

                    val profileLabel = when {
                        prefs.unheardUsername.isNotBlank() -> "@${prefs.unheardUsername}"
                        prefs.ytmConnected -> "YT Music"
                        else -> prefs.language.badge
                    }
                    val chipInteraction = remember { MutableInteractionSource() }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(40.dp)
                            .themedInteractivePress(tokens.style, chipInteraction)
                            .clickable(
                                interactionSource = chipInteraction,
                                indication = null,
                                role = Role.Button,
                                onClick = onOpenProfileSettings
                            )
                            .themedSurface(
                                fill = if (tokens.isExpressive) tokens.secondaryFill else Color.Transparent,
                                radius = if (tokens.isExpressive) 20.dp else 10.dp,
                                border = tokens.borderSubtle,
                                borderWidth = tokens.borderWidth
                            )
                            .padding(horizontal = 14.dp)
                    ) {
                        Text(
                            text = profileLabel,
                            color = tokens.textSecondary,
                            fontFamily = tokens.monoFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            maxLines = 1,
                        )
                    }
                }
            }

            if (recentTracks.isNotEmpty()) {
                item(key = "home_recently_played") {
                    RecentlyPlayedShelf(
                        title = strings.homeRecentlyPlayed,
                        tracks = recentTracks.take(12),
                        seen = seen,
                        activeTrackId = activeTrackId,
                        favoriteIds = favoriteIds,
                        onPlayTrack = { track -> onPlayTrack(track, recentTracks) },
                        onToggleFavorite = onToggleFavorite,
                        modifier = Modifier.animateItem(fadeInSpec = null, placementSpec = placement)
                    )
                }
            }

            // Initial Skeleton Shimmer State (replaces blank screen / giant empty gap)
            if (homeState.isLoading && nonEmptySections.isEmpty()) {
                item(key = "home_skeleton") {
                    HomeSkeletonLoader(Modifier.animateItem(placementSpec = placement))
                }
            } else if (homeState.hasError && nonEmptySections.isEmpty()) {
                item(key = "home_offline_retry") {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 28.dp)
                    ) {
                        ThemedActionPillButton(
                            text = strings.homeOfflineRetry,
                            showArrowUpRight = false,
                            onClick = onRefresh
                        )
                    }
                }
            }

            // InnerTube Shelves (non-empty only!)
            itemsIndexed(
                items = nonEmptySections,
                key = { index, sec -> "shelf_${sec.title}_$index" }
            ) { index, section ->
                val headerLabel = section.title.ifBlank {
                    if (index == 0) strings.homeQuickPicks else "YouTube Music"
                }

                val shelfKey = "shelf_${section.title}_$index"
                Column(
                    modifier = Modifier
                        .animateItem(fadeInSpec = null, placementSpec = placement)
                        .fillMaxWidth()
                        .focusIn(shelfKey, seen, order = index.coerceAtMost(3))
                ) {
                    if (section.tracks.isNotEmpty()) {
                        QuickPicksHorizontalShelf(
                            title = headerLabel,
                            tracks = section.tracks.take(16),
                            shelfKey = shelfKey,
                            seen = seen,
                            activeTrackId = activeTrackId,
                            favoriteIds = favoriteIds,
                            onPlayTrack = { track -> onPlayTrack(track, emptyList()) },
                            onToggleFavorite = onToggleFavorite,
                        )
                    }

                    if (section.collections.isNotEmpty()) {
                        if (section.tracks.isEmpty()) {
                            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                                ThemedSectionBadge(text = headerLabel)
                            }
                            Spacer(Modifier.height(12.dp))
                        } else {
                            Spacer(Modifier.height(10.dp))
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            itemsIndexed(
                                items = section.collections,
                                key = { _, it -> "${it.browseId}_${it.title}" }
                            ) { position, col ->
                                CollectionCardItem(
                                    item = col,
                                    onClick = { onOpenCollection(col) },
                                    modifier = Modifier.focusIn(
                                        key = "$shelfKey/${col.browseId}_${col.title}",
                                        seen = seen,
                                        order = position.coerceAtMost(3),
                                        blurred = shelfKey in seen
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Recently played covers. A song that has just been played comes into focus at the front while the
 * others slide aside to make room for it.
 */
@Composable
private fun RecentlyPlayedShelf(
    title: String,
    tracks: List<Track>,
    seen: MutableSet<Any>,
    activeTrackId: String?,
    favoriteIds: Set<String>,
    onPlayTrack: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    modifier: Modifier = Modifier,
) {
    val placement = UnheardMotion.expand(LocalUnheardTokens.current.style, IntOffset.VisibilityThreshold)
    val rowState = rememberLazyListState()
    val firstId = tracks.first().videoId
    val lastFirstId = remember { arrayOf(firstId) }
    SideEffect {
        if (lastFirstId[0] != firstId) {
            lastFirstId[0] = firstId
            // Lazy rows hold on to the old first item by key, which would leave the new one off screen.
            if (rowState.firstVisibleItemIndex == 0) rowState.requestScrollToItem(0)
        }
    }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(modifier = Modifier.padding(horizontal = 16.dp).focusIn("recent_title", seen)) {
            ThemedSectionBadge(text = title)
        }
        Spacer(Modifier.height(12.dp))
        LazyRow(
            state = rowState,
            flingBehavior = rememberSnapFlingBehavior(rowState, SnapPosition.Start),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(items = tracks, key = { _, track -> track.videoId }) { index, track ->
                RecentTrackCard(
                    track = track,
                    isActiveTrack = track.videoId == activeTrackId,
                    isFavorite = track.videoId in favoriteIds,
                    onPlayClick = { onPlayTrack(track) },
                    onToggleFavorite = { onToggleFavorite(track) },
                    modifier = Modifier
                        .animateItem(fadeInSpec = null, placementSpec = placement)
                        .focusIn("recent/${track.videoId}", seen, order = index.coerceAtMost(3))
                )
            }
        }
    }
}

/**
 * YouTube Music-style horizontal carousel of 4-song stacked columns (52dp cover, 1-line title & artist).
 */
@Composable
private fun QuickPicksHorizontalShelf(
    title: String,
    tracks: List<Track>,
    shelfKey: String,
    seen: MutableSet<Any>,
    activeTrackId: String?,
    favoriteIds: Set<String>,
    onPlayTrack: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    if (tracks.isEmpty()) return
    val columns = remember(tracks) { tracks.chunked(4) }
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    // ~84% of screen width when multiple columns exist so the next column peeks naturally on 360dp Moto G04s
    val columnWidth = if (columns.size > 1) {
        (screenWidthDp * 0.84f).coerceIn(268f, 328f).dp
    } else {
        (screenWidthDp - 32).coerceAtLeast(260).dp
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
            ThemedSectionBadge(text = title)
        }
        Spacer(Modifier.height(12.dp))

        val rowState = rememberLazyListState()
        LazyRow(
            state = rowState,
            flingBehavior = rememberSnapFlingBehavior(rowState, SnapPosition.Start),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(
                items = columns,
                key = { colIdx, group -> "qp_col_${colIdx}_${group.first().videoId}" }
            ) { _, group ->
                Column(
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier.width(columnWidth)
                ) {
                    group.forEachIndexed { row, track ->
                        TrackRowItem(
                            track = track,
                            isActiveTrack = track.videoId == activeTrackId,
                            isFavorite = track.videoId in favoriteIds,
                            onPlayClick = { onPlayTrack(track) },
                            onToggleFavorite = { onToggleFavorite(track) },
                            index = row,
                            count = group.size,
                            showDuration = false,
                            // The first columns rise inside a shelf that is already coming into focus.
                            modifier = Modifier.focusIn(
                                key = "$shelfKey/${track.videoId}",
                                seen = seen,
                                order = row,
                                blurred = shelfKey in seen
                            )
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemedPullRefreshIndicator(
    pullState: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val fraction = if (isRefreshing) 1f else pullState.distanceFraction.coerceIn(0f, 1.25f)
    if (fraction <= 0.02f && !isRefreshing) return

    val density = LocalDensity.current
    val maxDropPx = with(density) { 46.dp.toPx() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .graphicsLayer {
                translationY = (fraction.coerceAtMost(1f) * maxDropPx) - 18.dp.toPx()
                val s = (fraction * 0.95f).coerceIn(0.4f, 1f)
                scaleX = s
                scaleY = s
                alpha = (fraction * 1.3f).coerceIn(0f, 1f)
            }
            .size(42.dp)
            .themedSurface(
                fill = tokens.cardSelectedSurface,
                radius = 21.dp,
                border = tokens.borderSubtle,
                borderWidth = tokens.borderWidth
            )
    ) {
        if (isRefreshing) {
            CircularProgressIndicator(
                color = tokens.primaryFill,
                strokeWidth = 2.dp,
                modifier = Modifier.size(20.dp)
            )
        } else {
            CircularProgressIndicator(
                progress = { (fraction * 0.85f).coerceIn(0.08f, 0.92f) },
                color = tokens.primaryFill,
                strokeWidth = 2.dp,
                modifier = Modifier.size(20.dp)
            )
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
        SearchFilter.ALL to strings.filterAll,
        SearchFilter.SONGS to strings.filterSongs,
        SearchFilter.ALBUMS to strings.filterAlbums,
        SearchFilter.ARTISTS to strings.filterArtists,
        SearchFilter.PLAYLISTS to strings.filterPlaylists,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 10.dp)
    ) {
        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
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
                leadingContent = { SearchGlyph(color = tokens.textSecondary, size = 20.dp) },
                trailingContent = {
                    if (searchState.query.isNotEmpty()) {
                        Text(
                            text = "✕",
                            color = tokens.textMuted,
                            fontSize = 15.sp,
                            modifier = Modifier
                                .clickable { onQueryChange("") }
                                .padding(12.dp)
                        )
                    }
                }
            )
        }

        Spacer(Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            filters.forEach { (filter, label) ->
                ThemedChip(
                    text = label,
                    selected = searchState.filter == filter,
                    onClick = {
                        focusManager.clearFocus()
                        onSubmitSearch(null, filter)
                    }
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (searchState.suggestions.isNotEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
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
                            .padding(vertical = 13.dp, horizontal = 4.dp)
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
                CircularProgressIndicator(color = tokens.primaryFill, strokeWidth = 2.dp)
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
                contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (searchState.collections.isNotEmpty()) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                        Spacer(Modifier.height(14.dp))
                    }
                }

                itemsIndexed(
                    items = searchState.tracks,
                    key = { _, track -> track.videoId }
                ) { index, track ->
                    Box(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 2.dp)) {
                        TrackRowItem(
                            track = track,
                            isActiveTrack = track.videoId == activeTrackId,
                            isFavorite = track.videoId in favoriteIds,
                            onPlayClick = { onPlayTrack(track) },
                            onToggleFavorite = { onToggleFavorite(track) },
                            index = index,
                            count = searchState.tracks.size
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
        contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                text = strings.navLibrary,
                style = MaterialTheme.typography.headlineMedium,
                color = tokens.textPrimary,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(14.dp))
        }

        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                ThemedSectionBadge(
                    text = "${strings.libraryFavoritesTitle} (${favoriteTracks.size})",
                    modifier = Modifier.weight(1f).padding(end = 12.dp)
                )
                if (favoriteTracks.isNotEmpty()) {
                    ThemedActionPillButton(
                        text = strings.shuffleBtn,
                        showArrowUpRight = false,
                        onClick = { onPlayAllFavorites(true) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        if (favoriteTracks.isEmpty()) {
            item {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ThemedCard(contentPadding = PaddingValues(20.dp)) {
                        Text(
                            text = strings.libraryFavoritesEmpty,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                        )
                    }
                }
            }
        } else {
            itemsIndexed(
                items = favoriteTracks,
                key = { _, track -> "fav_${track.videoId}" }
            ) { index, track ->
                Box(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 2.dp)) {
                    TrackRowItem(
                        track = track,
                        isActiveTrack = track.videoId == activeTrackId,
                        isFavorite = true,
                        onPlayClick = { onPlayTrack(track, favoriteTracks) },
                        onToggleFavorite = { onToggleFavorite(track) },
                        index = index,
                        count = favoriteTracks.size
                    )
                }
            }
        }

        item {
            Spacer(Modifier.height(20.dp))
            Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                ThemedSectionBadge(text = strings.libraryYtmTitle)
            }
            Spacer(Modifier.height(10.dp))
        }

        if (!prefs.ytmConnected) {
            item {
                Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ThemedCard(contentPadding = PaddingValues(20.dp)) {
                        Text(
                            text = strings.libraryConnectYtmDesc,
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textSecondary,
                        )
                        Spacer(Modifier.height(12.dp))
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
                        .padding(vertical = 24.dp)
                ) {
                    CircularProgressIndicator(color = tokens.primaryFill, strokeWidth = 2.dp)
                }
            }
        } else {
            val validLibSections = libraryState.ytmSections.filter {
                it.tracks.isNotEmpty() || it.collections.isNotEmpty()
            }
            itemsIndexed(
                items = validLibSections,
                key = { idx, sec -> "ytm_lib_${sec.title}_$idx" }
            ) { _, sec ->
                if (sec.collections.isNotEmpty()) {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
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
                    Spacer(Modifier.height(14.dp))
                }

                if (sec.tracks.isNotEmpty()) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 12.dp)
                    ) {
                        val shown = sec.tracks.take(15)
                        shown.forEachIndexed { index, track ->
                            TrackRowItem(
                                track = track,
                                isActiveTrack = track.videoId == activeTrackId,
                                isFavorite = track.videoId in favoriteIds,
                                onPlayClick = { onPlayTrack(track, sec.tracks) },
                                onToggleFavorite = { onToggleFavorite(track) },
                                index = index,
                                count = shown.size
                            )
                        }
                    }
                }
            }
        }
    }
}

// ============================================================================
// 4. SETTINGS TAB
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
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = strings.settingsHeader,
            style = MaterialTheme.typography.headlineMedium,
            color = tokens.textPrimary,
        )

        Spacer(Modifier.height(16.dp))

        ThemedCard(contentPadding = PaddingValues(20.dp)) {
            ThemedSectionBadge(text = strings.settingsAppearanceSection)

            Spacer(Modifier.height(14.dp))

            Text(
                text = strings.settingsLanguageLabel,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.horizontalScroll(rememberScrollState())
            ) {
                AppLanguage.entries.forEach { lang ->
                    ThemedChip(
                        text = "${lang.badge} · ${lang.nativeName}",
                        selected = prefs.language == lang,
                        onClick = { viewModel.setLanguage(lang) }
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Text(
                text = strings.settingsThemeLabel,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
            )
            Spacer(Modifier.height(8.dp))
            val themes = listOf(AppThemeStyle.EXPRESIVO, AppThemeStyle.SIMPLE)
            SlidingSegmentedControl(
                labels = listOf(strings.themeExpressiveName, strings.themeSimpleName),
                selectedIndex = themes.indexOf(prefs.themeStyle),
                onSelect = { viewModel.setThemeStyle(themes[it]) },
                height = 48.dp,
                fontSize = 14,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = tokens.borderSubtle)
            Spacer(Modifier.height(12.dp))

            ThemedSwitchRow(
                title = strings.shaderToggleTitle,
                description = strings.shaderToggleDesc,
                checked = prefs.shaderEnabled,
                onCheckedChange = { viewModel.setShaderEnabled(it) }
            )
        }

        Spacer(Modifier.height(14.dp))

        ThemedCard(contentPadding = PaddingValues(20.dp)) {
            ThemedSectionBadge(text = strings.settingsAccountsSection)

            Spacer(Modifier.height(12.dp))

            Text(
                text = "Unheard",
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

            Spacer(Modifier.height(14.dp))
            HorizontalDivider(color = tokens.borderSubtle)
            Spacer(Modifier.height(12.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "YouTube Music",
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

        Spacer(Modifier.height(14.dp))

        ThemedCard(contentPadding = PaddingValues(20.dp)) {
            ThemedSectionBadge(text = strings.settingsStorageSection)
            Spacer(Modifier.height(8.dp))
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

        Spacer(Modifier.height(14.dp))

        ThemedCard(contentPadding = PaddingValues(20.dp)) {
            ThemedSectionBadge(text = strings.settingsOnboardingSection)
            Spacer(Modifier.height(8.dp))
            Text(
                text = strings.settingsRestartOnboardingDesc,
                style = MaterialTheme.typography.bodyMedium,
                color = tokens.textSecondary,
            )
            Spacer(Modifier.height(12.dp))
            ThemedSecondaryButton(
                text = strings.settingsRestartOnboardingBtn,
                onClick = onRestartOnboarding
            )
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "Unheard v${BuildConfig.VERSION_NAME} · unheard-core v${viewModel.coreVersion}",
            color = tokens.textMuted,
            fontFamily = tokens.monoFont,
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
        )
    }
}

// ============================================================================
// TRUE EDGE-TO-EDGE BOTTOM NAVIGATION BAR WITH GPU SLIDING INDICATOR
// ============================================================================

@Composable
private fun ThemedBottomNavBar(
    activeTab: MainTab,
    sheetProgress: () -> Float,
    onSelectTab: (MainTab) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val labels = listOf(strings.navHome, strings.navSearch, strings.navLibrary, strings.navSettings)

    val position = animateFloatAsState(
        targetValue = activeTab.ordinal.toFloat(),
        animationSpec = UnheardMotion.expand(tokens.style),
        label = "nav_indicator"
    )

    // The background extends behind Android 14's gesture pill: navigationBarsPadding() is applied
    // only to the inner row. The whole bar follows the sheet 1:1 and leaves through the bottom edge.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer { translationY = sheetProgress() * size.height }
            .background(tokens.navSurface)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp)
    ) {
        Box(modifier = Modifier.height(64.dp)) {
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxWidth(1f / labels.size)
                    .graphicsLayer { translationX = position.value * size.width }
            ) {
                Box(
                    modifier = if (tokens.isExpressive) {
                        Modifier
                            .padding(top = 8.dp)
                            .width(64.dp)
                            .height(32.dp)
                            .background(tokens.secondaryFill, CircleShape)
                    } else {
                        Modifier
                            .width(28.dp)
                            .height(2.dp)
                            .background(tokens.primaryFill)
                    }
                )
            }

            Row(modifier = Modifier.fillMaxWidth()) {
                MainTab.entries.forEach { tab ->
                    val selected = tab == activeTab
                    val interaction = remember { MutableInteractionSource() }
                    val lift = animateFloatAsState(
                        targetValue = if (selected) 1f else 0f,
                        animationSpec = UnheardMotion.micro(tokens.style),
                        label = "nav_icon"
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .height(64.dp)
                            .themedInteractivePress(tokens.style, interaction)
                            .selectable(
                                selected = selected,
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Tab
                            ) { onSelectTab(tab) }
                            .padding(top = 8.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(32.dp)
                                .graphicsLayer {
                                    val s = lerpFloat(1f, if (tokens.isExpressive) 1.14f else 1.06f, lift.value)
                                    scaleX = s
                                    scaleY = s
                                    // Only the gear has a shape that reads as turning.
                                    if (tab == MainTab.SETTINGS) rotationZ = 90f * lift.value
                                }
                        ) {
                            NavTabGlyph(
                                tab = tab,
                                color = if (selected) tokens.primaryFill else tokens.textMuted
                            )
                        }
                        Text(
                            text = labels[tab.ordinal],
                            color = if (selected) tokens.textPrimary else tokens.textMuted,
                            fontFamily = tokens.headingFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.5.sp,
                            lineHeight = 15.sp,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavTabGlyph(tab: MainTab, color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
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
