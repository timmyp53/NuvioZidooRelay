package com.tim.relay

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object ZidooContract {
    data class Component(val pkg: String, val activity: String)

    /** state: 0 = stopped, 1 = playing, 2 = paused (per Zidoo getPlayStatus video.status) */
    data class PlayStatus(
        val isPlaying: Boolean,
        val positionMs: Long,
        val durationMs: Long,
        val width: Int,
        val fileKey: String,
        val state: Int = 0
    )

    private const val BASE_URL = "http://127.0.0.1:9529/ZidooVideoPlay"

    val COMPONENTS = listOf(
        Component("com.zidoo.player", "com.zidoo.player.activity.PlayerActivity"),
        Component("com.android.gallery3d", "com.android.gallery3d.app.MovieActivity")
    )

    fun installed(context: Context): Component? = COMPONENTS.firstOrNull { c ->
        runCatching { context.packageManager.getActivityInfo(ComponentName(c.pkg, c.activity), 0) }.isSuccess
    }

    fun launchExplicit(context: Context, intent: Intent): Boolean {
        val c = installed(context) ?: return false
        return try {
            context.startActivity(Intent(intent).setClassName(c.pkg, c.activity)); true
        } catch (_: Exception) { false }
    }

    fun getPlayStatus(): PlayStatus? {
        val body = httpGet("$BASE_URL/getPlayStatus") ?: return null
        return runCatching {
            val root = JSONObject(body)
            if (root.optInt("status", -1) != 200) return null
            val video = root.optJSONObject("video") ?: return null
            val width = video.optInt("width", 0)
            if (width <= 0) return null
            val duration = video.optLong("duration", 0L)
            val pos = if (duration > 0L) video.optLong("currentPosition", 0L) else 0L
            val state = video.optInt("status", 0)
            val path = video.optString("path", "")
            val title = video.optString("title", "")
            PlayStatus(state == 1, pos.coerceAtLeast(0L), duration.coerceAtLeast(0L), width, path.ifBlank { title }, state)
        }.getOrNull()
    }

    fun seekTo(positionMs: Long): Boolean {
        val body = httpGet("$BASE_URL/seekTo?positon=${positionMs.coerceAtLeast(0L)}") ?: return false
        return runCatching { JSONObject(body).optInt("status", -1) == 200 }.getOrDefault(false)
    }

    /** changeStatus?status=1 plays, status=0 pauses. */
    fun setPlaying(play: Boolean): Boolean {
        val body = httpGet("$BASE_URL/changeStatus?status=${if (play) 1 else 0}") ?: return false
        return runCatching { JSONObject(body).optInt("status", -1) == 200 }.getOrDefault(false)
    }

    private fun httpGet(urlStr: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 1500; readTimeout = 1500; requestMethod = "GET"
            }
            if (conn.responseCode in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
        } catch (_: Exception) { null } finally { conn?.disconnect() }
    }
}