package com.viphoster.moviebox.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.viphoster.moviebox.data.ApiClient
import com.viphoster.moviebox.data.EpisodeProgressStore
import dev.jdtech.mpv.MPVLib
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

private data class MpvTrack(val id: Int, val type: String, val title: String, val lang: String)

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
    val controller = WindowCompat.getInsetsController(win, win.decorView)
    if (fullscreen) {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        controller.show(WindowInsetsCompat.Type.systemBars())
    }
}

private fun formatMpvTime(seconds: Double): String {
    val total = seconds.toLong().coerceAtLeast(0L)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) String.format("%d:%02d:%02d", h, m, s) else String.format("%02d:%02d", m, s)
}
@Composable
fun VideoPlayerScreen(title: String, fileId: String, token: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }

    var isFullscreen by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isPaused by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var positionSec by remember { mutableDoubleStateOf(0.0) }
    var durationSec by remember { mutableDoubleStateOf(0.0) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubTargetSec by remember { mutableDoubleStateOf(0.0) }
    var hwDecode by remember { mutableStateOf(true) }
    var aspectMode by remember { mutableIntStateOf(0) }
    var isFastForward2x by remember { mutableStateOf(false) }
    var hudText by remember { mutableStateOf<String?>(null) }
    var hudNonce by remember { mutableIntStateOf(0) }
    var audioTracks by remember { mutableStateOf<List<MpvTrack>>(emptyList()) }
    var subTracks by remember { mutableStateOf<List<MpvTrack>>(emptyList()) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var showSubDialog by remember { mutableStateOf(false) }
    var directUrl by remember(fileId) { mutableStateOf<String?>(null) }
    var directDriveToken by remember(fileId) { mutableStateOf<String?>(null) }
    var ticketResolved by remember(fileId) { mutableStateOf(false) }
    var mpvReady by remember { mutableStateOf(false) }
    var fileLoaded by remember { mutableStateOf(false) }

    val savedStartSec = remember(fileId) {
        val saved = EpisodeProgressStore.getEpisode(context, fileId)
        if (saved != null && !saved.watched && saved.positionSeconds > 0L) saved.positionSeconds.toDouble() else 0.0
    }

    LaunchedEffect(Unit) { setLandscapeFullscreen(activity, true) }
    val handleExit: () -> Unit = { setLandscapeFullscreen(activity, false); onClose() }
    BackHandler { if (isLocked) controlsVisible = true else handleExit() }

    LaunchedEffect(fileId) {
        ticketResolved = false; directUrl = null; directDriveToken = null; isBuffering = true
        withContext(Dispatchers.IO) {
            try {
                val req = Request.Builder().url("${ApiClient.BASE_URL}/api/stream-ticket/$fileId")
                    .header("Authorization", "Bearer $token").build()
                ApiClient.okHttp.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        val u = json.optString("url", ""); val at = json.optString("access_token", "")
                        if (u.isNotBlank() && at.isNotBlank()) { directUrl = u; directDriveToken = at }
                    }
                }
            } catch (_: Exception) {
            } finally { ticketResolved = true }
        }
    }

    val activeUrl = remember(ticketResolved, directUrl, fileId, token) {
        if (!ticketResolved) null else directUrl ?: "${ApiClient.BASE_URL}/stream/$fileId?token=${Uri.encode(token)}"
    }

    DisposableEffect(Unit) {
        MPVLib.create(context.applicationContext)
        MPVLib.setOptionString("profile", "fast")
        MPVLib.setOptionString("vo", "gpu")
        MPVLib.setOptionString("gpu-context", "android")
        MPVLib.setOptionString("opengl-es", "yes")
        MPVLib.setOptionString("hwdec", "auto-safe")
        MPVLib.setOptionString("hwdec-codecs", "all")
        MPVLib.setOptionString("ao", "audiotrack,opensles")
        MPVLib.setOptionString("cache", "yes")
        MPVLib.setOptionString("demuxer-max-bytes", "67108864")
        MPVLib.setOptionString("keep-open", "yes")
        MPVLib.init()
        val observer = object : MPVLib.EventObserver {
            override fun eventProperty(property: String) {}
            override fun eventProperty(property: String, value: Long) {
                if (property == "time-pos" && !isScrubbing) positionSec = value.toDouble()
                if (property == "duration") durationSec = value.toDouble()
            }
            override fun eventProperty(property: String, value: Double) {
                if (property == "time-pos" && !isScrubbing) positionSec = value
                if (property == "duration") durationSec = value
            }
            override fun eventProperty(property: String, value: Boolean) {
                if (property == "pause") isPaused = value
                if (property == "paused-for-cache") isBuffering = value
            }
            override fun eventProperty(property: String, value: String) {}
            override fun event(eventId: Int) {
                if (eventId == MPVLib.mpvEventId.MPV_EVENT_FILE_LOADED) {
                    isBuffering = false; fileLoaded = true
                    if (savedStartSec > 2.0) MPVLib.command(arrayOf("seek", savedStartSec.toString(), "absolute"))
                    val count = MPVLib.getPropertyInt("track-list/count") ?: 0
                    val audios = mutableListOf<MpvTrack>(); val subs = mutableListOf<MpvTrack>()
                    for (i in 0 until count) {
                        val tType = MPVLib.getPropertyString("track-list/$i/type") ?: continue
                        val tId = MPVLib.getPropertyInt("track-list/$i/id") ?: continue
                        val tTitle = MPVLib.getPropertyString("track-list/$i/title") ?: ""
                        val tLang = MPVLib.getPropertyString("track-list/$i/lang") ?: ""
                        val label = listOf(tTitle, tLang).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { "Track $tId" }
                        if (tType == "audio") audios.add(MpvTrack(tId, "audio", label, tLang))
                        if (tType == "sub") subs.add(MpvTrack(tId, "sub", label, tLang))
                    }
                    audioTracks = audios; subTracks = subs
                } else if (eventId == MPVLib.mpvEventId.MPV_EVENT_PLAYBACK_RESTART) isBuffering = false
            }
        }
        MPVLib.addObserver(observer)
        MPVLib.observeProperty("time-pos", MPVLib.mpvFormat.MPV_FORMAT_DOUBLE)
        MPVLib.observeProperty("duration", MPVLib.mpvFormat.MPV_FORMAT_DOUBLE)
        MPVLib.observeProperty("pause", MPVLib.mpvFormat.MPV_FORMAT_FLAG)
        MPVLib.observeProperty("paused-for-cache", MPVLib.mpvFormat.MPV_FORMAT_FLAG)
        mpvReady = true
        onDispose { try { MPVLib.removeObserver(observer); MPVLib.destroy() } catch (_: Exception) {} }
    }

    LaunchedEffect(mpvReady, activeUrl, directDriveToken) {
        val url = activeUrl ?: return@LaunchedEffect
        if (!mpvReady) return@LaunchedEffect
        fileLoaded = false; isBuffering = true
        MPVLib.setOptionString("http-header-fields", "Authorization: Bearer ${directDriveToken ?: token}")
        MPVLib.command(arrayOf("loadfile", url, "replace"))
        MPVLib.setPropertyBoolean("pause", false)
    }

    LaunchedEffect(fileId, fileLoaded) {
        while (true) {
            delay(5_000L)
            if (fileLoaded && !isPaused && positionSec > 1.0) {
                EpisodeProgressStore.saveProgress(context, fileId, positionSec.toLong(), durationSec.toLong())
            }
        }
    }
    LaunchedEffect(hudNonce) { if (hudText != null) { delay(1_200L); hudText = null } }
    LaunchedEffect(controlsVisible, isPaused, isLocked) {
        if (controlsVisible && !isPaused && !isLocked) { delay(4_000L); controlsVisible = false }
    }
    fun showHud(msg: String) { hudText = msg; hudNonce++ }
    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            factory = { ctx ->
                SurfaceView(ctx).apply {
                    holder.addCallback(object : SurfaceHolder.Callback {
                        override fun surfaceCreated(h: SurfaceHolder) { MPVLib.attachSurface(h.surface) }
                        override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, ht: Int) { MPVLib.setPropertyString("android-surface-size", "${w}x${ht}") }
                        override fun surfaceDestroyed(h: SurfaceHolder) { MPVLib.detachSurface() }
                    })
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        Box(
            modifier = Modifier.fillMaxSize()
                .pointerInput(isLocked) {
                    detectTapGestures(
                        onTap = { controlsVisible = !controlsVisible },
                        onDoubleTap = { offset ->
                            if (isLocked) return@detectTapGestures
                            val w = size.width.toFloat().coerceAtLeast(1f)
                            if (offset.x < w * 0.4f) { MPVLib.command(arrayOf("seek", "-10", "relative")); showHud("⏪ -10s") }
                            else if (offset.x > w * 0.6f) { MPVLib.command(arrayOf("seek", "10", "relative")); showHud("⏩ +10s") }
                            else { val p = !isPaused; MPVLib.setPropertyBoolean("pause", p); showHud(if (p) "Paused" else "Playing") }
                        },
                        onLongPress = { if (!isLocked) { isFastForward2x = true; MPVLib.setPropertyDouble("speed", 2.0) } },
                        onPress = { tryAwaitRelease(); if (isFastForward2x) { isFastForward2x = false; MPVLib.setPropertyDouble("speed", 1.0) } }
                    )
                }
                .pointerInput(isLocked) {
                    if (isLocked) return@pointerInput
                    var mode = 0; var sx = 0f; var sy = 0f; var sb = 0.5f; var sv = 0; var ss = 0.0
                    detectDragGestures(
                        onDragStart = { o ->
                            mode = 0; sx = o.x; sy = o.y
                            sb = (activity?.window?.attributes?.screenBrightness ?: 0.5f).let { if (it < 0f) 0.5f else it }
                            sv = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC); ss = positionSec
                        },
                        onDrag = { ch, _ ->
                            ch.consume()
                            val dx = ch.position.x - sx; val dy = ch.position.y - sy
                            val w = size.width.toFloat().coerceAtLeast(1f); val h = size.height.toFloat().coerceAtLeast(1f)
                            if (mode == 0 && (abs(dx) > 18f || abs(dy) > 18f)) mode = if (abs(dx) > abs(dy)) 3 else if (sx < w / 2f) 1 else 2
                            when (mode) {
                                1 -> {
                                    val nb = (sb - dy / (h * 0.65f)).coerceIn(0.01f, 1.0f)
                                    activity?.window?.let { win -> val lp = win.attributes; lp.screenBrightness = nb; win.attributes = lp }
                                    showHud("☀ Brightness ${(nb * 100).roundToInt()}%")
                                }
                                2 -> {
                                    val mv = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                                    val nv = (sv + ((-dy / (h * 0.65f)) * mv).roundToInt()).coerceIn(0, mv)
                                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, nv, 0)
                                    showHud("🔊 Volume ${((nv.toFloat() / mv) * 100).roundToInt()}%")
                                }
                                3 -> if (durationSec > 0.0) {
                                    isScrubbing = true; val sd = (dx / w) * 120.0
                                    scrubTargetSec = (ss + sd).coerceIn(0.0, durationSec)
                                    showHud("${formatMpvTime(scrubTargetSec)} (${if (sd >= 0) "+" else ""}${sd.roundToInt()}s)")
                                }
                            }
                        },
                        onDragEnd = { if (mode == 3 && isScrubbing) { MPVLib.command(arrayOf("seek", scrubTargetSec.toString(), "absolute")); positionSec = scrubTargetSec; isScrubbing = false }; mode = 0 },
                        onDragCancel = { isScrubbing = false; mode = 0 }
                    )
                }
        )
        if (isFastForward2x) {
            Surface(color = Color.Black.copy(alpha = 0.78f), shape = RoundedCornerShape(20.dp), modifier = Modifier.align(Alignment.TopCenter).padding(top = 24.dp)) {
                Text("2.0x ⏩", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
        }
        hudText?.let { text ->
            Surface(color = Color.Black.copy(alpha = 0.78f), shape = RoundedCornerShape(14.dp), modifier = Modifier.align(Alignment.Center)) {
                Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
            }
        }
        if (isBuffering && hudText == null) CircularProgressIndicator(color = Color.White, modifier = Modifier.align(Alignment.Center))
        if (isLocked && controlsVisible) {
            IconButton(onClick = { isLocked = false }, modifier = Modifier.align(Alignment.TopStart).padding(16.dp).background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(12.dp))) {
                Icon(Icons.Default.Lock, contentDescription = "Unlock", tint = Color.White)
            }
        }
        if (controlsVisible && !isLocked) {
            Row(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter).background(Color.Black.copy(alpha = 0.62f)).padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = handleExit) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White) }
                Text(title, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = { hwDecode = !hwDecode; MPVLib.setPropertyString("hwdec", if (hwDecode) "auto-safe" else "no"); showHud(if (hwDecode) "HW Decoder" else "SW Decoder") }) {
                    Text(if (hwDecode) "HW" else "SW", color = Color(0xFF64B5F6), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
                IconButton(onClick = { showAudioDialog = true }) { Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = "Audio", tint = Color.White) }
                IconButton(onClick = { showSubDialog = true }) { Icon(Icons.Default.Subtitles, contentDescription = "Subtitles", tint = Color.White) }
            }
            Row(modifier = Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(36.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { MPVLib.command(arrayOf("seek", "-10", "relative")) }, modifier = Modifier.size(52.dp)) { Icon(Icons.Default.Replay10, contentDescription = "-10s", tint = Color.White, modifier = Modifier.size(36.dp)) }
                FilledIconButton(onClick = { MPVLib.setPropertyBoolean("pause", !isPaused) }, colors = IconButtonDefaults.filledIconButtonColors(containerColor = Color.White), modifier = Modifier.size(64.dp)) {
                    Icon(if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = "Play/Pause", tint = Color.Black, modifier = Modifier.size(36.dp))
                }
                IconButton(onClick = { MPVLib.command(arrayOf("seek", "10", "relative")) }, modifier = Modifier.size(52.dp)) { Icon(Icons.Default.Forward10, contentDescription = "+10s", tint = Color.White, modifier = Modifier.size(36.dp)) }
            }
            Column(modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter).background(Color.Black.copy(alpha = 0.62f)).padding(horizontal = 12.dp, vertical = 6.dp)) {
                val activePos = if (isScrubbing) scrubTargetSec else positionSec
                val maxDur = durationSec.coerceAtLeast(1.0)
                Slider(value = (activePos / maxDur).toFloat().coerceIn(0f, 1f), onValueChange = { isScrubbing = true; scrubTargetSec = it * maxDur }, onValueChangeFinished = { MPVLib.command(arrayOf("seek", scrubTargetSec.toString(), "absolute")); positionSec = scrubTargetSec; isScrubbing = false }, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${formatMpvTime(activePos)} / ${formatMpvTime(durationSec)}", color = Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    IconButton(onClick = { isLocked = true }) { Icon(Icons.Default.LockOpen, contentDescription = "Lock", tint = Color.White) }
                    IconButton(onClick = {
                        aspectMode = (aspectMode + 1) % 3
                        when (aspectMode) {
                            0 -> { MPVLib.setPropertyDouble("panscan", 0.0); MPVLib.setPropertyString("video-aspect-override", "-1"); showHud("Fit") }
                            1 -> { MPVLib.setPropertyString("video-aspect-override", "-1"); MPVLib.setPropertyDouble("panscan", 1.0); showHud("Crop") }
                            2 -> { MPVLib.setPropertyDouble("panscan", 0.0); MPVLib.setPropertyString("video-aspect-override", "16:9"); showHud("Stretch") }
                        }
                    }) { Icon(Icons.Default.AspectRatio, contentDescription = "Aspect", tint = Color.White) }
                    IconButton(onClick = { isFullscreen = !isFullscreen; setLandscapeFullscreen(activity, isFullscreen) }) {
                        Icon(if (isFullscreen) Icons.Default.FullscreenExit else Icons.Default.Fullscreen, contentDescription = "Orientation", tint = Color.White)
                    }
                }
            }
        }
        if (showAudioDialog) {
            AlertDialog(onDismissRequest = { showAudioDialog = false }, title = { Text("Audio Track") }, text = {
                Column { if (audioTracks.isEmpty()) Text("Default Audio Track") else audioTracks.forEach { tr -> TextButton(onClick = { MPVLib.setPropertyInt("aid", tr.id); showHud("Audio: ${tr.title}"); showAudioDialog = false }, modifier = Modifier.fillMaxWidth()) { Text(tr.title, modifier = Modifier.fillMaxWidth()) } } }
            }, confirmButton = { TextButton(onClick = { showAudioDialog = false }) { Text("Close") } })
        }
        if (showSubDialog) {
            AlertDialog(onDismissRequest = { showSubDialog = false }, title = { Text("Subtitles") }, text = {
                Column {
                    TextButton(onClick = { MPVLib.setPropertyString("sid", "no"); showHud("Subtitles: Off"); showSubDialog = false }, modifier = Modifier.fillMaxWidth()) { Text("Disable Subtitles", modifier = Modifier.fillMaxWidth()) }
                    subTracks.forEach { tr -> TextButton(onClick = { MPVLib.setPropertyInt("sid", tr.id); showHud("Subtitles: ${tr.title}"); showSubDialog = false }, modifier = Modifier.fillMaxWidth()) { Text(tr.title, modifier = Modifier.fillMaxWidth()) } }
                }
            }, confirmButton = { TextButton(onClick = { showSubDialog = false }) { Text("Close") } })
        }
    }
}
