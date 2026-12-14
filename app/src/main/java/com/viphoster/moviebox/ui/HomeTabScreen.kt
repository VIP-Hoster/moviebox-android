package com.viphoster.moviebox.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import kotlinx.coroutines.delay
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.viphoster.moviebox.data.EpisodeProgressStore
import com.viphoster.moviebox.data.MediaItem

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CuratedHomeScreen(
    catalog: List<MediaItem>,
    isAdmin: Boolean,
    loading: Boolean,
    planIds: List<String>,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onSelectTab: (MbTab) -> Unit,
    onSelectMedia: (MediaItem) -> Unit,
    onPlayMedia: (MediaItem, String, String) -> Unit,
    onTogglePlan: (String) -> Unit
) {
    val ctx = LocalContext.current
    val visible = remember(catalog, isAdmin) {
        catalog.filter { isAdmin || (it.public != false && it.isAdult != true) }
    }

    val featuredList = remember(visible) {
        val withPoster = visible.filter { !it.displayPoster().isNullOrBlank() }
            .sortedByDescending { it.displayRating() }
        val shows = withPoster.filter { !it.episodes.isNullOrEmpty() || it.type.equals("series", true) || it.type.equals("anime", true) }.take(3)
        val movies = withPoster.filter { it.episodes.isNullOrEmpty() && it.type.equals("movie", true) }.take(3)
        val mixed = mutableListOf<MediaItem>()
        val maxLen = maxOf(shows.size, movies.size)
        for (i in 0 until maxLen) {
            if (i < shows.size) mixed.add(shows[i])
            if (i < movies.size) mixed.add(movies[i])
        }
        (mixed.ifEmpty { withPoster.take(6) }).distinctBy { it.id }.take(6)
    }

    val continueItems = remember(visible) {
        val progressMap = EpisodeProgressStore.getAll(ctx)
        val byMedia = progressMap.values
            .filter { !it.watched && it.positionSeconds > 15L }
            .groupBy { it.mediaId }
        visible.mapNotNull { item ->
            val latest = byMedia[item.id]?.maxByOrNull { it.updatedAt } ?: return@mapNotNull null
            val epObj = item.episodes?.firstOrNull { it.id == latest.episodeId }
            val epNum = epObj?.episode ?: 1
            val remMin = ((latest.durationSeconds - latest.positionSeconds).coerceAtLeast(60L) / 60L).toInt()
            val label = if (!item.episodes.isNullOrEmpty()) "Ep $epNum · $remMin min left" else "$remMin min left"
            Triple(item, latest.progressFraction.coerceIn(0.08f, 0.95f), label)
        }.take(10)
    }

    val trending = remember(visible) {
        visible.sortedByDescending { it.displayRating() }.take(15)
    }

    val pullState = rememberPullToRefreshState()
    if (pullState.isRefreshing) LaunchedEffect(true) { onRefresh(); pullState.endRefresh() }

    Box(Modifier.fillMaxSize().background(MbBg).statusBarsPadding().nestedScroll(pullState.nestedScrollConnection)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = MbText, fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold, fontSize = 26.sp)) {
                                append("MovieBox ")
                            }
                            withStyle(SpanStyle(color = MbLightAccent, fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 22.sp)) {
                                append("Cloud")
                            }
                        }
                    )
                    Box(
                        modifier = Modifier.size(44.dp).clip(CircleShape).background(MbSurface)
                            .border(1.dp, MbBorder, CircleShape).clickable { onOpenSearch() },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Search, "Search", tint = MbText, modifier = Modifier.size(20.dp))
                    }
                }
            }

            item {
                if (loading && featuredList.isEmpty()) {
                    Box(Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(270.dp).clip(RoundedCornerShape(20.dp)).background(MbSurface))
                } else if (featuredList.isNotEmpty()) {
                    val pagerState = rememberPagerState(pageCount = { featuredList.size })
                    LaunchedEffect(featuredList.size, pagerState.isScrollInProgress) {
                        if (featuredList.size > 1 && !pagerState.isScrollInProgress) {
                            while (true) {
                                delay(5000L)
                                if (!pagerState.isScrollInProgress) {
                                    val next = (pagerState.currentPage + 1) % featuredList.size
                                    pagerState.animateScrollToPage(next)
                                }
                            }
                        }
                    }
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalPager(
                            state = pagerState,
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            pageSpacing = 12.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) { page ->
                            val item = featuredList[page]
                            val inList = planIds.contains(item.id)
                            val firstEp = item.episodes?.firstOrNull()
                            val playId = firstEp?.id ?: item.fileId ?: item.id
                            val playLabel = if (firstEp != null) "${item.displayTitle()} - Episode ${firstEp.episode ?: 1}" else item.displayTitle()
                            val typeLabel = when {
                                item.type.equals("movie", true) -> "Movie"
                                item.type.equals("anime", true) -> "Anime"
                                else -> "Series"
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(270.dp)
                                    .clip(RoundedCornerShape(20.dp))
                                    .background(MbSurface)
                                    .border(1.dp, MbBorder, RoundedCornerShape(20.dp))
                                    .clickable { onSelectMedia(item) }
                            ) {
                                AsyncImage(
                                    model = ImageRequest.Builder(ctx).data(item.displayPoster()).crossfade(300).build(),
                                    contentDescription = item.displayTitle(),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Box(
                                    modifier = Modifier.fillMaxSize().background(
                                        Brush.verticalGradient(
                                            0.0f to MbBg.copy(alpha = 0.15f),
                                            0.45f to MbBg.copy(alpha = 0.55f),
                                            1.0f to MbBg.copy(alpha = 0.96f)
                                        )
                                    )
                                )
                                Column(modifier = Modifier.align(Alignment.BottomStart).padding(16.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(MbAccent)
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            "FEATURED • ${typeLabel.uppercase()}",
                                            fontFamily = MbFont,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 10.sp,
                                            color = Color.White,
                                            letterSpacing = 0.8.sp
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = item.displayTitle(),
                                        fontFamily = MbFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 26.sp,
                                        color = MbText,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            "${item.year ?: ""} • $typeLabel",
                                            fontFamily = MbFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = MbMuted
                                        )
                                        if (item.displayRating() > 0.0) {
                                            Text(
                                                " • ★ ${"%.1f".format(item.displayRating())}",
                                                fontFamily = MbFont,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp,
                                                color = MbStar
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(12.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Button(
                                            onClick = { onPlayMedia(item, playId, playLabel) },
                                            colors = ButtonDefaults.buttonColors(containerColor = MbAccent, contentColor = Color.White),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.defaultMinSize(minWidth = 112.dp, minHeight = 44.dp)
                                        ) {
                                            Icon(Icons.Filled.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Play", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                                        }
                                        OutlinedButton(
                                            onClick = { onTogglePlan(item.id) },
                                            border = BorderStroke(1.dp, MbText.copy(alpha = 0.45f)),
                                            colors = ButtonDefaults.outlinedButtonColors(containerColor = MbBg.copy(alpha = 0.45f), contentColor = MbText),
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier.defaultMinSize(minWidth = 116.dp, minHeight = 44.dp)
                                        ) {
                                            Text(if (inList) "✓ My List" else "+ My List", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MbText)
                                        }
                                    }
                                }
                            }
                        }
                        if (featuredList.size > 1) {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                repeat(featuredList.size) { idx ->
                                    val active = pagerState.currentPage == idx
                                    Box(
                                        modifier = Modifier
                                            .height(6.dp)
                                            .width(if (active) 20.dp else 6.dp)
                                            .clip(CircleShape)
                                            .background(if (active) MbAccent else MbMuted.copy(alpha = 0.4f))
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (continueItems.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Continue Watching", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MbText)
                        Text("See all", fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MbLightAccent, modifier = Modifier.clickable { onSelectTab(MbTab.Library) })
                    }
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(continueItems, key = { it.first.id }) { (item, prog, subLabel) ->
                            Column(modifier = Modifier.width(160.dp).clickable { onSelectMedia(item) }) {
                                Box(
                                    modifier = Modifier.width(160.dp).height(90.dp).clip(RoundedCornerShape(12.dp))
                                        .background(MbSurface).border(1.dp, MbBorder, RoundedCornerShape(12.dp))
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(ctx).data(item.displayPoster()).crossfade(250).build(),
                                        contentDescription = item.displayTitle(),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(4.dp).background(MbBg.copy(alpha = 0.7f))) {
                                        Box(Modifier.fillMaxWidth(prog).fillMaxHeight().background(MbAccent))
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(item.displayTitle(), fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MbText, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(subLabel, fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = MbMuted, maxLines = 1)
                            }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Trending Now", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MbText)
                    Text("See all", fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MbLightAccent, modifier = Modifier.clickable { onSelectTab(MbTab.Movies) })
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (loading && trending.isEmpty()) {
                        items(5) {
                            Box(Modifier.width(104.dp).height(144.dp).clip(RoundedCornerShape(12.dp)).background(MbSurface))
                        }
                    } else {
                        items(trending, key = { it.id }) { item ->
                            TrendingMiniPosterCard(item) { onSelectMedia(item) }
                        }
                    }
                }
            }
        }
        if (pullState.isRefreshing || pullState.progress > 0f) {
            PullToRefreshContainer(state = pullState, modifier = Modifier.align(Alignment.TopCenter))
        }
    }
}

@Composable
private fun TrendingMiniPosterCard(item: MediaItem, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(120), label = "trendScale")
    val ctx = LocalContext.current

    Column(
        modifier = Modifier.width(104.dp).scale(scale)
            .clickable(interactionSource = src, indication = null) { onClick() }
    ) {
        Box(
            modifier = Modifier.width(104.dp).height(144.dp).clip(RoundedCornerShape(12.dp))
                .background(MbSurface).border(1.dp, MbBorder, RoundedCornerShape(12.dp))
        ) {
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(item.displayPoster()).crossfade(250).build(),
                contentDescription = item.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (item.displayRating() > 0.0) {
                Text(
                    "★ ${"%.1f".format(item.displayRating())}",
                    fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = MbStar,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(6.dp))
                        .background(MbBg.copy(alpha = 0.85f)).padding(horizontal = 5.dp, vertical = 2.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(item.displayTitle(), fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = MbText, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!item.year.isNullOrBlank()) {
            Text(item.year, fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = MbMuted)
        }
    }
}
