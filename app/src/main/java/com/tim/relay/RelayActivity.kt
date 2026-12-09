package com.tim.relay

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import java.util.Locale

class RelayActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { doRelay() } catch (e: Throwable) { CrashLog.capture(this, "RelayActivity.onCreate", e); finish() }
    }

    private fun doRelay() {
        val url = intent.dataString
        if (url == null) { finish(); return }

        val rawSkip = intent.getStringExtra("skip_segments")
        val title = intent.getStringExtra("title") ?: intent.getStringExtra(Intent.EXTRA_TITLE) ?: intent.getStringExtra("forcename")
        val allParsed = SkipSegmentsParser.parse(rawSkip, RelayPrefs.SCOPE_BOTH)
        val activeParsed = SkipSegmentsParser.parse(rawSkip, RelayPrefs.segmentScope(this))
        val label = title?.take(48) ?: Uri.parse(url).lastPathSegment ?: "Stream"
        val segInfo = if (allParsed.isEmpty()) "No skip_segments passed" else allParsed.joinToString(", ") { "${it.type} (${fmt(it.startMs)}-${fmt(it.endMs)})" }
        val rawHeaders = intent.getStringArrayExtra("headers")?.toList() ?: emptyList()
        val headerNames = rawHeaders.mapNotNull { line -> val idx = line.indexOf(":"); if (idx > 0) line.substring(0, idx).trim() else null }
        val headersInfo = if (headerNames.isEmpty()) "none" else headerNames.joinToString(", ")
        val ua = rawHeaders.firstOrNull { it.lowercase(Locale.US).startsWith("user-agent:") }?.substringAfter(":")?.trim()

        NameNormalizer.style = RelayPrefs.nameStyle(this)
        val reg = LocalRedirectServer.register(url, title, ua)
        val launchUrl = reg?.first ?: url
        val cleanFilename = reg?.second ?: "Stream.mkv"
        val urlInfo = summarizeUrl(url) + (if (reg != null) " -> $cleanFilename" else "")
        val pos = intent.getIntExtra("position", 0).takeIf { it > 0 } ?: intent.getLongExtra("position", 0L).toInt().takeIf { it > 0 } ?: intent.getIntExtra("startfrom", 0)

        val out = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(Uri.parse(launchUrl), "video/*")
            title?.let { putExtra("title", it) }
            if (pos > 0) { putExtra("position", pos); putExtra("from_start", false) } else { putExtra("from_start", true) }
            putExtra("return_result", true)
            if (!ua.isNullOrBlank()) putExtra("User-Agent", ua)
            addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        }

        val launched = ZidooContract.launchExplicit(this, out)
        val targetName = if (launched) (ZidooContract.installed(this)?.pkg ?: "zidoo") else if (RelayPrefs.fallbackEnabled(this)) "chooser" else "blocked"
        RelayHistory.record(this, label, segInfo, targetName, urlInfo, headersInfo, url, rawHeaders)

        if (launched) {
            if (activeParsed.isNotEmpty() || reg != null) {
                val svc = Intent(this, SkipSessionService::class.java).apply {
                    putExtra(SkipSessionService.EXTRA_SKIP_SEGMENTS, rawSkip)
                    putExtra(SkipSessionService.EXTRA_KEEP_LOOPBACK, reg != null)
                }
                if (Build.VERSION.SDK_INT >= 26) startForegroundService(svc) else startService(svc)
            }
        } else if (RelayPrefs.fallbackEnabled(this)) {
            try { startActivity(Intent.createChooser(out, "Open video with")) } catch (e: ActivityNotFoundException) { Log.e(TAG, "no player", e); Toast.makeText(this, "No video player found", Toast.LENGTH_LONG).show() }
        } else { Toast.makeText(this, "Zidoo player not installed", Toast.LENGTH_LONG).show() }
        finish()
    }

    private fun summarizeUrl(url: String): String {
        val u = runCatching { Uri.parse(url) }.getOrNull() ?: return "invalid-url"
        val host = u.host ?: "?"
        val path = (u.encodedPath ?: "").let { if (it.length > 34) "..." + it.takeLast(31) else it }
        return "$host$path"
    }

    private fun fmt(ms: Long): String { val s = (ms / 1000L).coerceAtLeast(0L); return String.format(Locale.US, "%d:%02d", s / 60L, s % 60L) }
    companion object { private const val TAG = "Relay" }
}