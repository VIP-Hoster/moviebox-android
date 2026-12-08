package com.viphoster.moviebox

import android.content.*
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.*
import org.json.JSONObject
import java.io.*
import java.net.*
import java.text.SimpleDateFormat
import java.util.*

const val VERSION_JSON_URL = "https://raw.githubusercontent.com/VIP-Hoster/moviebox-android/main/version.json"

data class AppReleaseInfo(val versionCode: Long, val versionName: String, val releaseDate: String, val url: String, val notes: String, val force: Boolean)

class AppUpdateManager(private val context: Context) {
    private val prefs = context.getSharedPreferences("moviebox_updater", Context.MODE_PRIVATE)
    fun installedVersionName(): String = try { context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.0.0" } catch (_: Exception) { "1.0.0" }
    fun installedVersionCode(): Long = try {
        val p = context.packageManager.getPackageInfo(context.packageName, 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) p.longVersionCode else @Suppress("DEPRECATION") p.versionCode.toLong()
    } catch (_: Exception) { 1L }
    fun getCachedRelease(): AppReleaseInfo? = prefs.getString("cached_json", null)?.let { parseJson(it) }
    fun getLastCheckedMillis(): Long = prefs.getLong("last_checked_ms", 0L)
    fun formatLastChecked(ts: Long): String = if (ts <= 0L) "Never" else SimpleDateFormat("MMM d, yyyy 'at' h:mm a", Locale.US).format(Date(ts))
    fun formatReleaseDate(raw: String): String = try {
        if (raw.isBlank()) "" else SimpleDateFormat("MMM d, yyyy", Locale.US).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(raw.trim())!!)
    } catch (_: Exception) { raw }

    private fun parseJson(raw: String): AppReleaseInfo? = try {
        val o = JSONObject(raw)
        val vc = o.optLong("versionCode", -1L); val vn = o.optString("versionName", "").trim(); val u = o.optString("url", "").trim()
        if (vc <= 0L || vn.isEmpty() || u.isEmpty()) null
        else AppReleaseInfo(vc, vn, o.optString("releaseDate", "").trim(), u, o.optString("notes", "Bug fixes and improvements.").trim(), o.optBoolean("force", false))
    } catch (_: Exception) { null }

    suspend fun fetchLatestRelease(): Result<AppReleaseInfo> = withContext(Dispatchers.IO) {
        var c: HttpURLConnection? = null
        try {
            c = (URL(VERSION_JSON_URL).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 8000; setRequestProperty("Cache-Control", "no-cache") }
            if (c.responseCode !in 200..299) return@withContext Result.failure(Exception("HTTP ${c.responseCode}"))
            val body = c.inputStream.bufferedReader().use { it.readText() }
            val parsed = parseJson(body) ?: return@withContext Result.failure(Exception("Invalid JSON"))
            prefs.edit().putString("cached_json", body).putLong("last_checked_ms", System.currentTimeMillis()).apply()
            Result.success(parsed)
        } catch (e: Exception) { Result.failure(e) } finally { c?.disconnect() }
    }

    suspend fun downloadApk(apkUrl: String, onProgress: (Float, String) -> Unit): Result<File> = withContext(Dispatchers.IO) {
        var c: HttpURLConnection? = null
        try {
            val file = File(File(context.cacheDir, "updates").apply { mkdirs() }, "MovieBoxCloud-update.apk").apply { if (exists()) delete() }
            c = (URL(apkUrl).openConnection() as HttpURLConnection).apply { connectTimeout = 15000; readTimeout = 30000; instanceFollowRedirects = true }
            if (c.responseCode !in 200..299) return@withContext Result.failure(Exception("Download failed (${c.responseCode})"))
            val total = c.contentLengthLong; var done = 0L
            c.inputStream.use { inp -> FileOutputStream(file).use { out ->
                val buf = ByteArray(8192); var r: Int
                while (inp.read(buf).also { r = it } != -1) {
                    out.write(buf, 0, r); done += r
                    val mbD = String.format(Locale.US, "%.1f", done / 1048576f)
                    if (total > 0L) {
                        val p = (done.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                        val mbT = String.format(Locale.US, "%.1f", total / 1048576f)
                        withContext(Dispatchers.Main) { onProgress(p, "$mbD MB / $mbT MB (${(p * 100).toInt()}%)") }
                    } else withContext(Dispatchers.Main) { onProgress(-1f, "$mbD MB downloaded...") }
                }
            }}
            Result.success(file)
        } catch (e: Exception) { Result.failure(e) } finally { c?.disconnect() }
    }

    fun canInstallPackages(): Boolean = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.packageManager.canRequestPackageInstalls() else true
    fun openUnknownAppSourcesSettings() { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    fun launchInstaller(apkFile: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", apkFile)
        context.startActivity(Intent(Intent.ACTION_VIEW).apply { setDataAndType(uri, "application/vnd.android.package-archive"); addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION) })
    }
}

@Composable
fun UpdateAvailableDialog(release: AppReleaseInfo, manager: AppUpdateManager, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var label by remember { mutableStateOf("") }
    var err by remember { mutableStateOf<String?>(null) }
    var needPerm by remember { mutableStateOf(false) }
    var apk by remember { mutableStateOf<File?>(null) }

    fun install(f: File) { if (manager.canInstallPackages()) { needPerm = false; manager.launchInstaller(f) } else { apk = f; needPerm = true } }

    AlertDialog(
        onDismissRequest = { if (!release.force && !downloading) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !release.force && !downloading, dismissOnClickOutside = !release.force && !downloading),
        containerColor = Color(0xFF161B26),
        title = {
            Column {
                Text("Update available", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.height(4.dp))
                val d = manager.formatReleaseDate(release.releaseDate)
                Text(if (d.isNotEmpty()) "Version ${release.versionName} • $d" else "Version ${release.versionName}", fontSize = 12.sp, color = Color(0xFF6B93FF))
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(release.notes, fontSize = 13.sp, color = Color(0xFFB8C0D4))
                if (downloading) {
                    if (progress >= 0f) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(6.dp), color = Color(0xFF2F5BEA))
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(6.dp), color = Color(0xFF2F5BEA))
                    Text(label, fontSize = 11.sp, color = Color(0xFF8A92A6))
                }
                if (needPerm) Text("Enable \"Install unknown apps\" in Settings, then tap Install.", fontSize = 12.sp, color = Color(0xFFFBBF24))
                err?.let { Text(it, fontSize = 12.sp, color = Color(0xFFEF4444)) }
            }
        },
        confirmButton = {
            if (needPerm && apk != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { manager.openUnknownAppSourcesSettings() }) { Text("Settings", fontSize = 12.sp) }
                    Button(onClick = { apk?.let { install(it) } }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2F5BEA))) { Text("Install", fontSize = 12.sp) }
                }
            } else {
                Button(enabled = !downloading, onClick = {
                    err = null; downloading = true; progress = 0f; label = "Starting..."
                    scope.launch {
                        val r = manager.downloadApk(release.url) { p, l -> progress = p; label = l }
                        downloading = false
                        r.onSuccess { install(it) }.onFailure { err = it.message ?: "Download failed" }
                    }
                }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2F5BEA))) {
                    Text(if (downloading) "Downloading..." else "Update", fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = { if (!release.force && !downloading) TextButton(onClick = onDismiss) { Text("Later", color = Color(0xFF9AA3B8)) } }
    )
}

@Composable
fun AppVersionSection(manager: AppUpdateManager, onUpdateFound: (AppReleaseInfo) -> Unit) {
    val scope = rememberCoroutineScope()
    var cached by remember { mutableStateOf(manager.getCachedRelease()) }
    var lastChk by remember { mutableStateOf(manager.formatLastChecked(manager.getLastCheckedMillis())) }
    var checking by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var msgColor by remember { mutableStateOf(Color(0xFF9AA3B8)) }
    val curName = remember { manager.installedVersionName() }
    val curCode = remember { manager.installedVersionCode() }

    Surface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = Color(0xFF161B26), border = BorderStroke(1.dp, Color(0xFF262D3D))) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("App version", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Button(enabled = !checking, onClick = {
                    checking = true; msg = null
                    scope.launch {
                        val res = manager.fetchLatestRelease()
                        checking = false; lastChk = manager.formatLastChecked(manager.getLastCheckedMillis())
                        res.onSuccess { rel ->
                            cached = rel
                            if (rel.versionCode > curCode) { msg = "Version ${rel.versionName} available"; msgColor = Color(0xFF6B93FF); onUpdateFound(rel) }
                            else { msg = "You're up to date"; msgColor = Color(0xFF34D399) }
                        }.onFailure { msg = "Check failed (offline or timeout)"; msgColor = Color(0xFFF87171) }
                    }
                }, shape = RoundedCornerShape(8.dp), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2F5BEA))) {
                    Text(if (checking) "Checking..." else "Check for updates", fontSize = 12.sp)
                }
            }
            Text("Installed: v$curName (Build $curCode)", fontSize = 12.sp, color = Color(0xFFD0D6E5))
            val lat = cached?.let { val d = manager.formatReleaseDate(it.releaseDate); if (d.isNotEmpty()) "Latest: v${it.versionName} ($d)" else "Latest: v${it.versionName}" } ?: "Latest: Not checked yet"
            Text(lat, fontSize = 12.sp, color = Color(0xFF9AA3B8))
            Text("Last checked: $lastChk", fontSize = 11.sp, color = Color(0xFF7A8296))
            msg?.let { Text(it, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = msgColor) }
        }
    }
}
