package com.viphoster.moviebox.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class EpisodeProgress(
    val episodeId: String,
    val mediaId: String = "",
    val positionSeconds: Long = 0L,
    val durationSeconds: Long = 0L,
    val watched: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
) {
    val progressFraction: Float
        get() = when {
            watched -> 1f
            durationSeconds > 0L -> (positionSeconds.toFloat() / durationSeconds.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }

    fun toJson(): JSONObject = JSONObject().apply {
        put("episode_id", episodeId)
        put("media_id", mediaId)
        put("position_seconds", positionSeconds)
        put("duration_seconds", durationSeconds)
        put("watched", watched)
        put("updated_at", updatedAt)
    }

    companion object {
        fun fromJson(obj: JSONObject): EpisodeProgress = EpisodeProgress(
            episodeId = obj.optString("episode_id", ""),
            mediaId = obj.optString("media_id", ""),
            positionSeconds = obj.optLong("position_seconds", 0L),
            durationSeconds = obj.optLong("duration_seconds", 0L),
            watched = obj.optBoolean("watched", false),
            updatedAt = obj.optLong("updated_at", 0L)
        )
    }
}

object EpisodeProgressStore {
    private const val PREFS_NAME = "moviebox_episode_progress"
    private const val KEY_MAP = "progress_map_json"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun getAll(context: Context): Map<String, EpisodeProgress> {
        val raw = prefs(context).getString(KEY_MAP, null) ?: return emptyMap()
        return try {
            val root = JSONObject(raw)
            val result = mutableMapOf<String, EpisodeProgress>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val obj = root.optJSONObject(k) ?: continue
                result[k] = EpisodeProgress.fromJson(obj)
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    @Synchronized
    fun getEpisode(context: Context, episodeId: String): EpisodeProgress? {
        if (episodeId.isBlank()) return null
        return getAll(context)[episodeId]
    }

    @Synchronized
    fun savePlaybackProgress(
        context: Context,
        episodeId: String,
        positionSeconds: Long,
        durationSeconds: Long,
        mediaId: String = ""
    ): EpisodeProgress {
        val current = getAll(context).toMutableMap()
        val existing = current[episodeId]
        val safePos = positionSeconds.coerceAtLeast(0L)
        val safeDur = if (durationSeconds > 0L) durationSeconds else (existing?.durationSeconds ?: 0L)

        // Automatically mark watched once playback passes 90% of episode length
        val reached90Percent = safeDur > 0L && (safePos.toDouble() / safeDur.toDouble()) >= 0.90
        val nowWatched = (existing?.watched == true) || reached90Percent

        val updated = EpisodeProgress(
            episodeId = episodeId,
            mediaId = mediaId.ifBlank { existing?.mediaId ?: "" },
            positionSeconds = safePos,
            durationSeconds = safeDur,
            watched = nowWatched,
            updatedAt = System.currentTimeMillis()
        )
        current[episodeId] = updated
        persistMap(context, current)
        return updated
    }

    @Synchronized
    fun markAllEpisodesWatched(
        context: Context,
        mediaId: String,
        episodeIds: List<String>
    ) {
        if (episodeIds.isEmpty()) return
        val current = getAll(context).toMutableMap()
        val now = System.currentTimeMillis()
        for (epId in episodeIds) {
            if (epId.isBlank()) continue
            val existing = current[epId]
            current[epId] = EpisodeProgress(
                episodeId = epId,
                mediaId = mediaId,
                positionSeconds = existing?.durationSeconds ?: existing?.positionSeconds ?: 0L,
                durationSeconds = existing?.durationSeconds ?: 0L,
                watched = true,
                updatedAt = now
            )
        }
        persistMap(context, current)
    }

    /** Ready for future backend sync (/api/user/progress) */
    @Synchronized
    fun exportSyncPayload(context: Context): JSONArray {
        val arr = JSONArray()
        getAll(context).values.forEach { arr.put(it.toJson()) }
        return arr
    }

    private fun persistMap(context: Context, map: Map<String, EpisodeProgress>) {
        val root = JSONObject()
        map.forEach { (k, v) -> root.put(k, v.toJson()) }
        prefs(context).edit().putString(KEY_MAP, root.toString()).apply()
    }
}
