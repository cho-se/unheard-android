package com.chose.unheard.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.core.MediaCollectionItem
import com.chose.unheard.core.SearchFilter
import com.chose.unheard.core.Track
import com.chose.unheard.data.UserPlaylist
import com.chose.unheard.data.UserPreferencesState
import com.chose.unheard.data.bestThumbnailUrl
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.LibraryUiState
import com.chose.unheard.ui.PageContent
import com.chose.unheard.ui.SearchUiState
import com.chose.unheard.ui.UnheardViewModel
import com.chose.unheard.ui.components.AppActions
import com.chose.unheard.ui.components.CollectionCardItem
import com.chose.unheard.ui.components.LocalAppActions
import com.chose.unheard.ui.components.LocalGlassBackdrop
import com.chose.unheard.ui.components.LocalIsAudioPlaying
import com.chose.unheard.ui.components.PlaybackErrorBanner
import com.chose.unheard.ui.components.SearchGlyph
import com.chose.unheard.ui.components.ShaderPalette
import com.chose.unheard.ui.components.SizedArtworkImage
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedCard
import com.chose.unheard.ui.components.ThemedChip
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.components.ThemedTextField
import com.chose.unheard.ui.components.TrackRowItem
import com.chose.unheard.ui.components.YtmLoginWebViewDialog
import com.chose.unheard.ui.components.extractPaletteFromArtworkUrl
import com.chose.unheard.ui.components.focusIn
import com.chose.unheard.ui.components.glassAmbient
import com.chose.unheard.ui.components.glassEdge
import com.chose.unheard.ui.components.glassSource
import com.chose.unheard.ui.components.liquidGlass
import com.chose.unheard.ui.components.rememberGlassBackdrop
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.accented
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.rememberSmoothTokens
import com.chose.unheard.ui.theme.segment
import com.chose.unheard.ui.theme.themedInteractivePress
import kotlin.math.absoluteValue
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Same order as [com.chose.unheard.data.StartTab]. */
private enum class MainTab { HOME, SEARCH, LIBRARY }

/** Height of the floating bars that content scrolls under. Zero in the themes that dock them. */
internal val LocalChromePadding = staticCompositionLocalOf { 0.dp }

private val NavBarHeight = 64.dp
private val GlassGap = 8.dp

private enum class ShellSlot { CONTENT, PLATE, SHEET, BOTTOM }

/**
 * Stacks tab content, player sheet and bottom chrome in one pass. The chrome is measured first so the
 * content ends exactly where it starts, unless [underChrome] lets it run behind floating bars, and it is
 * drawn above the sheet so it can slide away over it. Only the mini player's [plate] stays under the sheet,
 * because the cover has to land on it.
 * Sheet and chrome are only placed while they can be seen, which also keeps them out of touch handling.
 */
@Composable
private fun PlayerShellLayout(
    sheet: PlayerSheetState,
    underChrome: Boolean,
    modifier: Modifier,
    content: @Composable () -> Unit,
    plate: @Composable () -> Unit,
    player: @Composable () -> Unit,
    bottom: @Composable () -> Unit,
) {
    Layout(
        content = {
            Box(Modifier.layoutId(ShellSlot.CONTENT)) { content() }
            Box(Modifier.layoutId(ShellSlot.PLATE)) { plate() }
            Box(Modifier.layoutId(ShellSlot.SHEET)) { player() }
            Column(Modifier.layoutId(ShellSlot.BOTTOM)) { bottom() }
        },
        modifier = modifier.fillMaxSize().background(LocalUnheardTokens.current.background)
    ) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        fun slot(id: ShellSlot) = measurables.first { it.layoutId == id }
        val chrome = slot(ShellSlot.BOTTOM).measure(Constraints(minWidth = w, maxWidth = w, maxHeight = h))
        val body = slot(ShellSlot.CONTENT).measure(Constraints.fixed(w, if (underChrome) h else (h - chrome.height).coerceAtLeast(0)))
        val under = slot(ShellSlot.PLATE).measure(Constraints(minWidth = w, maxWidth = w, maxHeight = h))
        val overlay = slot(ShellSlot.SHEET).measure(Constraints.fixed(w, h))
        // The mini player is the first thing in the chrome, so this is its resting top edge.
        sheet.travelPx = (h - chrome.height).coerceAtLeast(1).toFloat()
        layout(w, h) {
            body.place(0, 0)
            if (!sheet.isFullyOpen) under.place(0, h - chrome.height)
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
    val ui = prefs.ui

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
    val pages by viewModel.pages.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val syncingPlaylists by viewModel.syncingPlaylists.collectAsState()
    val notice by viewModel.notice.collectAsState()
    val lyricsState by viewModel.lyricsState.collectAsState()
    val translationState by viewModel.ai.translation.collectAsState()
    val hasAi = prefs.aiProvider != null
    val translation = remember(viewModel, translationState, hasAi) {
        LyricsTranslation(hasAi, translationState) { lines, language -> viewModel.ai.translate(lines, language) }
    }
    val recentTracks by viewModel.recentTracks.collectAsState()
    val favoriteTracks by viewModel.favoriteTracks.collectAsState()

    val favoriteIds = remember(favoriteTracks) {
        favoriteTracks.mapTo(HashSet()) { it.videoId }
    }

    var activeTab by rememberSaveable { mutableStateOf(MainTab.entries[ui.startTab.ordinal]) }

    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val settingsReveal = remember { Animatable(if (settingsOpen) 1f else 0f) }
    LaunchedEffect(settingsOpen) {
        if (settingsOpen) {
            // The first frames build the whole screen. Started right away, the animation would skip over them.
            repeat(3) { withFrameNanos { } }
            settingsReveal.animateTo(1f, UnheardMotion.emphasized(680))
        } else {
            settingsReveal.animateTo(0f, UnheardMotion.emphasized(460))
        }
    }
    val settingsVisible by remember { derivedStateOf { settingsOpen || settingsReveal.value > 0f } }
    val openSettings: (SettingsPage?) -> Unit = {
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        settingsPage = it
        settingsOpen = true
    }

    val knownTracks = remember(recentTracks, favoriteTracks) { recentTracks + favoriteTracks }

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
        // Retinting the theme recomposes the whole shell, so it waits for the cover to land.
        delay(600L)
        songAccent = extracted?.accent
    }
    val tokens = rememberSmoothTokens(remember(baseTokens, ui, songAccent) { baseTokens.accented(ui, songAccent) })
    val backdrop = rememberGlassBackdrop()
    val updateUi: UpdateUi = remember(viewModel) { { viewModel.updateUi(it) } }
    // Lives here so that coming back to Home does not replay entrances already seen.
    val homeSeen = remember { mutableSetOf<Any>() }
    // Equalizers behind a moving or open player would only make the animation dearer.
    val isContentPlaying = remember(isAudioPlaying, sheet) { { isAudioPlaying() && !sheet.isVisible } }

    LaunchedEffect(Unit) {
        viewModel.loadHomeFeed(force = false)
    }

    LaunchedEffect(activeTab, prefs.ytmConnected) {
        if (activeTab == MainTab.LIBRARY && prefs.ytmConnected) {
            viewModel.loadYoutubeLibrary(force = false)
        }
    }

    BackHandler(enabled = activeTab != MainTab.HOME && pages.isEmpty() && !sheet.isExpanded) { activeTab = MainTab.HOME }
    BackHandler(enabled = pages.isNotEmpty() && !sheet.isExpanded) { viewModel.closePage() }

    val screens = rememberSaveableStateHolder()
    // A page that was closed is still needed while it slides away.
    val pageMemory = remember { mutableMapOf<Int, PageMemory>() }
    pages.forEach { entry -> pageMemory.getOrPut(entry.id) { PageMemory(entry.content) }.content = entry.content }
    LaunchedEffect(pages) {
        delay(1_500L)
        val open = pages.mapTo(HashSet()) { it.id }
        (pageMemory.keys - open).forEach { id ->
            pageMemory.remove(id)
            screens.removeState(id)
        }
    }

    var menuTrack by remember { mutableStateOf<Track?>(null) }
    var trackToAdd by remember { mutableStateOf<Track?>(null) }
    var newPlaylist by remember { mutableStateOf<NewPlaylist?>(null) }
    val actions = remember(viewModel, sheet) {
        AppActions(
            openMenu = { menuTrack = it },
            openArtist = { track ->
                if (sheet.isVisible) sheet.collapse()
                // The cover is a stand-in until the photo arrives.
                viewModel.openArtist(track.artist, track.artistId, track.bestThumbnailUrl(highRes = true))
            },
            addToPlaylist = { trackToAdd = it }
        )
    }

    // Other animations move layers without redrawing them, so the glass is told to follow along.
    LaunchedEffect(backdrop, activeTab, pages, palette) {
        if (backdrop == null) return@LaunchedEffect
        withTimeoutOrNull(900L) {
            while (true) withFrameNanos { backdrop.refresh() }
        }
    }
    val navInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val chromePadding = when {
        !tokens.isGlass -> 0.dp
        currentTrack != null -> navInset + NavBarHeight + MiniPlayerHeight + GlassGap * 2
        else -> navInset + NavBarHeight + GlassGap
    }

    CompositionLocalProvider(
        LocalUnheardTokens provides tokens,
        LocalIsAudioPlaying provides isAudioPlaying,
        LocalGlassBackdrop provides backdrop,
        LocalChromePadding provides chromePadding,
        LocalUpdateUi provides updateUi,
        LocalAppActions provides actions
    ) {
        Box(Modifier.fillMaxSize()) {
            PlayerShellLayout(
                sheet = sheet,
                underChrome = tokens.isGlass,
                // Settings cover everything once open, and a fully hidden layer costs the GPU nothing.
                modifier = Modifier.graphicsLayer {
                    val t = settingsReveal.value
                    alpha = if (t >= 1f) 0f else 1f
                    val s = 1f - 0.05f * t
                    scaleX = s
                    scaleY = s
                }.drawWithContent {
                    drawContent()
                    val t = settingsReveal.value
                    if (t > 0f) drawRect(Color.Black, alpha = 0.55f * t)
                },
                content = {
                    CompositionLocalProvider(LocalIsAudioPlaying provides isContentPlaying) { Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(tokens.background)
                            .glassSource(backdrop)
                            .then(if (tokens.isGlass) Modifier.glassAmbient(tokens, palette) else Modifier)
                            .graphicsLayer {
                                val p = sheet.progress()
                                val s = 1f - 0.06f * p
                                scaleX = s
                                scaleY = s
                                // A fully covered layer is skipped by the GPU.
                                alpha = if (p >= 0.999f) 0f else 1f
                            }
                    ) {
                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                            AnimatedContent(
                                // Tabs are 0 to 2. Page ids are larger and grow, so deeper always means forward.
                                targetState = pages.lastOrNull()?.id ?: activeTab.ordinal,
                                transitionSpec = { UnheardMotion.directional(tokens.style, forward = targetState > initialState) },
                                modifier = Modifier.fillMaxSize(),
                                label = "main_screen"
                            ) { screen ->
                                screens.SaveableStateProvider(screen) {
                                    val memory = pageMemory[screen]
                                    if (memory != null) {
                                        PageScreen(
                                            id = screen,
                                            memory = memory,
                                            viewModel = viewModel,
                                            prefs = prefs,
                                            playlists = playlists,
                                            syncingPlaylists = syncingPlaylists,
                                            activeTrackId = activeTrackId,
                                            favoriteIds = favoriteIds
                                        )
                                    } else Box(Modifier.fillMaxSize().statusBarsPadding()) {
                                        when (MainTab.entries.getOrNull(screen)) {
                                            null -> Unit

                                            MainTab.HOME -> HomeTabContent(
                                                homeState = homeState,
                                                seen = homeSeen,
                                                prefs = prefs,
                                                recentTracks = recentTracks,
                                                activeTrackId = activeTrackId,
                                                favoriteIds = favoriteIds,
                                                onRefresh = { viewModel.loadHomeFeed(force = true) },
                                                onLoadMore = { viewModel.loadMoreHome() },
                                                onOpenSettings = { openSettings(null) },
                                                onOpenAccounts = { openSettings(SettingsPage.ACCOUNTS) },
                                                onPlayTrack = { track, ctx -> viewModel.playSingleTrackWithRadio(track, ctx) },
                                                onOpenCollection = { viewModel.openCollection(it) },
                                                onToggleFavorite = { viewModel.toggleFavorite(it) },
                                            )

                                            MainTab.SEARCH -> SearchTabContent(
                                                searchState = searchState,
                                                activeTrackId = activeTrackId,
                                                favoriteIds = favoriteIds,
                                                onQueryChange = { viewModel.onSearchQueryChange(it) },
                                                onSubmitSearch = { q, f -> viewModel.submitSearch(q, f) },
                                                onOpenSettings = { openSettings(null) },
                                                knownTracks = knownTracks,
                                                onPlayTrack = { track -> viewModel.playSingleTrackWithRadio(track) },
                                                onOpenCollection = { viewModel.openCollection(it) },
                                                onToggleFavorite = { viewModel.toggleFavorite(it) },
                                            )

                                            MainTab.LIBRARY -> LibraryTabContent(
                                                viewModel = viewModel,
                                                prefs = prefs,
                                                libraryState = libraryState,
                                                favoriteTracks = favoriteTracks,
                                                favoriteIds = favoriteIds,
                                                activeTrackId = activeTrackId,
                                                playlists = playlists,
                                                onOpenPlaylist = { viewModel.openPlaylist(it.id) },
                                                onCreatePlaylist = { newPlaylist = NewPlaylist(null) },
                                                onOpenSettings = { openSettings(null) },
                                                onPlayAllFavorites = { shuffle ->
                                                    viewModel.playCollectionTracks(favoriteTracks, shuffle)
                                                },
                                                onPlayTrack = { track, list ->
                                                    viewModel.playSingleTrackWithRadio(track, list)
                                                },
                                                onOpenCollection = { viewModel.openCollection(it) },
                                                onToggleFavorite = { viewModel.toggleFavorite(it) },
                                            )
                                        }
                                    }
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
                                onDismiss = { viewModel.playerController.dismissError() },
                                modifier = Modifier.padding(bottom = chromePadding)
                            )
                        }
                    } }
                },
                plate = { if (currentTrack != null) MiniPlayerPlate(livePlayback, sheet) },
                player = {
                    FullScreenPlayerOverlay(
                        sheet = sheet,
                        shaderEnabled = prefs.shaderEnabled,
                        palette = palette,
                        playback = playback,
                        livePlayback = livePlayback,
                        lyricsState = lyricsState,
                        translation = translation,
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
                        onReloadLyrics = { viewModel.reloadLyrics() },
                    )
                },
                bottom = {
                    if (currentTrack != null) {
                        PersistentMiniPlayerBar(
                            playback = playback,
                            sheet = sheet,
                            isFavorite = currentTrack.videoId in favoriteIds,
                            onTogglePlayPause = { viewModel.playerController.togglePlayPause() },
                            onSkipNext = { viewModel.playerController.skipNext() },
                            onToggleFavorite = { viewModel.toggleFavorite(it) }
                        )
                        if (tokens.isExpressive) Spacer(Modifier.height(GlassGap))
                    }
                    ThemedBottomNavBar(
                        activeTab = activeTab,
                        sheetProgress = sheet.progress,
                        onSelectTab = { tab ->
                            if (tab != activeTab) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            viewModel.closeAllPages()
                            activeTab = tab
                        }
                    )
                }
            )

            if (settingsVisible) {
                SettingsScreen(
                    viewModel = viewModel,
                    prefs = prefs,
                    palette = palette,
                    reveal = { settingsReveal.value },
                    open = settingsOpen,
                    page = settingsPage,
                    onOpenPage = { settingsPage = it },
                    onClose = { settingsOpen = false },
                    onRestartOnboarding = onRestartOnboarding
                )
            }

            val chromeHeight = navInset + NavBarHeight + if (currentTrack != null) MiniPlayerHeight + GlassGap else 0.dp
            NoticePill(notice, Modifier.align(Alignment.BottomCenter).padding(bottom = chromeHeight + 16.dp))
        }

        menuTrack?.let { track ->
            TrackMenuSheet(
                track = track,
                isFavorite = track.videoId in favoriteIds,
                onDismiss = { menuTrack = null },
                onToggleFavorite = { viewModel.toggleFavorite(track) },
                onPlayNext = { viewModel.playNext(track) },
                onRadio = { viewModel.playSingleTrackWithRadio(track) },
                onAddToPlaylist = { trackToAdd = track },
                onOpenArtist = { actions.openArtist(track) },
                onOpenAlbum = track.albumId?.let { id ->
                    {
                        if (sheet.isVisible) sheet.collapse()
                        viewModel.openAlbum(track.album ?: track.title, id)
                    }
                }
            )
        }
        trackToAdd?.let { track ->
            AddToPlaylistSheet(
                track = track,
                playlists = playlists,
                onDismiss = { trackToAdd = null },
                onAdd = { viewModel.addToPlaylist(it, track) },
                onCreate = { newPlaylist = NewPlaylist(track) }
            )
        }
        newPlaylist?.let { request ->
            PlaylistDialog(
                title = newPlaylistLabel(),
                initialName = "",
                confirm = tr("Crear", "Create", "Criar", "Buat", "Создать"),
                ytmConnected = prefs.ytmConnected,
                onDismiss = { newPlaylist = null }
            ) { name, linked ->
                viewModel.createPlaylist(name, linked, first = request.first, open = request.first == null)
            }
        }
    }
}

/** [first] is the song that started it, `null` when it is created from the library. */
private class NewPlaylist(val first: Track?)

/** Last state of an open page, and which parts of it have already played their entrance. */
private class PageMemory(content: PageContent) {
    var content by mutableStateOf(content)
    val seen = mutableSetOf<Any>()
}

@Composable
private fun PageScreen(
    id: Int,
    memory: PageMemory,
    viewModel: UnheardViewModel,
    prefs: UserPreferencesState,
    playlists: List<UserPlaylist>,
    syncingPlaylists: Set<String>,
    activeTrackId: String?,
    favoriteIds: Set<String>,
) {
    val onBack = { viewModel.closePage() }
    val onRetry = { viewModel.loadPage(id) }
    val onPlayTrack = { track: Track, list: List<Track> -> viewModel.playSingleTrackWithRadio(track, list) }
    val onToggleFavorite = { track: Track -> viewModel.toggleFavorite(track) }
    val inset = if (memory.content is PageContent.Artist) Modifier else Modifier.statusBarsPadding()
    Box(inset.fillMaxSize()) {
        when (val content = memory.content) {
            // Its photo goes under the status bar, so it places its own insets.
            is PageContent.Artist -> ArtistScreen(
                ArtistScene(
                    content = content,
                    seen = memory.seen,
                    activeTrackId = activeTrackId,
                    favoriteIds = favoriteIds,
                    onBack = onBack,
                    onRetry = onRetry,
                    onPlay = { shuffle -> content.page?.let { viewModel.playArtist(it, shuffle) } },
                    onPlayTrack = onPlayTrack,
                    onToggleFavorite = onToggleFavorite,
                    onOpen = { viewModel.openCollection(it) },
                    onOpenShelf = { title, browseId, params -> viewModel.openShelf(title, browseId, params) }
                )
            )

            is PageContent.Collection -> CollectionPage(
                content = content,
                seen = memory.seen,
                activeTrackId = activeTrackId,
                favoriteIds = favoriteIds,
                onBack = onBack,
                onRetry = onRetry,
                onPlayAll = { list, shuffle -> viewModel.playCollectionTracks(list, shuffle) },
                onPlayTrack = onPlayTrack,
                onToggleFavorite = onToggleFavorite,
                onOpenCollection = { viewModel.openCollection(it) },
                onSaveCopy = { viewModel.saveCopy(it) }
            )

            is PageContent.Shelf -> ShelfPage(
                content = content,
                seen = memory.seen,
                activeTrackId = activeTrackId,
                favoriteIds = favoriteIds,
                onBack = onBack,
                onRetry = onRetry,
                onOpen = { viewModel.openCollection(it) },
                onPlayTrack = onPlayTrack,
                onToggleFavorite = onToggleFavorite
            )

            is PageContent.Playlist -> {
                // A deleted playlist stays on screen while its page slides away.
                val last = remember { arrayOfNulls<UserPlaylist>(1) }
                playlists.firstOrNull { it.id == content.playlistId }?.let { last[0] = it }
                last[0]?.let { playlist ->
                    PlaylistPage(
                        playlist = playlist,
                        isSyncing = playlist.id in syncingPlaylists,
                        ytmConnected = prefs.ytmConnected,
                        seen = memory.seen,
                        activeTrackId = activeTrackId,
                        favoriteIds = favoriteIds,
                        onBack = onBack,
                        onPlayAll = { shuffle -> viewModel.playCollectionTracks(playlist.tracks, shuffle) },
                        onPlayTrack = { track -> viewModel.playSingleTrackWithRadio(track, playlist.tracks) },
                        onToggleFavorite = onToggleFavorite,
                        onRemove = { viewModel.removeFromPlaylist(playlist, it) },
                        onRename = { viewModel.renamePlaylist(playlist, it) },
                        onSetLinked = { viewModel.setPlaylistLinked(playlist, it) },
                        onSync = { viewModel.syncPlaylist(playlist) },
                        onDelete = { alsoRemote -> viewModel.deletePlaylist(playlist, alsoRemote) }
                    )
                }
            }
        }
    }
}

/** Says what has just happened, over everything else, and leaves on its own. */
@Composable
private fun NoticePill(text: String?, modifier: Modifier) {
    val tokens = LocalUnheardTokens.current
    AnimatedContent(
        targetState = text,
        transitionSpec = {
            (fadeIn(UnheardMotion.fade()) + scaleIn(UnheardMotion.expand(tokens.style), initialScale = 0.8f) +
                slideInVertically(UnheardMotion.expand(tokens.style, IntOffset.VisibilityThreshold)) { it / 2 }) togetherWith
                (fadeOut(UnheardMotion.fade(160)) + scaleOut(UnheardMotion.fade(160), targetScale = 0.92f)) using null
        },
        contentAlignment = Alignment.Center,
        modifier = modifier.padding(horizontal = 24.dp),
        label = "notice"
    ) { shown ->
        if (shown != null) Text(
            text = shown,
            style = MaterialTheme.typography.labelLarge,
            color = tokens.onPrimaryFill,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .semantics { liveRegion = LiveRegionMode.Polite }
                .background(tokens.primaryFill, RoundedCornerShape(if (tokens.isExpressive) 24.dp else 10.dp))
                .padding(horizontal = 20.dp, vertical = 13.dp)
        )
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
    onOpenSettings: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onOpenCollection: (MediaCollectionItem) -> Unit,
    onToggleFavorite: (Track) -> Unit,
    /** Songs the user has played or liked, newest first. Their artists fill the screen before a search. */
    knownTracks: List<Track>,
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 16.dp, end = 8.dp)
        ) {
            ThemedTextField(
                modifier = Modifier.weight(1f),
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
            SettingsCornerButton(onClick = onOpenSettings)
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
        } else if (!searchState.hasSearchedOnce && knownTracks.isNotEmpty()) {
            KnownArtists(knownTracks)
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
                contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp + LocalChromePadding.current),
                modifier = Modifier.fillMaxSize()
            ) {
                if (searchState.collections.isNotEmpty()) {
                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            itemsIndexed(
                                items = searchState.collections,
                                key = { index, it -> "${it.browseId}_$index" }
                            ) { _, col ->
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
                    key = { index, track -> "${track.videoId}_$index" }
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

/** The user's own artists, as a wall of faces to start from. */
@Composable
private fun KnownArtists(tracks: List<Track>) {
    val tokens = LocalUnheardTokens.current
    val actions = LocalAppActions.current
    val artists = remember(tracks) {
        tracks.filter { it.artist.isNotBlank() }.distinctBy { it.artistId ?: it.artist }.take(18)
    }
    val seen = rememberSaveable { mutableStateOf(false) }
    val entrances = remember { if (seen.value) artists.mapTo(mutableSetOf<Any>()) { it.videoId } else mutableSetOf() }
    LaunchedEffect(Unit) { seen.value = true }
    val shape = if (tokens.isExpressive) CircleShape else RoundedCornerShape(tokens.thumbRadius)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(104.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp + LocalChromePadding.current),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
            ThemedSectionBadge(tr("Tus artistas", "Your artists", "Seus artistas", "Artis kamu", "Ваши исполнители"))
        }
        gridItemsIndexed(artists, key = { _, track -> track.videoId }) { index, track ->
            val interaction = remember { MutableInteractionSource() }
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .focusIn(track.videoId, entrances, order = index.coerceAtMost(8))
                    .themedInteractivePress(tokens.style, interaction)
                    .clickable(interaction, indication = null, role = Role.Button) { actions.openArtist(track) }
            ) {
                SizedArtworkImage(
                    url = track.bestThumbnailUrl(highRes = true),
                    targetSize = 120.dp,
                    contentDescription = null,
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(shape).background(tokens.secondaryFill).glassEdge(shape)
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodyMedium,
                    color = tokens.textPrimary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
    playlists: List<UserPlaylist>,
    onOpenPlaylist: (UserPlaylist) -> Unit,
    onCreatePlaylist: () -> Unit,
    onOpenSettings: () -> Unit,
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
        contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp + LocalChromePadding.current),
        modifier = Modifier.fillMaxSize()
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(start = 16.dp, end = 8.dp)
            ) {
                Text(
                    text = strings.navLibrary,
                    style = MaterialTheme.typography.headlineMedium,
                    color = tokens.textPrimary,
                    modifier = Modifier.weight(1f)
                )
                SettingsCornerButton(onClick = onOpenSettings)
            }
            Spacer(Modifier.height(14.dp))
        }

        item(key = "playlists") {
            PlaylistShelf(playlists = playlists, onOpen = onOpenPlaylist, onCreate = onCreatePlaylist)
            Spacer(Modifier.height(26.dp))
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
            // Linked playlists are already listed above.
            val linkedIds = playlists.filter { it.linked }.mapNotNullTo(HashSet()) { list -> list.ytmId?.let { "VL$it" } }
            val validLibSections = libraryState.ytmSections
                .map { sec -> sec.copy(collections = sec.collections.filter { it.browseId !in linkedIds }) }
                .filter { it.tracks.isNotEmpty() || it.collections.isNotEmpty() }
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
    val labels = listOf(strings.navHome, strings.navSearch, strings.navLibrary)
    val showLabels = LocalUiSettings.current.navLabels

    val position = animateFloatAsState(
        targetValue = activeTab.ordinal.toFloat(),
        animationSpec = UnheardMotion.expand(tokens.style),
        label = "nav_indicator"
    )

    // The background extends behind Android 14's gesture pill: navigationBarsPadding() is applied
    // only to the inner row. The whole bar follows the sheet 1:1 and leaves through the bottom edge.
    val leaving = Modifier
        .fillMaxWidth()
        .graphicsLayer { translationY = sheetProgress() * size.height }
    Column(
        modifier = if (tokens.isGlass) {
            leaving
                .navigationBarsPadding()
                .padding(horizontal = miniPlayerMargin(tokens.style))
                .padding(bottom = GlassGap)
                .liquidGlass(NavBarHeight / 2) { segment(sheetProgress(), 0f, 0.10f) }
                .padding(horizontal = 8.dp)
        } else {
            leaving
                .background(tokens.navSurface)
                .navigationBarsPadding()
                .padding(horizontal = 8.dp)
        }
    ) {
        Box(modifier = Modifier.height(NavBarHeight)) {
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxWidth(1f / labels.size)
                    .graphicsLayer {
                        translationX = position.value * size.width
                        if (tokens.isGlass) {
                            // A drop on the move: stretched half way between two tabs, whole again on arrival.
                            val stretch = (position.value - position.value.roundToInt()).absoluteValue * 2f
                            scaleX = 1f + 0.26f * stretch
                            scaleY = 1f - 0.16f * stretch
                        }
                    }
            ) {
                Box(
                    modifier = if (tokens.isGlass) {
                        Modifier
                            .padding(vertical = 6.dp)
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = 0.16f), CircleShape)
                            .glassEdge(CircleShape)
                    } else if (tokens.isExpressive) {
                        Modifier
                            .padding(top = if (showLabels) 8.dp else 16.dp)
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
                            .height(NavBarHeight)
                            .themedInteractivePress(tokens.style, interaction)
                            .selectable(
                                selected = selected,
                                interactionSource = interaction,
                                indication = null,
                                role = Role.Tab
                            ) { onSelectTab(tab) }
                            .padding(top = if (showLabels) 8.dp else 16.dp)
                            .semantics { if (!showLabels) contentDescription = labels[tab.ordinal] }
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .height(32.dp)
                                .graphicsLayer {
                                    val s = lerpFloat(1f, if (tokens.isExpressive) 1.14f else 1.06f, lift.value)
                                    scaleX = s
                                    scaleY = s
                                }
                        ) {
                            NavTabGlyph(
                                tab = tab,
                                color = if (selected) tokens.primaryFill else tokens.textMuted
                            )
                        }
                        if (showLabels) Text(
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
        }
    }
}
