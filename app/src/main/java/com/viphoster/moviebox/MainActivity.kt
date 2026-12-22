package com.viphoster.moviebox

import com.viphoster.moviebox.ui.*
import androidx.compose.foundation.layout.statusBarsPadding
import coil.size.Size
import coil.request.ImageRequest
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.material.icons.filled.Close
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.TextButton

import android.content.Context
import android.os.Bundle
import androidx.core.view.WindowCompat
import android.view.WindowManager
import android.os.Build
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.pulltorefresh.PullToRefreshContainer
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.viphoster.moviebox.data.*
import com.viphoster.moviebox.ui.VideoPlayerScreen
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(
                background = Color(0xFF0D1013),
                surface = Color(0xFF151920),
                primary = Color(0xFF2563EB)
            )) {
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0D1013)) {
                    MovieBoxApp()
                }
            }
        }
    }
}

@Composable
fun MovieBoxApp() {
    val context = LocalContext.current
    val updateManager = remember { AppUpdateManager(context) }
    var availableUpdate by remember { mutableStateOf<AppReleaseInfo?>(null) }
    LaunchedEffect(Unit) { updateManager.fetchLatestRelease().onSuccess { if (it.versionCode > updateManager.installedVersionCode()) availableUpdate = it } }
    val prefs = remember { context.getSharedPreferences("mbx_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    var token by remember { mutableStateOf(prefs.getString("token", "") ?: "") }
    var me by remember { mutableStateOf<MeResponse?>(null) }
    var catalog by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var profile by remember { mutableStateOf(UserProfileData()) }
    var loading by remember { mutableStateOf(false) }

    var selectedMedia by remember { mutableStateOf<MediaItem?>(null) }
    var playingStream by remember { mutableStateOf<Pair<String, String>?>(null) }
    var showProfile by remember { mutableStateOf(false) }

    fun saveToken(newTok: String) {
        token = newTok
        prefs.edit().putString("token", newTok).apply()
    }

    suspend fun loadAllData(tok: String) {
        if (tok.isBlank()) return
        loading = true
        try {
            val bearer = "Bearer $tok"
            val userInfo = ApiClient.api.getMe(bearer)
            if (!userInfo.authenticated && userInfo.role.isNullOrBlank()) {
                saveToken("")
                me = null
                return
            }
            me = userInfo
            catalog = ApiClient.api.getCatalog(bearer).items
            profile = ApiClient.api.getUserProfile(bearer).resolved()
        } catch (e: Exception) {
            Toast.makeText(context, "Sync failed: ${e.message}", Toast.LENGTH_SHORT).show()
        } finally {
            loading = false
        }
    }

    LaunchedEffect(token) {
        if (token.isNotBlank()) loadAllData(token)
    }

    fun toggleWatchlist(mediaId: String, target: String) {
        val curWatching = profile.watching.toMutableList()
        val curWatched = profile.watched.toMutableList()
        val curPlan = profile.planToWatch.toMutableList()
        if (target == "watched") {
            if (curWatched.contains(mediaId)) curWatched.remove(mediaId)
            else { curWatched.add(mediaId); curPlan.remove(mediaId); curWatching.remove(mediaId) }
        } else if (target == "plan") {
            if (curPlan.contains(mediaId)) curPlan.remove(mediaId)
            else { curPlan.add(mediaId); curWatched.remove(mediaId) }
        } else if (target == "watching") {
            if (!curWatching.contains(mediaId) && !curWatched.contains(mediaId)) curWatching.add(mediaId)
        }
        val updated = UserProfileData(curWatching, curWatched, curPlan)
        profile = updated
        scope.launch {
            try { ApiClient.api.saveUserProfile("Bearer $token", updated) } catch (_: Exception) {}
        }
    }

    playingStream?.let { (fileId, title) ->
        VideoPlayerScreen(title = title, fileId = fileId, token = token, onClose = { playingStream = null })
        return
    }

    if (token.isBlank() || me == null) {
        LoginScreen(loading = loading, onSuccess = { newTok -> saveToken(newTok) })
        return
    }

    val isAdmin = me?.role == "admin"

    availableUpdate?.let { UpdateAvailableDialog(release = it, manager = updateManager, onDismiss = { availableUpdate = null }) }
    if (showProfile) {
        ProfileScreen(
            me = me!!,
            catalog = catalog,
            profile = profile,
            onBack = { showProfile = false },
            onSelectMedia = { showProfile = false; selectedMedia = it },
            onLogout = { saveToken(""); me = null; showProfile = false }
        )
        return
    }

    selectedMedia?.let { item ->
        MediaDetailScreen(
            item = item,
            catalog = catalog,
            profile = profile,
            onBack = { selectedMedia = null },
            onPlay = { fileId, epTitle ->
                toggleWatchlist(item.id, "watching")
                playingStream = fileId to epTitle
            },
            onToggleWatched = { toggleWatchlist(item.id, "watched") },
            onTogglePlan = { toggleWatchlist(item.id, "plan") },
            onOpenRecommended = { selectedMedia = it }
        )
        return
    }

    MovieBoxMainShell(
        token = token,
        catalog = catalog,
        isAdmin = isAdmin,
        loading = loading,
        watchingIds = profile.watching,
        watchedIds = profile.watched,
        planIds = profile.planToWatch,
        onRefresh = { scope.launch { loadAllData(token) } },
        onOpenProfile = { showProfile = true },
        onSelectMedia = { selectedMedia = it },
        onPlayMedia = { item, epId, epTitle ->
            toggleWatchlist(item.id, "watching")
            playingStream = epId to epTitle
        },
        onTogglePlan = { mediaId -> toggleWatchlist(mediaId, "plan") }
    ) { onOpenSearch, onSelectTab ->
        CuratedHomeScreen(
            catalog = catalog,
            isAdmin = isAdmin,
            loading = loading,
            planIds = profile.planToWatch,
            onRefresh = { scope.launch { loadAllData(token) } },
            onOpenSearch = onOpenSearch,
            onSelectTab = onSelectTab,
            onSelectMedia = { selectedMedia = it },
            onPlayMedia = { item, epId, epTitle ->
                toggleWatchlist(item.id, "watching")
                playingStream = epId to epTitle
            },
            onTogglePlan = { mediaId -> toggleWatchlist(mediaId, "plan") }
        )
    }
}

@Composable
fun LoginScreen(loading: Boolean, onSuccess: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var adminPass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var pendingCredential by remember { mutableStateOf<String?>(null) }
    var inviteCode by remember { mutableStateOf("") }

    val googleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val task = GoogleSignIn.getSignedInAccountFromIntent(result.data)
        try {
            val account = task.getResult(ApiException::class.java)
            val idToken = account.idToken ?: ""
            if (idToken.isNotBlank()) {
                scope.launch {
                    busy = true
                    try {
                        val res = ApiClient.api.authGoogle(GoogleAuthRequest(credential = idToken))
                        if (res.status == "needs_invite") pendingCredential = idToken
                        else if (!res.token.isNullOrBlank()) onSuccess(res.token)
                        else Toast.makeText(context, res.detail ?: "Login failed", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                    } finally { busy = false }
                }
            }
        } catch (e: Exception) {
            Toast.makeText(context, "Google Sign-In failed: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("MovieBox Cloud", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Spacer(Modifier.height(6.dp))
        Text("Personal Cloud Cinema", fontSize = 13.sp, color = Color.Gray)
        Spacer(Modifier.height(28.dp))

        if (pendingCredential != null) {
            OutlinedTextField(
                value = inviteCode,
                onValueChange = { inviteCode = it.uppercase() },
                label = { Text("Enter Invite Code") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val res = ApiClient.api.bindGoogleInvite(
                                GoogleBindRequest(credential = pendingCredential!!, code = inviteCode.trim())
                            )
                            if (!res.token.isNullOrBlank()) onSuccess(res.token)
                            else Toast.makeText(context, res.detail ?: "Invalid invite code", Toast.LENGTH_SHORT).show()
                        } catch (e: Exception) {
                            Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                        } finally { busy = false }
                    }
                },
                enabled = !busy && inviteCode.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) { Text("Activate Invite") }
        } else {
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val cfg = ApiClient.api.getAuthConfig()
                            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                                .requestIdToken(cfg.googleClientId ?: "")
                                .requestEmail()
                                .build()
                            googleLauncher.launch(GoogleSignIn.getClient(context, gso).signInIntent)
                        } catch (e: Exception) {
                            Toast.makeText(context, "Config error: ${e.message}", Toast.LENGTH_SHORT).show()
                        } finally { busy = false }
                    }
                },
                enabled = !busy && !loading,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) { Text("Continue with Google", fontWeight = FontWeight.SemiBold) }

            Spacer(Modifier.height(24.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.1f))
            Spacer(Modifier.height(20.dp))

            var passVisible by remember { mutableStateOf(false) }
            var loginError by remember { mutableStateOf("") }
            OutlinedTextField(
                value = adminPass,
                onValueChange = { adminPass = it; loginError = "" },
                label = { Text("Admin Password") },
                visualTransformation = if (passVisible) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { passVisible = !passVisible }) {
                        Text(if (passVisible) "Hide" else "Show")
                    }
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            val res = ApiClient.api.adminLogin(LoginRequest(adminPass))
                            if (!res.token.isNullOrBlank()) onSuccess(res.token)
                            else { loginError = res.detail ?: "Wrong password"; Toast.makeText(context, loginError, Toast.LENGTH_SHORT).show() }
                        } catch (e: Exception) {
                            loginError = "Login error: ${e.message}"; Toast.makeText(context, loginError, Toast.LENGTH_SHORT).show()
                        } finally { busy = false }
                    }
                },
                enabled = !busy && adminPass.isNotBlank(),
                modifier = Modifier.fillMaxWidth().height(46.dp)
            ) { Text(if (busy) "Logging in..." else "Admin Login") }
            if (loginError.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                Text(loginError, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun CatalogScreen(
    token: String,
    catalog: List<MediaItem>,
    isAdmin: Boolean,
    loading: Boolean,
    onRefresh: () -> Unit,
    onOpenProfile: () -> Unit,
    onSelectMedia: (MediaItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedCat by remember { mutableStateOf("All") }
    val tabs = remember(isAdmin) {
        listOf("All", "Anime", "Movies", "Series")
    }
    val filtered = remember(catalog, query, selectedCat, isAdmin) {
        catalog.filter { item ->
            if (!isAdmin && (item.public == false || item.isAdult == true)) return@filter false
            val matchesCat = when (selectedCat) {
                "All" -> true
                "18+" -> item.isAdult == true || item.category.equals("18+", true) || item.tags.orEmpty().any { it.equals("18+", true) }
                "Anime" -> item.category.equals("Anime", true) || (item.tags?.any { it.equals("ANIME", true) } == true)
                "Movies" -> {
                    val isAnime = item.category.equals("Anime", true) || (item.tags?.any { it.equals("ANIME", true) } == true)
                    !isAnime && (item.category.equals("Movies", true) || (item.episodes.isNullOrEmpty() && item.isAdult != true))
                }
                "Series" -> {
                    val isAnime = item.category.equals("Anime", true) || (item.tags?.any { it.equals("ANIME", true) } == true)
                    !isAnime && (item.category.equals("Series", true) || !item.episodes.isNullOrEmpty())
                }
                else -> true
            }
            val matchesQuery = query.isBlank() ||
                item.displayTitle().contains(query, ignoreCase = true) ||
                (item.tags?.any { it.contains(query, ignoreCase = true) } == true)
            matchesCat && matchesQuery
        }
    }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("MovieBox Cloud", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
            IconButton(
                onClick = onOpenProfile,
                modifier = Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF1E242E))
            ) { Icon(Icons.Default.Person, contentDescription = "Profile", tint = Color.White) }
        }

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search movies, anime, series, tags...", fontSize = 13.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEach { tab ->
                FilterChip(selected = selectedCat == tab, onClick = { selectedCat = tab }, label = { Text(tab, fontSize = 12.sp) })
            }
        }

        val pullRefreshState = rememberPullToRefreshState()
        if (pullRefreshState.isRefreshing) {
            LaunchedEffect(true) {
                onRefresh()
            }
        }
        LaunchedEffect(loading) {
            if (!loading && pullRefreshState.isRefreshing) {
                pullRefreshState.endRefresh()
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds()
            .nestedScroll(pullRefreshState.nestedScrollConnection)
        ) {
            if (loading && catalog.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filtered, key = { it.id }) { item ->
                        MediaPosterCard(item = item, onClick = { onSelectMedia(item) })
                    }
                }
            }
            if (pullRefreshState.isRefreshing || pullRefreshState.progress > 0f) {
                PullToRefreshContainer(
                    state = pullRefreshState,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        }
    }
}

@Composable
fun MediaPosterCard(item: MediaItem, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF151920))
            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
            .clickable { onClick() }
    ) {
        Box(modifier = Modifier.fillMaxWidth().aspectRatio(2f / 3f).background(Color(0xFF1E242E))) {
            AsyncImage(
                model = item.displayPoster(),
                contentDescription = item.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (item.displayRating() > 0) {
                Text(
                    text = "★ ${"%.1f".format(item.displayRating())}",
                    color = Color(0xFFFBBF24),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.Black.copy(alpha = 0.75f))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            val isComingSoon = item.id.startsWith("tmdb_soon_")
            val badge = when {
                isComingSoon -> "Coming Soon"
                !item.episodes.isNullOrEmpty() -> "${item.episodes.size} Eps"
                else -> (item.category ?: "Movie")
            }
            Text(
                text = badge,
                color = if (isComingSoon) Color.Black else Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background((if (isComingSoon) Color(0xFFF59E0B) else Color(0xFF2563EB)).copy(alpha = 0.95f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Column(modifier = Modifier.padding(8.dp)) {
            Text(item.displayTitle(), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!item.year.isNullOrBlank()) Text(item.year, color = Color.Gray, fontSize = 11.sp)
        }
    }
}

@Composable
fun MediaDetailScreen(
    item: MediaItem,
    catalog: List<MediaItem>,
    profile: UserProfileData,
    onBack: () -> Unit,
    onPlay: (String, String) -> Unit,
    onToggleWatched: () -> Unit,
    onTogglePlan: () -> Unit,
    onOpenRecommended: (MediaItem) -> Unit
) {
    var showFullPoster by remember { mutableStateOf(false) }

    var showCollectionScreen by remember(item.id) { mutableStateOf(false) }
    BackHandler {
        if (showCollectionScreen) showCollectionScreen = false else onBack()
    }
    val scrollState = rememberScrollState()
    LaunchedEffect(item.id) { scrollState.scrollTo(0) }

    val isWatched = profile.watched.contains(item.id)
    val isPlan = profile.planToWatch.contains(item.id)
    var collectionName by remember(item.id) { mutableStateOf("") }
    var collectionItems by remember(item.id) { mutableStateOf<List<MediaItem>>(emptyList()) }
    var collectionSortAsc by remember(item.id) { mutableStateOf(true) }
    val relatedItems = remember(collectionItems, item.id) {
        collectionItems.filter { it.id != item.id }
    }
    LaunchedEffect(item.id) {
        val (fetchedColName, fetchedItems) = kotlinx.coroutines.withContext<Pair<String, List<MediaItem>>>(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val qTitle = java.net.URLEncoder.encode(item.displayTitle(), "UTF-8")
                val qYear = java.net.URLEncoder.encode(item.year ?: "", "UTF-8")
                val qCat = java.net.URLEncoder.encode(item.category ?: "", "UTF-8")
                val qId = java.net.URLEncoder.encode(item.id, "UTF-8")
                val conn = (java.net.URL("https://moviebox-cloud-es4o.onrender.com/api/related?title=$qTitle&year=$qYear&category=$qCat&file_id=$qId").openConnection() as java.net.HttpURLConnection).apply {
                    connectTimeout = 8000
                    readTimeout = 8000
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val rootObj = org.json.JSONObject(body)
                val cName = rootObj.optString("collection_name", "")
                val arr = rootObj.optJSONArray("items") ?: org.json.JSONArray()
                val out = mutableListOf<MediaItem>()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val rid = o.optString("id", "")
                    if (rid.isBlank()) continue
                    val inCat = catalog.find { it.id == rid }
                    if (inCat != null) {
                        out.add(inCat)
                    } else {
                        val rawPoster = o.optString("poster", "")
                        val fullPoster = if (rawPoster.startsWith("/")) "https://moviebox-cloud-es4o.onrender.com$rawPoster" else rawPoster
                        out.add(
                            item.copy(
                                id = rid,
                                title = o.optString("title", ""),
                                year = o.optString("year", ""),
                                category = o.optString("category", "Movies"),
                                rating = o.optString("rating", ""),
                                poster = fullPoster,
                                overview = o.optString("overview", ""),
                                tags = emptyList(),
                                episodes = emptyList()
                            )
                        )
                    }
                }
                Pair(cName, out)
            } catch (_: Exception) {
                Pair("", emptyList())
            }
        }
        collectionName = fetchedColName
        collectionItems = fetchedItems
    }

    val recommended = remember(item.id, catalog, relatedItems) {
        val relatedIds = relatedItems.map { it.id }.toSet()
        val baseTags = (item.tags ?: emptyList()).map { it.uppercase() }.toSet()
        val baseYear = item.year?.toIntOrNull()
        catalog.filter { it.id != item.id && it.public != false && !relatedIds.contains(it.id) }
            .sortedByDescending { cand ->
                val cTags = (cand.tags ?: emptyList()).map { it.uppercase() }
                var score = cTags.count { baseTags.contains(it) } * 4
                if (cand.category.equals(item.category, true)) score += 3
                val cYear = cand.year?.toIntOrNull()
                if (baseYear != null && cYear != null && kotlin.math.abs(baseYear - cYear) <= 3) score += 1
                score
            }.take(10)
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(scrollState).background(Color(0xFF0D1013))) {
        Box(modifier = Modifier.fillMaxWidth()) {
            AsyncImage(
                model = item.displayPoster(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().blur(26.dp).alpha(0.22f)
            )
            Box(
                modifier = Modifier.matchParentSize().background(
                    Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF0D1013)))
                )
            )
            Column(modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp)) {
                val hdrCtx = LocalContext.current
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.size(38.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.65f))
                    ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
                    IconButton(
                        onClick = {
                            val yearPart = item.year?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: ""
                            val shareBody = "Watch ${item.displayTitle()}$yearPart on MovieBox Cloud:\nhttps://moviebox-cloud-es4o.onrender.com"
                            val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(android.content.Intent.EXTRA_SUBJECT, item.displayTitle())
                                putExtra(android.content.Intent.EXTRA_TEXT, shareBody)
                            }
                            hdrCtx.startActivity(android.content.Intent.createChooser(sendIntent, "Share ${item.displayTitle()}"))
                        },
                        modifier = Modifier.size(38.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.65f))
                    ) { Icon(Icons.Filled.Share, contentDescription = "Share", tint = Color.White, modifier = Modifier.size(19.dp)) }
                }

                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.displayTitle(), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Spacer(Modifier.height(4.dp))
                        val meta = listOfNotNull(
                            item.year?.takeIf { it.isNotBlank() },
                            item.category?.takeIf { it.isNotBlank() },
                            item.displayRating().takeIf { it > 0 }?.let { "★ ${"%.1f".format(it)}" }
                        ).joinToString(" • ")
                        Text(meta, fontSize = 12.sp, color = Color(0xFFFBBF24))
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            (item.tags ?: emptyList()).take(6).forEach { tag ->
                                Text(
                                    text = tag,
                                    fontSize = 10.sp,
                                    color = Color(0xFF93C5FD),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(Color(0xFF1E3A8A).copy(alpha = 0.45f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }

                    Spacer(Modifier.height(10.dp))

                val detailCtx = LocalContext.current
                val detailScope = rememberCoroutineScope()
                var trailerLoading by remember { mutableStateOf(false) }
                OutlinedButton(
                enabled = !trailerLoading,
                onClick = {
                val direct = listOfNotNull(item.trailerUrl, item.trailer)
                .firstOrNull { it.startsWith("http://") || it.startsWith("https://") }
                if (direct != null && !direct.contains("youtube.com") && !direct.contains("youtu.be")) {
                onPlay(direct, "${item.displayTitle()} (Trailer)")
                } else {
                detailScope.launch {
                trailerLoading = true
                try {
                val tok = detailCtx.getSharedPreferences("mbx_prefs", android.content.Context.MODE_PRIVATE).getString("token", "") ?: ""
                val res = ApiClient.api.getTrailer("Bearer $tok", item.id)
                val url = (res["url"] ?: res["stream_url"] ?: res["trailer_url"])?.toString().orEmpty()
                if (url.startsWith("http")) {
                onPlay(url, "${item.displayTitle()} (Trailer)")
                } else {
                Toast.makeText(detailCtx, "Trailer stream unavailable", Toast.LENGTH_SHORT).show()
                }
                } catch (e: Exception) {
                Toast.makeText(detailCtx, "Trailer error: ${e.message}", Toast.LENGTH_SHORT).show()
                } finally {
                trailerLoading = false
                }
                }
                }
                },
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.height(34.dp)
                ) {
                Icon(Icons.Default.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Trailer", fontSize = 12.sp)
                }
                }
                AsyncImage(
                model = item.displayPoster(),
                contentDescription = item.displayTitle(),
                contentScale = ContentScale.Crop,
                modifier = Modifier.clickable { showFullPoster = true }
                .width(104.dp)
                .aspectRatio(2f / 3f)
                .clip(RoundedCornerShape(10.dp))
                .border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(10.dp))
                )
                if (showFullPoster && !item.poster.isNullOrBlank()) {
                FullScreenPosterDialog(item.poster!!, item.title.orEmpty()) { showFullPoster = false }
                }
                }
                
                if (item.displayOverview().isNotBlank()) {
                Spacer(Modifier.height(12.dp))
                Text(item.displayOverview(), fontSize = 13.sp, color = Color(0xFFD1D5DB), lineHeight = 19.sp)
                }
                
                Spacer(Modifier.height(16.dp))
                val detailCtx = androidx.compose.ui.platform.LocalContext.current
                val epProgressMap = remember(item.id) {
                com.viphoster.moviebox.data.EpisodeProgressStore.getAll(detailCtx)
                .filterValues { it.mediaId == item.id }
                }
                val allEpsList = item.episodes ?: emptyList()
                val activeEp = remember(allEpsList, epProgressMap) {
                val inProg = allEpsList.firstOrNull { ep ->
                val p = epProgressMap[ep.id]
                p != null && !p.watched && p.positionSeconds > 15L
                }
                inProg ?: allEpsList.firstOrNull { ep -> epProgressMap[ep.id]?.watched != true }
                ?: allEpsList.firstOrNull()
                }
                val hasAnyProgress = epProgressMap.values.any { it.watched || it.positionSeconds > 15L }

                val ctaLabel = when {
                    allEpsList.isNotEmpty() && hasAnyProgress && activeEp != null ->
                        "Continue Ep ${activeEp.episode ?: 1}"
                    allEpsList.isNotEmpty() -> "Play Ep ${activeEp?.episode ?: 1}"
                    hasAnyProgress -> "Continue Watching"
                    else -> "Play"
                }
                val ctaFileId = activeEp?.id ?: item.playableFileId()
                val ctaTitle = if (activeEp != null) {
                    val epLbl = activeEp.title ?: activeEp.name ?: "Episode ${activeEp.episode ?: 1}"
                    "${item.displayTitle()} - $epLbl"
                } else item.displayTitle()

                Button(
                    onClick = { onPlay(ctaFileId, ctaTitle) },
                    colors = ButtonDefaults.buttonColors(containerColor = MbAccent, contentColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White)
                    Spacer(Modifier.width(6.dp))
                    Text(ctaLabel, fontFamily = MbFont, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                }

                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = onToggleWatched,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isWatched) Color(0xFF166534).copy(alpha = 0.45f) else Color.Transparent
                        ),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) { Text(if (isWatched) "✓ Watched" else "Watched", fontSize = 13.sp, color = Color.White) }

                    OutlinedButton(
                        onClick = onTogglePlan,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.outlinedButtonColors(
                            containerColor = if (isPlan) Color(0xFF1E3A8A).copy(alpha = 0.55f) else Color.Transparent
                        ),
                        modifier = Modifier.weight(1f).height(42.dp)
                    ) { Text(if (isPlan) "✓ Plan To Watch" else "Plan To Watch", fontSize = 13.sp, color = Color.White) }
                }
            }
        }


        val eps = item.episodes ?: emptyList()
        if (eps.isNotEmpty()) {
            val seasons = remember(eps) {
                eps.map { (it.season ?: 1).coerceAtLeast(1) }.distinct().sorted()
            }
            var selectedSeason by remember(item.id, seasons) {
                mutableStateOf(seasons.firstOrNull() ?: 1)
            }
            val seasonEps = remember(eps, selectedSeason, seasons) {
                if (seasons.size > 1) {
                    eps.filter { (it.season ?: 1).coerceAtLeast(1) == selectedSeason }
                        .sortedBy { it.episode ?: Int.MAX_VALUE }
                } else {
                    eps
                }
            }
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                if (seasons.size > 1) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        seasons.forEach { sNum ->
                            val isSelected = sNum == selectedSeason
                            val sCount = eps.count { (it.season ?: 1).coerceAtLeast(1) == sNum }
                            Surface(
                                onClick = { selectedSeason = sNum },
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) Color(0xFF2F5BEA) else Color(0xFF161B26),
                                border = BorderStroke(1.dp, if (isSelected) Color(0xFF4C74FF) else Color(0xFF262D3D))
                            ) {
                                Text(
                                    text = "Season $sNum",
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else Color(0xFF9AA3B8)
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                val epHeader = if (seasons.size > 1) "SEASON $selectedSeason EPISODES (${seasonEps.size})" else "EPISODES (${eps.size})"
                Text(epHeader, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Gray)
                Spacer(Modifier.height(8.dp))
                seasonEps.chunked(4).forEach { rowEps ->
                    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val epCtx = androidx.compose.ui.platform.LocalContext.current
                        val epProgressMap = remember(item.id) { com.viphoster.moviebox.data.EpisodeProgressStore.getAll(epCtx).filterValues { it.mediaId == item.id } }
                        val activeEp = remember(item.episodes, epProgressMap) { val l = item.episodes ?: emptyList(); l.firstOrNull { val p = epProgressMap[it.id]; p != null && !p.watched && p.positionSeconds > 15L } ?: l.firstOrNull { epProgressMap[it.id]?.watched != true } ?: l.firstOrNull() }
                        rowEps.forEachIndexed { idx, ep ->
                            val rawLabel = ep.title ?: ep.name ?: "E${ep.episode ?: (idx + 1)}"
                            val isEpWatched = epProgressMap[ep.id]?.watched == true
                            val isEpCurrent = activeEp?.id == ep.id && !isEpWatched
                            val btnLabel = if (isEpWatched) "✓ $rawLabel" else rawLabel
                            OutlinedButton(
                                onClick = { onPlay(ep.id, "${item.displayTitle()} - $rawLabel") },
                                shape = RoundedCornerShape(10.dp),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    when {
                                        isEpCurrent -> MbAccent
                                        isEpWatched -> MbBorder.copy(alpha = 0.5f)
                                        else -> MbBorder
                                    }
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = when {
                                        isEpCurrent -> MbAccent
                                        isEpWatched -> MbSurface.copy(alpha = 0.45f)
                                        else -> MbSurface
                                    },
                                    contentColor = if (isEpWatched) MbMuted else Color.White
                                ),
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                                modifier = Modifier.weight(1f).defaultMinSize(minHeight = 44.dp)
                            ) {
                                Text(
                                    btnLabel,
                                    fontFamily = MbFont,
                                    fontWeight = if (isEpCurrent) FontWeight.Bold else FontWeight.SemiBold,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (isEpWatched) MbMuted.copy(alpha = 0.7f) else Color.White
                                )
                            }
                        }
                        repeat(4 - rowEps.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        if (relatedItems.isNotEmpty()) {
            Column(modifier = Modifier.padding(top = 14.dp, bottom = 6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showCollectionScreen = true }
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isSeriesCat = item.category.equals("Series", ignoreCase = true) || item.category.equals("Anime", ignoreCase = true)
                    Text(
                        text = if (isSeriesCat) "RELATED SERIES" else "RELATED FILMS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Gray,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = ">",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.Gray
                    )
                }
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(relatedItems, key = { it.id }) { rel ->
                        Box(modifier = Modifier.width(114.dp)) {
                            MediaPosterCard(item = rel, onClick = { if (!rel.id.startsWith("tmdb_soon_")) onOpenRecommended(rel) })
                        }
                    }
                }
            }
        }

        if (recommended.isNotEmpty()) {
            Column(modifier = Modifier.padding(vertical = 14.dp)) {
                Text(
                    if (item.category.equals("Series", ignoreCase = true) || item.category.equals("Anime", ignoreCase = true)) "SIMILAR SERIES" else "SIMILAR FILMS",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.Gray,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(Modifier.height(10.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(recommended, key = { it.id }) { rec ->
                        Box(modifier = Modifier.width(114.dp)) {
                            MediaPosterCard(item = rec, onClick = { onOpenRecommended(rec) })
                        }
                    }
                }
            }
        }
        if (showCollectionScreen) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showCollectionScreen = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            val sortedCol = remember(collectionItems, collectionSortAsc) {
                if (collectionSortAsc) collectionItems else collectionItems.reversed()
            }
            val gridScroll = rememberScrollState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0F172A))
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 36.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "<",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { showCollectionScreen = false }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    Text(
                        text = collectionName.ifBlank { "Collection" },
                        color = Color.White,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
                    )
                    Text(
                        text = if (collectionSortAsc) "Oldest" else "Newest",
                        color = Color(0xFF38BDF8),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { collectionSortAsc = !collectionSortAsc }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(gridScroll)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    sortedCol.chunked(4).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { cItem ->
                                val soon = cItem.id.startsWith("tmdb_soon_")
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0xFF1E293B))
                                        .clickable {
                                            if (!soon) {
                                                showCollectionScreen = false
                                                if (cItem.id != item.id) onOpenRecommended(cItem)
                                            }
                                        }
                                ) {
                                    AsyncImage(
                                        model = cItem.displayPoster(),
                                        contentDescription = cItem.displayTitle(),
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    if (soon) {
                                        Text(
                                            text = "Soon",
                                            color = Color.Black,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier
                                                .align(Alignment.BottomStart)
                                                .padding(4.dp)
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(Color(0xFFF59E0B))
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                            repeat(4 - rowItems.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
            }
        }

@Composable
fun ProfileScreen(
    me: MeResponse,
    catalog: List<MediaItem>,
    profile: UserProfileData,
    onBack: () -> Unit,
    onSelectMedia: (MediaItem) -> Unit,
    onLogout: () -> Unit
) {
    BackHandler { onBack() }
    var tab by remember { mutableStateOf("Watching") }
    val listIds = when (tab) {
        "Watching" -> profile.watching
        "Watched" -> profile.watched
        else -> profile.planToWatch
    }
    val items = remember(listIds, catalog) { catalog.filter { listIds.contains(it.id) } }

    Column(modifier = Modifier.fillMaxSize().statusBarsPadding().padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
                Column {
                    Text(me.name ?: "User Profile", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text(me.email ?: (me.role ?: "Guest"), fontSize = 12.sp, color = Color.Gray)
                }
            }
            IconButton(onClick = onLogout) { Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = "Logout", tint = Color(0xFFEF4444)) }
        }
        Spacer(Modifier.height(12.dp))
        val pCtx = LocalContext.current
    val pMgr = remember { AppUpdateManager(pCtx) }
    var profileUpdate by remember { mutableStateOf<AppReleaseInfo?>(null) }
    profileUpdate?.let { UpdateAvailableDialog(release = it, manager = pMgr, onDismiss = { profileUpdate = null }) }
        AppVersionSection(manager = pMgr, onUpdateFound = { profileUpdate = it })
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Watching" to profile.watching.size, "Watched" to profile.watched.size, "Plan To Watch" to profile.planToWatch.size)
                .forEach { (label, count) ->
                    FilterChip(selected = tab == label, onClick = { tab = label }, label = { Text("$label ($count)", fontSize = 12.sp) })
                }
        }
        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No titles in $tab yet", color = Color.Gray, fontSize = 14.sp) }
        } else {
            LazyVerticalGrid(columns = GridCells.Fixed(2), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(items, key = { it.id }) { item -> MediaPosterCard(item = item, onClick = { onSelectMedia(item) }) }
            }
        }
    }
}


@Composable
fun AdminPanel(
    token: String,
    catalog: List<MediaItem>,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    val bearer = remember(token) { "Bearer $token" }

    val list = remember(catalog, search) {
        val q = search.trim()
        if (q.isEmpty()) catalog
        else catalog.filter { it.displayTitle().contains(q, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            ApiClient.api.adminSync(bearer)
                            Toast.makeText(context, "Drive sync started", Toast.LENGTH_SHORT).show()
                            onRefresh()
                        } catch (e: Exception) {
                            Toast.makeText(context, "Sync error: ${e.message}", Toast.LENGTH_SHORT).show()
                        } finally { busy = false }
                    }
                },
                modifier = Modifier.weight(1f)
            ) { Text("Sync Drive", fontSize = 12.sp) }

            OutlinedButton(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            ApiClient.api.adminPublicAll(bearer)
                            Toast.makeText(context, "All items set Public", Toast.LENGTH_SHORT).show()
                            onRefresh()
                        } catch (e: Exception) {
                            Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                        } finally { busy = false }
                    }
                }
            ) { Text("Public All", fontSize = 12.sp) }

            OutlinedButton(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            ApiClient.api.adminPrivateAll(bearer)
                            Toast.makeText(context, "All items set Private", Toast.LENGTH_SHORT).show()
                            onRefresh()
                        } catch (e: Exception) {
                            Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_SHORT).show()
                        } finally { busy = false }
                    }
                }
            ) { Text("Private All", fontSize = 12.sp) }
        }

        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            singleLine = true,
            placeholder = { Text("Filter admin items (${catalog.size})...", fontSize = 13.sp) },
            modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
        )

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(list, key = { "adm_" + it.id }) { item ->
                val isPub = item.public != false
                val is18 = item.isAdult == true
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF151920))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.displayTitle(),
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${item.category ?: "Media"} • ${if (isPub) "Public" else "Private"}${if (is18) " • 18+" else ""}",
                            color = Color.White.copy(alpha = 0.65f),
                            fontSize = 11.sp
                        )
                    }
                    FilterChip(
                        selected = isPub,
                        onClick = {
                            scope.launch {
                                try {
                                    ApiClient.api.setMediaVisibility(
                                        bearer,
                                        item.playableFileId(),
                                        mapOf("public" to !isPub)
                                    )
                                    onRefresh()
                                } catch (_: Exception) {}
                            }
                        },
                        label = { Text(if (isPub) "Public" else "Private", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = is18,
                        onClick = {
                            scope.launch {
                                try {
                                    ApiClient.api.setMediaAdult(
                                        bearer,
                                        item.playableFileId(),
                                        mapOf("is_adult" to !is18)
                                    )
                                    onRefresh()
                                } catch (_: Exception) {}
                            }
                        },
                        label = { Text("18+", fontSize = 11.sp) }
                    )
                }
            }
        }
    }
}


@Composable
fun FullScreenPosterDialog(posterUrl: String, title: String, onDismiss: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var isPortraitPoster by remember { mutableStateOf(true) }
    val state = rememberTransformableState { z, p, _ ->
        scale = (scale * z).coerceIn(1f, 5f)
        offset = if (scale > 1f) offset + p else Offset.Zero
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable { if (scale <= 1.05f) onDismiss() }
                .transformable(state),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = ImageRequest.Builder(ctx)
                    .data(posterUrl)
                    .size(Size.ORIGINAL)
                    .crossfade(true)
                    .listener(onSuccess = { _, result ->
                        val d = result.drawable
                        if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                            isPortraitPoster = d.intrinsicHeight >= d.intrinsicWidth
                        }
                    })
                    .build(),
                contentDescription = title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    )
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color.White
                )
            }
        }
    }
}
