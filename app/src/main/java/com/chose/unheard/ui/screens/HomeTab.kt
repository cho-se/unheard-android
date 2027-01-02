package com.chose.unheard.ui.screens

import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chose.unheard.R
import com.chose.unheard.core.MediaCollectionItem
import com.chose.unheard.core.Track
import com.chose.unheard.data.HomeDensity
import com.chose.unheard.data.RecentsStyle
import com.chose.unheard.data.UserPreferencesState
import com.chose.unheard.i18n.LocalStrings
import com.chose.unheard.i18n.tr
import com.chose.unheard.ui.HomeUiState
import com.chose.unheard.ui.components.CollectionCardItem
import com.chose.unheard.ui.components.EqualizerGlyph
import com.chose.unheard.ui.components.HomeSkeletonLoader
import com.chose.unheard.ui.components.RecentTrackCard
import com.chose.unheard.ui.components.ThemedActionPillButton
import com.chose.unheard.ui.components.ThemedSectionBadge
import com.chose.unheard.ui.components.TrackRowItem
import com.chose.unheard.ui.components.focusIn
import com.chose.unheard.ui.components.themedSurface
import com.chose.unheard.ui.theme.LocalUiSettings
import com.chose.unheard.ui.theme.LocalUnheardTokens
import com.chose.unheard.ui.theme.UnheardMotion
import com.chose.unheard.ui.theme.lerpFloat
import com.chose.unheard.ui.theme.rememberFrameClock
import com.chose.unheard.ui.theme.segment
import com.chose.unheard.ui.theme.themedInteractivePress
import kotlinx.coroutines.flow.first

private val PullDrop: Dp = 104.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeTabContent(
    homeState: HomeUiState,
    seen: MutableSet<Any>,
    prefs: UserPreferencesState,
    recentTracks: List<Track>,
    activeTrackId: String?,
    favoriteIds: Set<String>,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAccounts: () -> Unit,
    onPlayTrack: (Track, List<Track>) -> Unit,
    onOpenCollection: (MediaCollectionItem) -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    val tokens = LocalUnheardTokens.current
    val strings = LocalStrings.current
    val ui = LocalUiSettings.current
    val pullState = rememberPullToRefreshState()
    val listState = rememberLazyListState()
    val placement = UnheardMotion.expand(tokens.style, IntOffset.VisibilityThreshold)

    // Strict empty-shelf filtering so orphan titles or blank gaps NEVER appear
    val nonEmptySections = remember(homeState.sections) {
        homeState.sections.filter { it.tracks.isNotEmpty() || it.collections.isNotEmpty() }
    }
    val isPullRefreshing = homeState.isLoading && nonEmptySections.isNotEmpty()

    // While a reload runs the old shelves step back, so the new ones read as a fresh page.
    val reloading = animateFloatAsState(
        targetValue = if (isPullRefreshing) 1f else 0f,
        animationSpec = UnheardMotion.fade(360),
        label = "home_reloading"
    )

    val loadMore by rememberUpdatedState(onLoadMore)
    val canLoadMore = nonEmptySections.isNotEmpty() && !homeState.isLoading && !homeState.isLoadingMore &&
        !homeState.loadMoreFailed && !homeState.endReached
    LaunchedEffect(listState, canLoadMore, homeState.sections.size) {
        if (!canLoadMore) return@LaunchedEffect
        // Three shelves ahead of the end, so the next ones are usually there before the user arrives.
        snapshotFlow {
            val info = listState.layoutInfo
            (info.visibleItemsInfo.lastOrNull()?.index ?: -1) >= info.totalItemsCount - 4
        }.first { it }
        loadMore()
    }

    PullToRefreshBox(
        isRefreshing = isPullRefreshing,
        onRefresh = onRefresh,
        state = pullState,
        indicator = {
            VinylRefreshIndicator(
                pullState = pullState,
                isRefreshing = isPullRefreshing,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        },
        modifier = Modifier.fillMaxSize()
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = 6.dp, bottom = 20.dp + LocalChromePadding.current),
            verticalArrangement = Arrangement.spacedBy(
                when (ui.density) {
                    HomeDensity.COMPACT -> 18.dp
                    HomeDensity.NORMAL -> if (tokens.isExpressive) 30.dp else 26.dp
                    HomeDensity.AIRY -> 42.dp
                }
            ),
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    // The page makes room for the record instead of being covered by it.
                    translationY = pullState.distanceFraction.coerceIn(0f, 1.5f) * PullDrop.toPx()
                }
        ) {
            item(key = "home_compact_header") {
                HomeHeader(
                    prefs = prefs,
                    onOpenSettings = onOpenSettings,
                    onOpenAccounts = onOpenAccounts,
                    modifier = Modifier.graphicsLayer {
                        // The header sinks and dissolves instead of being cut by the top edge.
                        val gone = if (listState.firstVisibleItemIndex > 0) {
                            1f
                        } else {
                            segment(listState.firstVisibleItemScrollOffset.toFloat(), 0f, size.height)
                        }
                        alpha = 1f - gone
                        translationY = gone * size.height * 0.45f
                    }
                )
            }

            if (ui.showRecents && recentTracks.isNotEmpty()) {
                item(key = "home_recently_played") {
                    RecentlyPlayedShelf(
                        title = strings.homeRecentlyPlayed,
                        tracks = recentTracks.take(if (ui.recentsStyle == RecentsStyle.LIST) 5 else 12),
                        seen = seen,
                        activeTrackId = activeTrackId,
                        favoriteIds = favoriteIds,
                        onPlayTrack = { track -> onPlayTrack(track, recentTracks) },
                        onToggleFavorite = onToggleFavorite,
                        modifier = Modifier.animateItem(fadeInSpec = null, placementSpec = placement)
                    )
                }
            }

            if (homeState.isLoading && nonEmptySections.isEmpty()) {
                item(key = "home_skeleton") {
                    HomeSkeletonLoader(Modifier.animateItem(placementSpec = placement))
                }
            } else if (homeState.hasError && nonEmptySections.isEmpty()) {
                item(key = "home_offline_retry") { RetryRow(strings.homeOfflineRetry, onRefresh) }
            }

            itemsIndexed(
                items = nonEmptySections,
                // The revision makes every reload bring new items, which then play their entrance.
                key = { index, sec -> "shelf_${homeState.revision}_${sec.title}_$index" },
                contentType = { _, sec -> if (sec.tracks.isNotEmpty()) 1 else 2 }
            ) { index, section ->
                val headerLabel = section.title.ifBlank {
                    if (index == 0) strings.homeQuickPicks else "YouTube Music"
                }
                val shelfKey = "shelf_${homeState.revision}_${section.title}_$index"
                Column(
                    modifier = Modifier
                        .animateItem(fadeInSpec = null, placementSpec = placement)
                        .fillMaxWidth()
                        .graphicsLayer {
                            val t = reloading.value
                            alpha = 1f - 0.62f * t
                            val s = 1f - 0.03f * t
                            scaleX = s
                            scaleY = s
                        }
                        .focusIn(shelfKey, seen, order = index.coerceAtMost(3))
                ) {
                    if (section.tracks.isNotEmpty()) {
                        QuickPicksHorizontalShelf(
                            title = headerLabel,
                            tracks = section.tracks.take(ui.rowsPerColumn * 4),
                            rows = ui.rowsPerColumn,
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
                                key = { position, it -> "${it.browseId}_${it.title}_$position" }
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

            if (nonEmptySections.isNotEmpty()) {
                item(key = "home_footer") {
                    when {
                        homeState.loadMoreFailed -> RetryRow(strings.homeOfflineRetry, onLoadMore)
                        homeState.endReached -> Text(
                            text = tr(
                                "Llegaste al final. Desliza hacia abajo desde arriba para renovar el inicio.",
                                "You reached the end. Pull down from the top to refresh Home.",
                                "Você chegou ao fim. Puxe para baixo no topo para renovar o início.",
                                "Sudah sampai akhir. Tarik dari atas untuk memperbarui beranda.",
                                "Это конец. Потяните вниз в начале ленты, чтобы обновить её."
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.textMuted,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                        )
                        else -> Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(64.dp)
                        ) {
                            if (homeState.isLoadingMore) {
                                EqualizerGlyph(color = tokens.primaryFill, size = 28.dp, playing = AlwaysPlaying)
                            }
                        }
                    }
                }
            }
        }
    }
}

private val AlwaysPlaying: () -> Boolean = { true }

@Composable
private fun RetryRow(text: String, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 20.dp)
    ) {
        ThemedActionPillButton(text = text, showArrowUpRight = false, onClick = onClick)
    }
}

@Composable
private fun HomeHeader(
    prefs: UserPreferencesState,
    onOpenSettings: () -> Unit,
    onOpenAccounts: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 4.dp)
    ) {
        Image(
            painter = painterResource(
                if (tokens.isExpressive) R.drawable.ic_unheard_material else R.drawable.ic_unheard_guitar
            ),
            contentDescription = null,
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
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )

        val profileLabel = when {
            prefs.unheardUsername.isNotBlank() -> "@${prefs.unheardUsername}"
            prefs.ytmConnected -> "YT Music"
            else -> null
        }
        if (profileLabel != null) {
            val interaction = remember { MutableInteractionSource() }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .height(40.dp)
                    .themedInteractivePress(tokens.style, interaction)
                    .clickable(
                        interactionSource = interaction,
                        indication = null,
                        role = Role.Button,
                        onClick = onOpenAccounts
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
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        SettingsCornerButton(onClick = onOpenSettings)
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
        if (LocalUiSettings.current.recentsStyle == RecentsStyle.LIST) {
            Column(
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(horizontal = 12.dp)
            ) {
                tracks.forEachIndexed { index, track ->
                    TrackRowItem(
                        track = track,
                        isActiveTrack = track.videoId == activeTrackId,
                        isFavorite = track.videoId in favoriteIds,
                        onPlayClick = { onPlayTrack(track) },
                        onToggleFavorite = { onToggleFavorite(track) },
                        index = index,
                        count = tracks.size,
                        modifier = Modifier.focusIn("recent/${track.videoId}", seen, order = index.coerceAtMost(3))
                    )
                }
            }
        } else LazyRow(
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

/** Horizontal carousel of stacked song columns. */
@Composable
private fun QuickPicksHorizontalShelf(
    title: String,
    tracks: List<Track>,
    rows: Int,
    shelfKey: String,
    seen: MutableSet<Any>,
    activeTrackId: String?,
    favoriteIds: Set<String>,
    onPlayTrack: (Track) -> Unit,
    onToggleFavorite: (Track) -> Unit,
) {
    val columns = remember(tracks, rows) { tracks.chunked(rows) }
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

/**
 * A record that rolls in with the pull while the tone arm swings onto it. During the reload it spins
 * and sends out sound waves, and when the new page is in it rolls back out.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VinylRefreshIndicator(
    pullState: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUnheardTokens.current
    val clock = rememberFrameClock { isRefreshing }
    val playing = animateFloatAsState(
        targetValue = if (isRefreshing) 1f else 0f,
        animationSpec = UnheardMotion.expand(tokens.style),
        label = "vinyl_arm"
    )
    val disc = Color(0xFF17171A)
    val groove = Color.White.copy(alpha = 0.13f)
    val accent = tokens.primaryFill
    val hole = tokens.background

    Canvas(
        modifier = modifier
            .size(PullDrop)
            .graphicsLayer {
                val f = pullState.distanceFraction.coerceIn(0f, 1.5f)
                alpha = segment(f, 0.08f, 0.5f)
                translationY = (f.coerceAtMost(1f) - 1f) * size.height * 0.7f
                val s = lerpFloat(0.55f, 1f, f.coerceAtMost(1f)) + (f - 1f).coerceAtLeast(0f) * 0.16f
                scaleX = s
                scaleY = s
            }
    ) {
        val f = pullState.distanceFraction
        if (f <= 0f) return@Canvas
        val r = 27.dp.toPx()
        val t = clock.floatValue

        if (playing.value > 0.01f) {
            for (i in 0 until 3) {
                val wave = (t * 0.7f + i / 3f) % 1f
                drawCircle(
                    color = accent.copy(alpha = (1f - wave) * 0.45f * playing.value.coerceIn(0f, 1f)),
                    radius = r * lerpFloat(1f, 1.8f, wave),
                    style = Stroke(1.6.dp.toPx())
                )
            }
        }

        drawCircle(disc, r)
        drawCircle(groove, r - 1.dp.toPx(), style = Stroke(1.dp.toPx()))
        for (i in 1..3) drawCircle(groove, r * (0.90f - i * 0.13f), style = Stroke(0.7.dp.toPx()))
        // The finger winds it up first and the clock takes over from there.
        rotate(f * 200f + t * 200f) {
            val shine = Size(r * 1.66f, r * 1.66f)
            val at = center - Offset(shine.width / 2f, shine.height / 2f)
            val arc = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
            drawArc(Color.White.copy(alpha = 0.16f), 20f, 38f, false, at, shine, style = arc)
            drawArc(Color.White.copy(alpha = 0.16f), 200f, 38f, false, at, shine, style = arc)
            drawCircle(accent, r * 0.40f)
            drawLine(
                tokens.onPrimaryFill,
                center + Offset(r * 0.18f, 0f),
                center + Offset(r * 0.29f, 0f),
                2.dp.toPx(),
                StrokeCap.Round
            )
        }
        drawCircle(hole, r * 0.09f)

        val base = center + Offset(r * 1.22f, -r * 0.98f)
        val reach = lerpFloat(-26f, 14f, maxOf(playing.value, segment(f, 0.3f, 1f) * 0.55f))
        rotate(reach, base) {
            val tip = base + Offset(-r * 0.24f, r * 1.28f)
            drawLine(tokens.textSecondary, base, tip, 2.4.dp.toPx(), StrokeCap.Round)
            drawLine(accent, tip, tip + Offset(-r * 0.14f, r * 0.14f), 4.5.dp.toPx(), StrokeCap.Round)
        }
        drawCircle(tokens.textSecondary, 4.dp.toPx(), base)
    }
}
