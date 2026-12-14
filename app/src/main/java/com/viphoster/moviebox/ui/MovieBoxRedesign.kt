package com.viphoster.moviebox.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.viphoster.moviebox.data.MediaItem

val MbBg = Color(0xFF0B0F17)
val MbSurface = Color(0xFF131A26)
val MbBottomBar = Color(0xFF0F1520)
val MbBorder = Color(0xFF1E2736)
val MbAccent = Color(0xFF2F5BEA)
val MbLightAccent = Color(0xFF8FACFF)
val MbStar = Color(0xFFFFD166)
val MbText = Color(0xFFF2F5FA)
val MbMuted = Color(0xFF9AA6BA)
val MbFont = FontFamily.SansSerif

enum class MbTab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Anime("Anime", Icons.Filled.Star),
    Movies("Movies", Icons.Filled.Movie),
    Series("Series", Icons.Filled.Tv),
    Library("Library", Icons.Filled.BookmarkBorder)
}

@Composable
fun MovieBoxMainShell(
    token: String,
    catalog: List<MediaItem>,
    isAdmin: Boolean,
    loading: Boolean,
    watchingIds: List<String>,
    watchedIds: List<String>,
    planIds: List<String>,
    onRefresh: () -> Unit,
    onOpenProfile: () -> Unit,
    onSelectMedia: (MediaItem) -> Unit,
    onPlayMedia: (MediaItem, String, String) -> Unit,
    onTogglePlan: (String) -> Unit,
    homeContent: @Composable (onOpenSearch: () -> Unit, onSelectTab: (MbTab) -> Unit) -> Unit
) {
    var currentTab by remember { mutableStateOf(MbTab.Home) }
    var searchOpen by remember { mutableStateOf(false) }

    if (searchOpen) {
        SearchOverlayScreen(catalog, isAdmin, { searchOpen = false }) {
            searchOpen = false
            onSelectMedia(it)
        }
        return
    }

    Scaffold(
        containerColor = MbBg,
        bottomBar = { MovieBoxBottomBar(currentTab) { currentTab = it } }
    ) { pad ->
        Box(Modifier.fillMaxSize().background(MbBg).padding(bottom = pad.calculateBottomPadding())) {
            when (currentTab) {
                MbTab.Home -> homeContent({ searchOpen = true }, { currentTab = it })
                MbTab.Anime -> CategoryTabScreen("Anime", catalog, isAdmin, loading, onRefresh, { searchOpen = true }, onSelectMedia)
                MbTab.Movies -> CategoryTabScreen("Movies", catalog, isAdmin, loading, onRefresh, { searchOpen = true }, onSelectMedia)
                MbTab.Series -> CategoryTabScreen("Series", catalog, isAdmin, loading, onRefresh, { searchOpen = true }, onSelectMedia)
                MbTab.Library -> LibraryTabScreen(catalog, isAdmin, watchingIds, watchedIds, planIds, onOpenProfile, onSelectMedia)
            }
        }
    }
}

@Composable
fun MovieBoxBottomBar(selectedTab: MbTab, onSelectTab: (MbTab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(MbBottomBar)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(MbBorder))
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            MbTab.entries.forEach { tab ->
                val sel = tab == selectedTab
                val col = if (sel) MbLightAccent else MbMuted
                Column(
                    modifier = Modifier.defaultMinSize(56.dp, 48.dp).clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectTab(tab) }.padding(vertical = 4.dp, horizontal = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.clip(RoundedCornerShape(12.dp))
                            .background(if (sel) MbAccent.copy(alpha = 0.24f) else Color.Transparent)
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                    ) {
                        Icon(tab.icon, tab.label, tint = col, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(tab.label, fontFamily = MbFont, fontWeight = if (sel) FontWeight.Bold else FontWeight.SemiBold, fontSize = 11.sp, color = col)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CategoryTabScreen(
    tabTitle: String,
    catalog: List<MediaItem>,
    isAdmin: Boolean,
    loading: Boolean,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onSelectMedia: (MediaItem) -> Unit
) {
    val chips = listOf("All", "Ongoing", "Completed", "Movies")
    var selectedChip by remember(tabTitle) { mutableStateOf("All") }

    val baseItems = remember(catalog, tabTitle, isAdmin) {
        catalog.filter { item ->
            if (!isAdmin && (item.public == false || item.isAdult == true)) return@filter false
            val isAnime = item.category.equals("Anime", true) || (item.tags?.any { it.equals("ANIME", true) } == true)
            when (tabTitle) {
                "Anime" -> isAnime
                "Movies" -> !isAnime && (item.category.equals("Movies", true) || (item.episodes.isNullOrEmpty() && item.isAdult != true))
                "Series" -> !isAnime && (item.category.equals("Series", true) || !item.episodes.isNullOrEmpty())
                else -> true
            }
        }
    }

    val filtered = remember(baseItems, selectedChip) {
        baseItems.filter { item ->
            val hasEps = !item.episodes.isNullOrEmpty()
            val tagStr = (item.tags ?: emptyList()).joinToString(" ").lowercase()
            when (selectedChip) {
                "Ongoing" -> hasEps && ("ongoing" in tagStr || "airing" in tagStr || (item.year?.toIntOrNull() ?: 0) >= 2025)
                "Completed" -> hasEps && ("completed" in tagStr || (item.year?.toIntOrNull() ?: 9999) < 2025)
                "Movies" -> !hasEps
                else -> true
            }
        }
    }

    val pullState = rememberPullToRefreshState()
    if (pullState.isRefreshing) LaunchedEffect(true) { onRefresh(); pullState.endRefresh() }

    Box(Modifier.fillMaxSize().background(MbBg).statusBarsPadding().nestedScroll(pullState.nestedScrollConnection)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(tabTitle, fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = MbText)
                Box(Modifier.size(44.dp).clip(CircleShape).background(MbSurface).border(1.dp, MbBorder, CircleShape).clickable { onOpenSearch() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Search, "Search", tint = MbText, modifier = Modifier.size(20.dp))
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                items(chips) { chip ->
                    val active = chip == selectedChip
                    Box(
                        modifier = Modifier.defaultMinSize(minHeight = 44.dp).clip(RoundedCornerShape(12.dp))
                            .background(if (active) MbAccent else MbSurface)
                            .border(1.dp, if (active) MbAccent else MbBorder, RoundedCornerShape(12.dp))
                            .clickable { selectedChip = chip }.padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(chip, fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = if (active) Color.White else MbMuted)
                    }
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = 24.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (loading && filtered.isEmpty()) {
                    items(6) {
                        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).clip(RoundedCornerShape(12.dp)).background(MbSurface))
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        RedesignPosterGridCard(item) { onSelectMedia(item) }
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
fun RedesignPosterGridCard(item: MediaItem, onClick: () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, tween(120), label = "scale")
    val ctx = LocalContext.current

    Column(
        modifier = Modifier.scale(scale).clip(RoundedCornerShape(12.dp)).background(MbSurface)
            .border(1.dp, MbBorder, RoundedCornerShape(12.dp))
            .clickable(interactionSource = src, indication = null) { onClick() }
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(2f / 3f).background(MbBorder.copy(alpha = 0.5f))) {
            AsyncImage(
                model = ImageRequest.Builder(ctx).data(item.displayPoster()).crossfade(250).build(),
                contentDescription = item.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (item.displayRating() > 0.0) {
                Text(
                    "★ ${"%.1f".format(item.displayRating())}",
                    fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = MbStar,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(8.dp))
                        .background(MbBg.copy(alpha = 0.82f)).padding(horizontal = 7.dp, vertical = 3.dp)
                )
            }
            val badge = if (!item.episodes.isNullOrEmpty()) "${item.episodes.size} Eps" else (item.category ?: "Movie")
            Text(
                badge,
                fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 10.sp, color = Color.White,
                modifier = Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(8.dp))
                    .background(MbAccent).padding(horizontal = 7.dp, vertical = 3.dp)
            )
        }
        Column(Modifier.padding(10.dp)) {
            Text(item.displayTitle(), fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MbText, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!item.year.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(item.year, fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, color = MbMuted)
            }
        }
    }
}

@Composable
fun LibraryTabScreen(
    catalog: List<MediaItem>,
    isAdmin: Boolean,
    watchingIds: List<String>,
    watchedIds: List<String>,
    planIds: List<String>,
    onOpenProfile: () -> Unit,
    onSelectMedia: (MediaItem) -> Unit
) {
    val tabs = listOf("My List", "Watching", "Watched")
    var sel by remember { mutableStateOf("My List") }
    val activeIds = when (sel) { "Watching" -> watchingIds; "Watched" -> watchedIds; else -> planIds }
    val list = remember(catalog, activeIds, isAdmin) { catalog.filter { it.id in activeIds && (isAdmin || it.public != false) } }

    Column(Modifier.fillMaxSize().background(MbBg).statusBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Library", fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = MbText)
            Box(Modifier.size(44.dp).clip(CircleShape).background(MbSurface).border(1.dp, MbBorder, CircleShape).clickable { onOpenProfile() }, contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.Person, "Profile & Admin", tint = MbText, modifier = Modifier.size(20.dp))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 14.dp)) {
            tabs.forEach { t ->
                val active = t == sel
                val cnt = when (t) { "Watching" -> watchingIds.size; "Watched" -> watchedIds.size; else -> planIds.size }
                Box(
                    modifier = Modifier.defaultMinSize(minHeight = 44.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (active) MbAccent else MbSurface)
                        .border(1.dp, if (active) MbAccent else MbBorder, RoundedCornerShape(12.dp))
                        .clickable { sel = t }.padding(horizontal = 14.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("$t ($cnt)", fontFamily = MbFont, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = if (active) Color.White else MbMuted)
                }
            }
        }
        LazyVerticalGrid(columns = GridCells.Fixed(2), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
            items(list, key = { it.id }) { item -> RedesignPosterGridCard(item) { onSelectMedia(item) } }
        }
    }
}

@Composable
fun SearchOverlayScreen(catalog: List<MediaItem>, isAdmin: Boolean, onClose: () -> Unit, onSelectMedia: (MediaItem) -> Unit) {
    var query by remember { mutableStateOf("") }
    val results = remember(catalog, query, isAdmin) {
        if (query.isBlank()) catalog.filter { isAdmin || (it.public != false && it.isAdult != true) }.take(20)
        else catalog.filter { (isAdmin || (it.public != false && it.isAdult != true)) && (it.displayTitle().contains(query, true) || it.tags?.any { t -> t.contains(query, true) } == true) }
    }
    Column(Modifier.fillMaxSize().background(MbBg).statusBarsPadding().padding(horizontal = 16.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(44.dp).clip(CircleShape).background(MbSurface).border(1.dp, MbBorder, CircleShape).clickable { onClose() }, contentAlignment = Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MbText)
            }
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                placeholder = { Text("Search movies, anime, series...", fontFamily = MbFont, color = MbMuted, fontSize = 14.sp) },
                trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Clear", tint = MbMuted) } },
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = MbText, unfocusedTextColor = MbText, focusedContainerColor = MbSurface, unfocusedContainerColor = MbSurface, focusedBorderColor = MbAccent, unfocusedBorderColor = MbBorder),
                shape = RoundedCornerShape(14.dp), modifier = Modifier.weight(1f)
            )
        }
        LazyVerticalGrid(columns = GridCells.Fixed(2), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp), modifier = Modifier.fillMaxSize()) {
            items(results, key = { it.id }) { item -> RedesignPosterGridCard(item) { onSelectMedia(item) } }
        }
    }
}
