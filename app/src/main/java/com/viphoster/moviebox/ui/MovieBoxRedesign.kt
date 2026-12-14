package com.viphoster.moviebox.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.viphoster.moviebox.data.EpisodeProgressStore
import com.viphoster.moviebox.data.MediaItem
import com.viphoster.moviebox.data.UserProfile

val MbBg = Color(0xFF0B0F17)
val MbSurface = Color(0xFF131A26)
val MbNavBg = Color(0xFF0F1520)
val MbBorder = Color(0xFF1E2736)
val MbAccent = Color(0xFF2F5BEA)
val MbAccentLight = Color(0xFF8FACFF)
val MbStar = Color(0xFFFFD166)
val MbText = Color(0xFFFFFFFF)
val MbMuted = Color(0xFF94A3B8)
val MbFont = FontFamily.SansSerif

enum class MbTab(val label: String, val selectedIcon: ImageVector, val unselectedIcon: ImageVector) {
    Home("Home", Icons.Filled.Home, Icons.Outlined.Home),
    Anime("Anime", Icons.Filled.Star, Icons.Outlined.StarOutline),
    Movies("Movies", Icons.Filled.Movie, Icons.Outlined.Movie),
    Series("Series", Icons.Filled.Tv, Icons.Outlined.Tv),
    Library("Library", Icons.Filled.Bookmark, Icons.Outlined.BookmarkBorder)
}

fun Modifier.mbPressScale(): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(120), label = "scale")
    this.graphicsLayer { scaleX = scale; scaleY = scale }
        .pointerInput(Unit) { detectTapGestures(onPress = { pressed = true; tryAwaitRelease(); pressed = false }) }
}

@Composable
fun MbHeaderBar(title: String, onOpenSearch: () -> Unit, isBrandTitle: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        if (isBrandTitle) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("MovieBox ", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MbText)
                Text("Cloud", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MbAccentLight)
            }
        } else {
            Text(title, fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = MbText)
        }
        Box(
            modifier = Modifier.size(44.dp).clip(CircleShape).background(MbSurface).border(1.dp, MbBorder, CircleShape).clickable { onOpenSearch() },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Default.Search, contentDescription = "Search", tint = MbText, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun MbRatingBadge(rating: Double?, modifier: Modifier = Modifier) {
    if (rating == null || rating <= 0.0) return
    Row(
        modifier = modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xD90B0F17)).padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Default.Star, contentDescription = null, tint = MbStar, modifier = Modifier.size(11.dp))
        Spacer(Modifier.width(3.dp))
        Text(String.format("%.1f", rating), fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = MbStar)
    }
}

@Composable
fun MbFilterChipsRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { opt ->
            val isSel = opt == selected
            Box(
                modifier = Modifier.defaultMinSize(minHeight = 38.dp).clip(CircleShape)
                    .background(if (isSel) MbAccent else MbSurface)
                    .border(1.dp, if (isSel) MbAccent else MbBorder, CircleShape)
                    .clickable { onSelect(opt) }.padding(horizontal = 16.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(opt, fontFamily = MbFont, fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold, fontSize = 13.sp, color = if (isSel) MbText else MbMuted)
            }
        }
    }
}

@Composable
fun MbPosterGridCard(item: MediaItem, onClick: () -> Unit, showEpisodePill: Boolean = false, progressFraction: Float = 0f, modifier: Modifier = Modifier) {
    val epCount = item.episodes?.size ?: 0
    Column(modifier = modifier.mbPressScale().clickable { onClick() }) {
        Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(14.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF1A2942), Color(0xFF0F172A))))
                .border(1.dp, MbBorder, RoundedCornerShape(14.dp))
        ) {
            AsyncImage(model = item.posterUrl, contentDescription = item.displayTitle(), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            MbRatingBadge(rating = item.rating, modifier = Modifier.align(Alignment.TopStart).padding(8.dp))
            if (showEpisodePill && epCount > 1) {
                Box(modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(MbAccent).padding(horizontal = 8.dp, vertical = 3.dp)) {
                    Text("$epCount Eps", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = MbText)
                }
            }
            if (progressFraction > 0f) {
                Box(modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp).background(Color(0x66000000))) {
                    Box(modifier = Modifier.fillMaxWidth(progressFraction.coerceIn(0.05f, 1f)).fillMaxHeight().background(MbAccent))
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(item.displayTitle(), fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MbText, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp)
        if (!item.year.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(item.year!!, fontFamily = MbFont, fontSize = 12.sp, color = MbMuted)
        }
    }
}

@Composable
fun AnimeTabScreen(catalog: List<MediaItem>, onSelectItem: (MediaItem) -> Unit, onOpenSearch: () -> Unit) {
    var selectedFilter by remember { mutableStateOf("All") }
    val animeItems = remember(catalog) {
        catalog.filter { it.type.equals("anime", true) || it.category?.contains("anime", true) == true }
    }
    val filtered = remember(animeItems, selectedFilter) {
        when (selectedFilter) {
            "Ongoing" -> animeItems.filter { it.status?.contains("ongoing", true) == true }
            "Completed" -> animeItems.filter { it.status?.contains("completed", true) == true || it.status?.contains("ended", true) == true }
            "Movies" -> animeItems.filter { (it.episodes?.size ?: 0) <= 1 }
            else -> animeItems
        }
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().background(MbBg),
        contentPadding = PaddingValues(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                MbHeaderBar(title = "Anime", onOpenSearch = onOpenSearch)
                MbFilterChipsRow(listOf("All", "Ongoing", "Completed", "Movies"), selectedFilter) { selectedFilter = it }
                Spacer(Modifier.height(4.dp))
            }
        }
        items(filtered, key = { it.id }) { item ->
            val idx = filtered.indexOf(item)
            MbPosterGridCard(
                item = item,
                onClick = { onSelectItem(item) },
                showEpisodePill = true,
                modifier = Modifier.padding(start = if (idx % 2 == 0) 16.dp else 0.dp, end = if (idx % 2 == 1) 16.dp else 0.dp)
            )
        }
    }
}

@Composable
fun MoviesTabScreen(catalog: List<MediaItem>, onSelectItem: (MediaItem) -> Unit, onOpenSearch: () -> Unit) {
    var selectedGenre by remember { mutableStateOf("All") }
    val movies = remember(catalog) {
        catalog.filter { it.type.equals("movie", true) && !it.type.equals("anime", true) }
    }
    val filtered = remember(movies, selectedGenre) {
        if (selectedGenre == "All") movies
        else movies.filter { m ->
            m.genres?.any { it.contains(selectedGenre, true) } == true ||
                m.category?.contains(selectedGenre, true) == true ||
                m.displayOverview().contains(selectedGenre, true)
        }
    }
    val topRated = remember(filtered) { filtered.sortedByDescending { it.rating ?: 0.0 }.take(10) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().background(MbBg),
        contentPadding = PaddingValues(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(span = { GridItemSpan(2) }) {
            Column {
                MbHeaderBar(title = "Movies", onOpenSearch = onOpenSearch)
                MbFilterChipsRow(listOf("All", "Hollywood", "Horror", "Action", "Comedy", "Sci-Fi"), selectedGenre) { selectedGenre = it }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("Top Rated", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MbText)
                    Text("See all", fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MbAccentLight, modifier = Modifier.clickable { selectedGenre = "All" })
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(topRated, key = { "top_${it.id}" }) { item ->
                        MbPosterGridCard(item = item, onClick = { onSelectItem(item) }, modifier = Modifier.width(108.dp))
                    }
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                    Text("All Movies", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MbText)
                    Text("See all", fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MbAccentLight)
                }
            }
        }
        items(filtered, key = { it.id }) { item ->
            val idx = filtered.indexOf(item)
            MbPosterGridCard(
                item = item,
                onClick = { onSelectItem(item) },
                modifier = Modifier.padding(start = if (idx % 2 == 0) 16.dp else 0.dp, end = if (idx % 2 == 1) 16.dp else 0.dp)
            )
        }
    }
}

@Composable
fun SeriesTabScreen(catalog: List<MediaItem>, onSelectItem: (MediaItem) -> Unit, onPlayItem: (MediaItem) -> Unit, onOpenSearch: () -> Unit) {
    var selectedFilter by remember { mutableStateOf("All") }
    val seriesItems = remember(catalog) {
        catalog.filter { (it.type.equals("series", true) || it.type.equals("tv", true) || (it.episodes?.size ?: 0) > 1) && !it.type.equals("anime", true) }
    }
    val filtered = remember(seriesItems, selectedFilter) {
        when (selectedFilter) {
            "Korean" -> seriesItems.filter { it.category?.contains("korean", true) == true || it.genres?.any { g -> g.contains("korean", true) } == true }
            "Western" -> seriesItems.filter { it.category?.contains("western", true) == true || it.category?.contains("english", true) == true }
            "Ongoing" -> seriesItems.filter { it.status?.contains("ongoing", true) == true }
            else -> seriesItems
        }
    }
    LazyColumn(modifier = Modifier.fillMaxSize().background(MbBg), contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            MbHeaderBar(title = "Series", onOpenSearch = onOpenSearch)
            MbFilterChipsRow(listOf("All", "Korean", "Western", "Ongoing"), selectedFilter) { selectedFilter = it }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text("Currently Airing", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MbText)
                Text("See all", fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MbAccentLight, modifier = Modifier.clickable { selectedFilter = "All" })
            }
            Spacer(Modifier.height(12.dp))
        }
        items(filtered, key = { it.id }) { item ->
            val epCount = item.episodes?.size ?: 0
            val genreLabel = item.genres?.take(2)?.joinToString(" · ")?.takeIf { it.isNotBlank() } ?: item.category?.replaceFirstChar { it.uppercase() } ?: "Series"
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).mbPressScale().clickable { onSelectItem(item) },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.width(78.dp).height(108.dp).clip(RoundedCornerShape(12.dp))
                        .background(Brush.verticalGradient(listOf(Color(0xFF1A2942), Color(0xFF0F172A)))).border(1.dp, MbBorder, RoundedCornerShape(12.dp))
                ) {
                    AsyncImage(model = item.posterUrl, contentDescription = item.displayTitle(), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(item.displayTitle(), fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MbText, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(5.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val meta = buildList { if (!item.year.isNullOrBlank()) add(item.year!!); if (epCount > 0) add("$epCount Eps") }.joinToString(" · ")
                        if (meta.isNotEmpty()) Text(meta, fontFamily = MbFont, fontSize = 12.sp, color = MbMuted)
                        if (item.rating != null && item.rating!! > 0.0) {
                            if (meta.isNotEmpty()) Text(" · ", color = MbMuted, fontSize = 12.sp)
                            Icon(Icons.Default.Star, contentDescription = null, tint = MbStar, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(3.dp))
                            Text(String.format("%.1f", item.rating), fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MbStar)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Color(0xFF1B2845)).padding(horizontal = 10.dp, vertical = 4.dp)) {
                        Text(genreLabel, fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = MbAccentLight)
                    }
                }
                Spacer(Modifier.width(10.dp))
                Box(modifier = Modifier.size(44.dp).clip(CircleShape).background(MbAccent).clickable { onPlayItem(item) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = MbText, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

@Composable
fun LibraryTabScreen(catalog: List<MediaItem>, profile: UserProfile?, onSelectItem: (MediaItem) -> Unit, onOpenSearch: () -> Unit) {
    val ctx = LocalContext.current
    val allProgress = remember(catalog) { EpisodeProgressStore.getAll(ctx) }
    var selectedSegment by remember { mutableStateOf("Watching") }
    val watchingIds = remember(profile, allProgress) {
        (profile?.watching?.toSet() ?: emptySet()) + allProgress.values.filter { !it.watched && it.positionSeconds > 15L }.map { it.mediaId }.toSet()
    }
    val plannedIds = remember(profile) { (profile?.planToWatch ?: emptyList()).toSet() }
    val watchedIds = remember(profile) { (profile?.watched ?: emptyList()).toSet() }
    val watchingList = remember(catalog, watchingIds) { catalog.filter { it.id in watchingIds } }
    val plannedList = remember(catalog, plannedIds) { catalog.filter { it.id in plannedIds } }
    val watchedList = remember(catalog, watchedIds) { catalog.filter { it.id in watchedIds } }
    val activeList = when (selectedSegment) { "Plan to Watch" -> plannedList; "Watched" -> watchedList; else -> watchingList }

    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize().background(MbBg),
        contentPadding = PaddingValues(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(span = { GridItemSpan(3) }) {
            Column {
                MbHeaderBar(title = "Library", onOpenSearch = onOpenSearch)
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(Triple("Watching", watchingList.size, "Watching"), Triple("Planned", plannedList.size, "Plan to Watch"), Triple("Watched", watchedList.size, "Watched")).forEach { (title, count, seg) ->
                        Box(
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(MbSurface)
                                .border(1.dp, if (selectedSegment == seg) MbAccent else MbBorder, RoundedCornerShape(14.dp))
                                .clickable { selectedSegment = seg }.padding(horizontal = 14.dp, vertical = 14.dp)
                        ) {
                            Column {
                                Text("$count", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = MbText)
                                Spacer(Modifier.height(2.dp))
                                Text(title, fontFamily = MbFont, fontSize = 12.sp, color = MbMuted)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(14.dp)).background(MbSurface).border(1.dp, MbBorder, RoundedCornerShape(14.dp)).padding(4.dp)
                ) {
                    listOf("Watching", "Plan to Watch", "Watched").forEach { seg ->
                        val isSel = seg == selectedSegment
                        Box(
                            modifier = Modifier.weight(1f).defaultMinSize(minHeight = 38.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (isSel) MbAccent else Color.Transparent).clickable { selectedSegment = seg },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(seg, fontFamily = MbFont, fontWeight = if (isSel) FontWeight.Bold else FontWeight.SemiBold, fontSize = 12.sp, color = if (isSel) MbText else MbMuted, maxLines = 1)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
            }
        }
        items(activeList, key = { it.id }) { item ->
            val col = activeList.indexOf(item) % 3
            val prog = allProgress.values.firstOrNull { it.mediaId == item.id && !it.watched }
            val frac = if (prog != null && prog.durationSeconds > 0L) (prog.positionSeconds.toFloat() / prog.durationSeconds.toFloat()).coerceIn(0.1f, 0.95f) else if (selectedSegment == "Watching") 0.35f else 0f
            MbPosterGridCard(
                item = item,
                onClick = { onSelectItem(item) },
                progressFraction = frac,
                modifier = Modifier.padding(start = if (col == 0) 16.dp else 0.dp, end = if (col == 2) 16.dp else 0.dp)
            )
        }
    }
}

@Composable
fun MovieBoxMainShell(
    catalog: List<MediaItem>,
    profile: UserProfile?,
    isLoading: Boolean,
    isAdmin: Boolean,
    onRefresh: () -> Unit,
    onSelectItem: (MediaItem) -> Unit,
    onPlayItem: (MediaItem) -> Unit,
    onToggleMyList: (MediaItem) -> Unit,
    onOpenAdmin: (() -> Unit)? = null
) {
    var activeTab by remember { mutableStateOf(MbTab.Home) }
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }

    Box(modifier = Modifier.fillMaxSize().background(MbBg)) {
        Scaffold(
            containerColor = MbBg,
            bottomBar = {
                Column(modifier = Modifier.background(MbNavBg)) {
                    HorizontalDivider(thickness = 1.dp, color = MbBorder)
                    Row(
                        modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        MbTab.entries.forEach { tab ->
                            val selected = tab == activeTab
                            val tint = if (selected) MbAccentLight else MbMuted
                            Column(
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 52.dp).clip(RoundedCornerShape(12.dp)).clickable { activeTab = tab }.padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier.clip(CircleShape).background(if (selected) Color(0x262F5BEA) else Color.Transparent).padding(horizontal = 16.dp, vertical = 4.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(if (selected) tab.selectedIcon else tab.unselectedIcon, contentDescription = tab.label, tint = tint, modifier = Modifier.size(21.dp))
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(tab.label, fontFamily = MbFont, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium, fontSize = 11.sp, color = tint)
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                when (activeTab) {
                    MbTab.Home -> CuratedHomeScreen(
                        catalog = catalog, profile = profile, isLoading = isLoading, isAdmin = isAdmin,
                        onRefresh = onRefresh, onSelectItem = onSelectItem, onPlayItem = onPlayItem,
                        onToggleMyList = onToggleMyList, onOpenSearch = { searchOpen = true },
                        onSeeAllTrending = { activeTab = MbTab.Movies }, onSeeAllContinue = { activeTab = MbTab.Library },
                        onOpenAdmin = onOpenAdmin
                    )
                    MbTab.Anime -> AnimeTabScreen(catalog, onSelectItem) { searchOpen = true }
                    MbTab.Movies -> MoviesTabScreen(catalog, onSelectItem) { searchOpen = true }
                    MbTab.Series -> SeriesTabScreen(catalog, onSelectItem, onPlayItem) { searchOpen = true }
                    MbTab.Library -> LibraryTabScreen(catalog, profile, onSelectItem) { searchOpen = true }
                }
            }
        }
        if (searchOpen) {
            val results = remember(catalog, query) {
                val q = query.trim()
                if (q.isEmpty()) catalog.take(18)
                else catalog.filter { it.displayTitle().contains(q, true) || it.displayOverview().contains(q, true) }
            }
            Column(modifier = Modifier.fillMaxSize().background(MbBg).statusBarsPadding().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = query, onValueChange = { query = it },
                        placeholder = { Text("Search movies, anime, series...", color = MbMuted) },
                        singleLine = true, shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MbSurface, unfocusedContainerColor = MbSurface,
                            focusedBorderColor = MbAccent, unfocusedBorderColor = MbBorder,
                            focusedTextColor = MbText, unfocusedTextColor = MbText
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(10.dp))
                    Box(
                        modifier = Modifier.size(48.dp).clip(CircleShape).background(MbSurface).border(1.dp, MbBorder, CircleShape).clickable { searchOpen = false; query = "" },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Default.Close, contentDescription = "Close", tint = MbText) }
                }
                Spacer(Modifier.height(14.dp))
                LazyVerticalGrid(columns = GridCells.Fixed(2), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    items(results, key = { "srch_${it.id}" }) { item ->
                        MbPosterGridCard(item = item, onClick = { searchOpen = false; onSelectItem(item) })
                    }
                }
            }
        }
    }
}
