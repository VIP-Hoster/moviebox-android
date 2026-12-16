package com.viphoster.moviebox.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import android.os.Build
import com.viphoster.moviebox.data.EpisodeProgressStore
import kotlinx.coroutines.delay
import android.view.WindowManager
import androidx.compose.material.icons.filled.AspectRatio
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.viphoster.moviebox.data.ApiClient
import okhttp3.OkHttpClient

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun setLandscapeFullscreen(activity: Activity?, fullscreen: Boolean) {
    val win = activity?.window ?: return
    WindowCompat.setDecorFitsSystemWindows(win, false)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val lp = win.attributes
        lp.layoutInDisplayCutoutMode = if (fullscreen) {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        } else {
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
        }
        win.attributes = lp
    }
    val act = activity ?: return
    val window = act.window ?: return
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    if (fullscreen) {
        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
        act.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}

@OptIn(UnstableApi::class)
@Composable
fun VideoPlayerScreen(
    title: String,
    fileId: String,
    token: String,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    var resizeModeIndex by remember { mutableStateOf(0) }
    var isFullscreen by remember { mutableStateOf(false) }

    val savedStartMs = remember(fileId) {
        val saved = EpisodeProgressStore.getEpisode(context, fileId)
        if (saved != null && !saved.watched && saved.positionSeconds > 0L) {
            saved.positionSeconds * 1000L
        } else {
            0L
        }
    }

    val handleExit: () -> Unit = {
        if (isFullscreen) {
            isFullscreen = false
            setLandscapeFullscreen(activity, false)
        } else {
            setLandscapeFullscreen(activity, false)
            onClose()
        }
    }

    BackHandler { handleExit() }

    var playerError by remember(fileId) { mutableStateOf<String?>(null) }
    var isBuffering by remember(fileId) { mutableStateOf(true) }
    var retryNonce by remember(fileId) { mutableStateOf(0) }

    var directUrl by remember(fileId, retryNonce) { mutableStateOf<String?>(null) }
    var directDriveToken by remember(fileId, retryNonce) { mutableStateOf<String?>(null) }
    var ticketResolved by remember(fileId, retryNonce) { mutableStateOf(false) }

    LaunchedEffect(fileId, token, retryNonce) {
        ticketResolved = false
        directUrl = null
        directDriveToken = null
        withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder()
                    .url("${ApiClient.BASE_URL}/api/stream-ticket/$fileId")
                    .header("Authorization", "Bearer $token")
                    .build()
                ApiClient.okHttp.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val bodyStr = resp.body?.string().orEmpty()
                        val json = JSONObject(bodyStr)
                        val u = json.optString("url", "")
                        val at = json.optString("access_token", "")
                        if (u.isNotBlank() && at.isNotBlank()) {
                            directUrl = u
                            directDriveToken = at
                        }
                    }
                }
            } catch (_: Exception) {
            } finally {
                ticketResolved = true
            }
        }
    }

    val activeUrl = remember(ticketResolved, directUrl, fileId, token, retryNonce) {
        if (!ticketResolved) null
        else directUrl ?: run {
            val encodedTok = Uri.encode(token)
            "${ApiClient.BASE_URL}/stream/$fileId?token=$encodedTok"
        }
    }

    val exoPlayer = remember(fileId, retryNonce) {
        val authClient = ApiClient.okHttp.newBuilder()
            .addInterceptor { chain ->
                val activeBearer = directDriveToken ?: token
                val req = chain.request().newBuilder()
                    .header("Authorization", "Bearer $activeBearer")
                    .build()
                chain.proceed(req)
            }
            .build()
        val dataSourceFactory = OkHttpDataSource.Factory(authClient)
        val extractorsFactory = DefaultExtractorsFactory()
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000, // minBufferMs
                45_000, // maxBufferMs
                150,    // bufferForPlaybackMs (fast start with full keyframe)
                400     // bufferForPlaybackAfterRebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
        val trackSelector = DefaultTrackSelector(context).apply {
            setParameters(
                buildUponParameters()
                    .setMaxAudioChannelCount(2)
                    .setExceedAudioConstraintsIfNecessary(true)
                    .setExceedRendererCapabilitiesIfNecessary(true)
                    .setAllowAudioMixedMimeTypeAdaptiveness(true)
                    .setAllowAudioMixedSampleRateAdaptiveness(true)
            )
        }
        ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory, extractorsFactory))
            .setLoadControl(loadControl)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onTracksChanged(tracks: Tracks) {
                        val hasAudio = tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO }
                        val hasSupportedAudio = tracks.groups.any {
                            it.type == C.TRACK_TYPE_AUDIO && it.isSupported
                        }
                        if (hasAudio && !hasSupportedAudio) {
                            trackSelector.setParameters(
                                trackSelector.buildUponParameters()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                            )
                        }
                    }
                    override fun onPlaybackStateChanged(state: Int) {
                        isBuffering = (state == Player.STATE_BUFFERING)
                        if (state == Player.STATE_READY) {
                            playerError = null
                            if (playWhenReady && !isPlaying) play()
                        }
                    }
                    override fun onPlayerError(error: PlaybackException) {
                        isBuffering = false
                        val causeMsg = error.cause?.message?.take(120) ?: error.message ?: ""
                        playerError = "${error.errorCodeName}: $causeMsg"
                    }
                })
                playWhenReady = true
            }
    }

    LaunchedEffect(exoPlayer, activeUrl, savedStartMs) {
        val urlToPlay = activeUrl ?: return@LaunchedEffect
        val mediaItem = ExoMediaItem.fromUri(urlToPlay)
        if (savedStartMs > 0L) {
            exoPlayer.setMediaItem(mediaItem, savedStartMs)
        } else {
            exoPlayer.setMediaItem(mediaItem)
        }
        exoPlayer.prepare()
    }

    LaunchedEffect(exoPlayer, fileId) {
        while (true) {
            delay(5_000L)
            if (exoPlayer.isPlaying) {
                val posSec = (exoPlayer.currentPosition / 1000L).coerceAtLeast(0L)
                val durSec = (exoPlayer.duration.coerceAtLeast(0L) / 1000L)
                EpisodeProgressStore.savePlaybackProgress(
                    context = context,
                    episodeId = fileId,
                    positionSeconds = posSec,
                    durationSeconds = durSec
                )
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            val posSec = (exoPlayer.currentPosition / 1000L).coerceAtLeast(0L)
            val durSec = (exoPlayer.duration.coerceAtLeast(0L) / 1000L)
            EpisodeProgressStore.savePlaybackProgress(
                context = context,
                episodeId = fileId,
                positionSeconds = posSec,
                durationSeconds = durSec
            )
            setLandscapeFullscreen(activity, false)
            exoPlayer.release()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .then(if (isFullscreen) Modifier else Modifier.let { if (!isFullscreen) it.systemBarsPadding() else it })
    ) {
        if (!isFullscreen) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = handleExit) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Text(
                    text = title,
                    color = Color.White,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        isFullscreen = true
                        setLandscapeFullscreen(activity, true)
                    },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(
                        Icons.Default.Fullscreen,
                        contentDescription = "Fullscreen",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Fullscreen", fontSize = 12.sp)
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentAlignment = Alignment.Center
        ) {
            val resizeModes = listOf(
                AspectRatioFrameLayout.RESIZE_MODE_FIT,
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
                AspectRatioFrameLayout.RESIZE_MODE_FILL
            )
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                    fitsSystemWindows = false
                        player = exoPlayer
                        useController = true
                        setShowSubtitleButton(true)
                        setFullscreenButtonClickListener { full ->
                            isFullscreen = full
                            setLandscapeFullscreen(activity, full)
                        }
                    
                        resizeMode = resizeModes[resizeModeIndex]
                    }
                },
                update = { view ->
                    if (view.player !== exoPlayer) view.player = exoPlayer
                    view.resizeMode = resizeModes[resizeModeIndex]
                },
                modifier = Modifier.fillMaxSize()
            )

            if (isFullscreen) {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                ) {
                    IconButton(
                        onClick = { resizeModeIndex = (resizeModeIndex + 1) % 3 }
                    ) {
                        Icon(
                            Icons.Default.AspectRatio,
                            contentDescription = "Aspect Ratio",
                            tint = Color.White.copy(alpha = 0.85f)
                        )
                    }
                    IconButton(
                        onClick = {
                            isFullscreen = false
                            resizeModeIndex = 0
                            setLandscapeFullscreen(activity, false)
                        }
                    ) {
                        Icon(
                            Icons.Default.FullscreenExit,
                            contentDescription = "Exit Fullscreen",
                            tint = Color.White.copy(alpha = 0.85f)
                        )
                    }
                }
            }
        }
    }
}
