package com.chose.unheard.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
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
import com.chose.unheard.ui.components.HomeSkeletonLoader
import com.chose.unheard.ui.components.PlaybackErrorBanner
import com.chose.unheard.ui.components.QuickPickCompactRow
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedSecondaryButton
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.components.TrackRowItem
import com.chose.unheard.ui.components.YtmLoginWebViewDialog
import com.chose.unheard.ui.components.brutalistHardShadow
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.themedInteractivePress
import kotlinx.coroutines.launch
import kotlin.math.abs

private enum class MainTab(val index: Int) {
    HOME(0),
    SEARCH(1),
    LIBRARY(2),
    SETTINGS(3),
}

private fun sheetSettleSpec(style: AppThemeStyle): AnimationSpec<Float> = when (style) {
    AppThemeStyle.EXPRESIVO -> spring(dampingRatio = 0.78f, stiffness = 380f)
    AppThemeStyle.SIMPLE -> spring(dampingRatio = 1.0f, stiffness = 580f)
    AppThemeStyle.BRUTALISTA -> spring(dampingRatio = 1.0f, stiffness = 1200f)
}

@Composable
fun MainShellScreen(
    viewModel: UnheardViewModel,
    prefs: UserPreferencesState,
    onRestartOnboarding: () -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val screenHeightPx = with(density) { LocalConfiguration.current.screenHeightDp.dp.toPx() }.coerceAtLeast(1f)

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
    var isPlayerExpanded by rememberSaveable { mutableStateOf(false) }
    var isDraggingSheet by remember { mutableStateOf(false) }
    val playerSheetProgress = remember { Animatable(if (isPlayerExpanded) 1f else 0f) }
    val flingVelocityThresholdPx = with(density) { 420.dp.toPx() }

    fun expandPlayer() {
        isDraggingSheet = false
        isPlayerExpanded = true
        scope.launch {
            playerSheetProgress.animateTo(1f, sheetSettleSpec(prefs.themeStyle))
        }
    }

    fun collapsePlayer() {
        isDraggingSheet = false
        isPlayerExpanded = false
        scope.launch {
            playerSheetProgress.animateTo(0f, sheetSettleSpec(prefs.themeStyle))
        }
    }

    fun dragPlayerBy(deltaYpx: Float) {
        isDraggingSheet = true
        scope.launch {
            val next = (playerSheetProgress.value - (deltaYpx / screenHeightPx)).coerceIn(0f, 1f)
            playerSheetProgress.snapTo(next)
        }
    }

    fun settleDraggedPlayer(fromExpanded: Boolean, velocityPxPerSec: Float) {
        isDraggingSheet = false
        val curr = playerSheetProgress.value
        val upwardVelocityPx = -velocityPxPerSec
        val shouldExpand = when {
            abs(upwardVelocityPx) >= flingVelocityThresholdPx -> upwardVelocityPx > 0f
            fromExpanded -> curr > 0.74f
            else -> curr > 0.18f
        }
        isPlayerExpanded = shouldExpand
        val progressVelocity = (upwardVelocityPx / screenHeightPx).coerceIn(-8f, 8f)
        scope.launch {
            playerSheetProgress.animateTo(
                targetValue = if (shouldExpand) 1f else 0f,
                animationSpec = sheetSettleSpec(prefs.themeStyle),
                initialVelocity = progressVelocity
            )
        }
    }

    LaunchedEffect(Unit) {
        viewModel.loadHomeFeed(force = false)
    }

    LaunchedEffect(activeTab, prefs.ytmConnected) {
        if (activeTab == MainTab.LIBRARY && prefs.ytmConnected) {
            viewModel.loadYoutubeLibrary(force = false)
        }
    }

    val showingBrowseOverlay = browseState.isLoading || browseState.details != null
    BackHandler(enabled = showingBrowseOverlay && !isPlayerExpanded) {
        viewModel.closeBrowseCollection()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tokens.background)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Content area (uses statusBarsPadding at top; bottom bar owns physical bottom edge)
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
                        bottomContentPadding = 8.dp
                    )
                } else {
                    val activeStyle = prefs.themeStyle
                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            val movingRight = targetState.index > initialState.index
                            val enterDir = if (movingRight) 1 else -1
                            val exitDir = -enterDir

                            val (enter, exit) = when (activeStyle) {
                                AppThemeStyle.EXPRESIVO -> {
                                    val offsetSpring = spring(
                                        dampingRatio = 0.82f,
                                        stiffness = 420f,
                                        visibilityThreshold = IntOffset.VisibilityThreshold
                                    )
                                    val scaleSpring = spring<Float>(
                                        dampingRatio = 0.82f,
                                        stiffness = 420f
                                    )
                                    val e = slideInHorizontally(animationSpec = offsetSpring) { fullW ->
                                        (fullW * 0.18f * enterDir).toInt()
                                    } + fadeIn(
                                        animationSpec = tween(190, easing = FastOutSlowInEasing)
                                    ) + scaleIn(
                                        initialScale = 0.97f,
                                        animationSpec = scaleSpring
                                    )
                                    val x = slideOutHorizontally(animationSpec = offsetSpring) { fullW ->
                                        (fullW * 0.12f * exitDir).toInt()
                                    } + fadeOut(
                                        animationSpec = tween(140, easing = FastOutSlowInEasing)
                                    )
                                    e to x
                                }

                                AppThemeStyle.SIMPLE -> {
                                    val slideSpec = tween<IntOffset>(
                                        durationMillis = 220,
                                        easing = FastOutSlowInEasing
                                    )
                                    val e = slideInHorizontally(animationSpec = slideSpec) { fullW ->
                                        (fullW * 0.18f * enterDir).toInt()
                                    } + fadeIn(
                                        animationSpec = tween(220, easing = FastOutSlowInEasing)
                                    )
                                    val x = slideOutHorizontally(animationSpec = slideSpec) { fullW ->
                                        (fullW * 0.12f * exitDir).toInt()
                                    } + fadeOut(
                                        animationSpec = tween(160, easing = FastOutSlowInEasing)
                                    )
                                    e to x
                                }

                                AppThemeStyle.BRUTALISTA -> {
                                    val slideSpec = tween<IntOffset>(
                                        durationMillis = 150,
                                        easing = LinearOutSlowInEasing
                                    )
                                    val e = slideInHorizontally(animationSpec = slideSpec) { fullW ->
                                        (fullW * 0.11f * enterDir).toInt()
                                    } + fadeIn(
                                        animationSpec = tween(150, easing = LinearOutSlowInEasing)
                                    )
                                    val x = slideOutHorizontally(animationSpec = slideSpec) { fullW ->
                                        (fullW * 0.08f * exitDir).toInt()
                                    } + fadeOut(
                                        animationSpec = tween(110, easing = LinearOutSlowInEasing)
                                    )
                                    e to x
                                }
                            }

                            (enter togetherWith exit).using(SizeTransform(clip = true))
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "directional_main_tab_transition"
                    ) { targetTab ->
                        when (targetTab) {
                            MainTab.HOME -> HomeTabContent(
                                homeState = homeState,
                                prefs = prefs,
                                recentTracks = recentTracks,
                                activeTrackId = playbackState.currentTrack?.videoId,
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
            }

            // Visible technical error banner (never fails silently!)
            val activeErr = playbackState.errorMessage
            if (activeErr != null) {
                PlaybackErrorBanner(
                    errorTag = activeErr,
                    onRetry = {
                        playbackState.currentTrack?.let { t ->
                            viewModel.playSingleTrackWithRadio(t, playbackState.queue)
                        }
                    },
                    onDismiss = { viewModel.playerController.dismissError() }
                )
            }

            // Persistent Mini-Player docked flush directly above Edge-to-Edge Nav Bar
            val currentTrack = playbackState.currentTrack
            if (currentTrack != null) {
                PersistentMiniPlayerBar(
                    playbackState = playbackState,
                    sheetProgressProvider = { playerSheetProgress.value },
                    isFavorite = currentTrack.videoId in favoriteIds,
                    onTapExpand = ::expandPlayer,
                    onInteractiveDragDeltaPx = ::dragPlayerBy,
                    onInteractiveDragEnd = { velY -> settleDraggedPlayer(fromExpanded = false, velocityPxPerSec = velY) },
                    onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                    onSkipNext = { viewModel.playerController.skipNext() },
                    onToggleFavorite = { viewModel.toggleFavorite(it) }
                )
            }

            ThemedBottomNavBar(
                activeTab = activeTab,
                onSelectTab = { tab ->
                    if (tab != activeTab) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    if (showingBrowseOverlay) viewModel.closeBrowseCollection()
                    activeTab = tab
                }
            )
        }

        // Interactive 60fps Full-Screen Player Overlay
        FullScreenPlayerOverlay(
            sheetProgressProvider = { playerSheetProgress.value },
            isExpanded = isPlayerExpanded && playbackState.currentTrack != null,
            isDraggingSheet = isDraggingSheet,
            shaderEnabled = prefs.shaderEnabled,
            playbackState = playbackState,
            lyricsState = lyricsState,
            favoriteIds = favoriteIds,
            onCollapse = ::collapsePlayer,
            onInteractiveDragDeltaPx = ::dragPlayerBy,
            onInteractiveDragEnd = { velY -> settleDraggedPlayer(fromExpanded = true, velocityPxPerSec = velY) },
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
    }
}

// ============================================================================
// 1. REDESIGNED HOME TAB (PullToRefreshBox, Zero Gaps, YTM 4-Row Quick Picks)
// ============================================================================

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTabContent(
    homeState: HomeUiState,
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
            contentPadding = PaddingValues(top = 6.dp, bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            // Compact Top Header (no "Actualizar" button; quick profile/session badge on right)
            item(key = "home_compact_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(id = brandIcon),
                            contentDescription = "Unheard",
                            colorFilter = ColorFilter.tint(Color.White),
                            modifier = Modifier.size(26.dp)
                        )
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = tokens.formatHeading("Unheard"),
                            fontFamily = tokens.headingFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 23.sp,
                            color = tokens.textPrimary,
                        )
                    }

                    val profileLabel = when {
                        prefs.unheardUsername.isNotBlank() -> "@${prefs.unheardUsername}"
                        prefs.ytmConnected -> "YT Music"
                        else -> prefs.language.badge
                    }
                    val pillShape = RoundedCornerShape(tokens.buttonRadius)
                    val chipInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .themedInteractivePress(tokens.style, chipInteraction, brutalOffset = 2.dp)
                            .clip(pillShape)
                            .background(
                                if (tokens.style == AppThemeStyle.EXPRESIVO) Color(0xFF1F1F25) else Color.Transparent,
                                pillShape
                            )
                            .border(
                                BorderStroke(
                                    width = if (tokens.style == AppThemeStyle.BRUTALISTA) 1.8.dp else 1.dp,
                                    color = if (tokens.style == AppThemeStyle.BRUTALISTA) Color.White else tokens.borderSubtle
                                ),
                                pillShape
                            )
                            .clickable(
                                interactionSource = chipInteraction,
                                indication = null,
                                onClick = onOpenProfileSettings
                            )
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = profileLabel,
                            color = tokens.textSecondary,
                            fontFamily = tokens.monoFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Recently Played (compact 4-row horizontal columns)
            if (recentTracks.isNotEmpty()) {
                item(key = "home_recently_played") {
                    QuickPicksHorizontalShelf(
                        title = strings.homeRecentlyPlayed,
                        tracks = recentTracks.take(12),
                        activeTrackId = activeTrackId,
                        favoriteIds = favoriteIds,
                        onPlayTrack = { track -> onPlayTrack(track, recentTracks) },
                        onToggleFavorite = onToggleFavorite,
                    )
                }
            }

            // Initial Skeleton Shimmer State (replaces blank screen / giant empty gap)
            if (homeState.isLoading && nonEmptySections.isEmpty()) {
                item(key = "home_skeleton") {
                    HomeSkeletonLoader()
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

                Column(modifier = Modifier.fillMaxWidth()) {
                    if (section.tracks.isNotEmpty()) {
                        QuickPicksHorizontalShelf(
                            title = headerLabel,
                            tracks = section.tracks.take(16),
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
                            Spacer(Modifier.height(10.dp))
                        } else {
                            Spacer(Modifier.height(10.dp))
                        }

                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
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
}

/**
 * YouTube Music-style horizontal carousel of 4-song stacked columns (52dp cover, 1-line title & artist).
 */
@Composable
private fun QuickPicksHorizontalShelf(
    title: String,
    tracks: List<Track>,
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
        Spacer(Modifier.height(8.dp))

        LazyRow(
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
                    group.forEach { track ->
                        QuickPickCompactRow(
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemedPullRefreshIndicator(
    pullState: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val isBrutal = tokens.style == AppThemeStyle.BRUTALISTA
    val fraction = if (isRefreshing) 1f else pullState.distanceFraction.coerceIn(0f, 1.25f)
    if (fraction <= 0.02f && !isRefreshing) return

    val density = LocalDensity.current
    val maxDropPx = with(density) { 46.dp.toPx() }
    val indicatorShape = when (tokens.style) {
        AppThemeStyle.EXPRESIVO -> CircleShape
        AppThemeStyle.SIMPLE -> CircleShape
        AppThemeStyle.BRUTALISTA -> RoundedCornerShape(0.dp)
    }

    Box(
        modifier = modifier
            .graphicsLayer {
                translationY = (fraction.coerceAtMost(1f) * maxDropPx) - 18.dp.toPx()
                val s = (fraction * 0.95f).coerceIn(0.4f, 1f)
                scaleX = s
                scaleY = s
                alpha = (fraction * 1.3f).coerceIn(0f, 1f)
            }
            .padding(end = if (isBrutal) 3.dp else 0.dp, bottom = if (isBrutal) 3.dp else 0.dp)
            .brutalistHardShadow(enabled = isBrutal, shadowColor = Color.White, offset = 3.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(38.dp)
                .clip(indicatorShape)
                .background(
                    if (tokens.style == AppThemeStyle.EXPRESIVO) Color(0xFF25252C) else Color.Black,
                    indicatorShape
                )
                .border(
                    BorderStroke(
                        width = if (isBrutal) 2.dp else 1.2.dp,
                        color = if (isBrutal) Color.White else tokens.borderStrong
                    ),
                    indicatorShape
                )
        ) {
            if (isRefreshing) {
                CircularProgressIndicator(
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
            } else {
                CircularProgressIndicator(
                    progress = { (fraction * 0.85f).coerceIn(0.08f, 0.92f) },
                    color = Color.White,
                    strokeWidth = 2.dp,
                    modifier = Modifier.size(18.dp)
                )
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

        Spacer(Modifier.height(10.dp))

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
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

                items(
                    items = searchState.tracks,
                    key = { it.videoId }
                ) { track ->
                    Box(modifier = Modifier.padding(horizontal = 10.dp)) {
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
        contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Text(
                text = tokens.formatHeading(strings.navLibrary),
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
                ThemedSectionBadge(text = "${strings.libraryFavoritesTitle} (${favoriteTracks.size})")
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
                    ThemedCard(contentPadding = PaddingValues(16.dp)) {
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
                Box(modifier = Modifier.padding(horizontal = 10.dp)) {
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
                    ThemedCard(contentPadding = PaddingValues(16.dp)) {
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
                    CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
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
                    Column(modifier = Modifier.padding(horizontal = 10.dp)) {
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
            text = tokens.formatHeading(strings.settingsHeader),
            style = MaterialTheme.typography.headlineMedium,
            color = tokens.textPrimary,
        )

        Spacer(Modifier.height(16.dp))

        ThemedCard(contentPadding = PaddingValues(16.dp)) {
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

            Spacer(Modifier.height(16.dp))

            Text(
                text = strings.settingsThemeLabel,
                style = MaterialTheme.typography.titleMedium,
                color = tokens.textPrimary,
            )
            Spacer(Modifier.height(8.dp))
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

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = tokens.borderSubtle)
            Spacer(Modifier.height(12.dp))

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

        Spacer(Modifier.height(14.dp))

        ThemedCard(contentPadding = PaddingValues(16.dp)) {
            ThemedSectionBadge(text = strings.settingsAccountsSection)

            Spacer(Modifier.height(12.dp))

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

        Spacer(Modifier.height(14.dp))

        ThemedCard(contentPadding = PaddingValues(16.dp)) {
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

        ThemedCard(contentPadding = PaddingValues(16.dp)) {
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
            text = "Unheard v0.1.1 · unheard-core v${viewModel.coreVersion}",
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
    onSelectTab: (MainTab) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val density = LocalDensity.current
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

    // Outer background extends down behind Android 14's gesture pill;
    // navigationBarsPadding() is applied EXCLUSIVELY inside the inner container!
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(barSurfaceColor)
    ) {
        HorizontalDivider(
            thickness = if (isBrutal) 2.2.dp else 1.dp,
            color = if (isBrutal) Color.White else tokens.borderSubtle
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 8.dp, vertical = 7.dp)
        ) {
            val slotWidth = maxWidth / items.size
            val indicatorOffsetDp by animateDpAsState(
                targetValue = slotWidth * activeTab.index,
                animationSpec = when (tokens.style) {
                    AppThemeStyle.EXPRESIVO -> spring(dampingRatio = 0.80f, stiffness = 420f)
                    AppThemeStyle.SIMPLE -> tween(220, easing = FastOutSlowInEasing)
                    AppThemeStyle.BRUTALISTA -> tween(150, easing = LinearOutSlowInEasing)
                },
                label = "nav_sliding_indicator_dp"
            )
            val indicatorShape = RoundedCornerShape(if (isBrutal) 0.dp else 999.dp)

            // Smooth GPU-translated active indicator behind tab items
            if (tokens.style != AppThemeStyle.SIMPLE) {
                Box(
                    modifier = Modifier
                        .width(slotWidth)
                        .height(44.dp)
                        .graphicsLayer {
                            translationX = with(density) { indicatorOffsetDp.toPx() }
                        }
                        .padding(horizontal = 4.dp)
                        .clip(indicatorShape)
                        .background(
                            if (isBrutal) Color.White else Color(0xFF2B2B33),
                            indicatorShape
                        )
                        .then(
                            if (isBrutal) {
                                Modifier
                            } else {
                                Modifier.border(
                                    width = 1.dp,
                                    color = Color.White.copy(alpha = 0.09f),
                                    shape = indicatorShape
                                )
                            }
                        )
                )
            } else {
                // Crisp minimal sliding top accent bar in Simple theme
                Box(
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier
                        .width(slotWidth)
                        .height(2.5.dp)
                        .graphicsLayer {
                            translationX = with(density) { indicatorOffsetDp.toPx() }
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .width(28.dp)
                            .fillMaxHeight()
                            .background(Color.White, RoundedCornerShape(99.dp))
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                items.forEach { (tab, label) ->
                    val selected = tab == activeTab
                    val itemInteraction = remember { MutableInteractionSource() }
                    val iconScale by animateFloatAsState(
                        targetValue = when {
                            !selected -> 1f
                            tokens.style == AppThemeStyle.EXPRESIVO -> 1.14f
                            tokens.style == AppThemeStyle.SIMPLE -> 1.08f
                            else -> 1.06f
                        },
                        animationSpec = when (tokens.style) {
                            AppThemeStyle.EXPRESIVO -> spring(dampingRatio = 0.65f, stiffness = 460f)
                            AppThemeStyle.SIMPLE -> tween(200, easing = FastOutSlowInEasing)
                            AppThemeStyle.BRUTALISTA -> tween(130, easing = LinearOutSlowInEasing)
                        },
                        label = "nav_icon_micro_scale"
                    )
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp)
                            .themedInteractivePress(tokens.style, itemInteraction, brutalOffset = 1.dp)
                            .clickable(
                                interactionSource = itemInteraction,
                                indication = null
                            ) { onSelectTab(tab) }
                    ) {
                        Box(
                            modifier = Modifier.graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                            }
                        ) {
                            NavTabGlyph(
                                tab = tab,
                                color = when {
                                    selected && isBrutal -> Color.Black
                                    selected -> Color.White
                                    else -> tokens.textMuted
                                }
                            )
                        }
                        Spacer(Modifier.height(2.dp))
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
