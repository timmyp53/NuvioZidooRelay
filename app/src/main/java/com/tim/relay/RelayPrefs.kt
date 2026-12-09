package com.tim.relay

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RelayHistoryEntry(
    val time: String,
    val title: String,
    val segmentsSummary: String,
    val target: String,
    val urlInfo: String = "",
    val headersInfo: String = "none",
    val rawUrl: String = "",
    val rawHeaders: List<String> = emptyList()
)

object RelayHistory {
    private const val PREFS = "relay_prefs"
    private const val KEY_HISTORY = "history_json"
    private const val MAX_ITEMS = 10
    private var items: MutableList<RelayHistoryEntry>? = null

    private fun ensureLoaded(context: Context): MutableList<RelayHistoryEntry> {
        items?.let { return it }
        val list = mutableListOf<RelayHistoryEntry>()
        val raw = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_HISTORY, null)
        if (!raw.isNullOrBlank()) {
            runCatching {
                val arr = JSONArray(raw)
                for (i in 0 until minOf(arr.length(), MAX_ITEMS)) {
                    val o = arr.optJSONObject(i) ?: continue
                    val hArr = o.optJSONArray("rh")
                    val hList = mutableListOf<String>()
                    if (hArr != null) { for (j in 0 until hArr.length()) hList += hArr.optString(j, "") }
                    list += RelayHistoryEntry(
                        o.optString("time", ""),
                        o.optString("title", ""),
                        o.optString("seg", ""),
                        o.optString("tgt", ""),
                        o.optString("url", ""),
                        o.optString("hdr", "none"),
                        o.optString("raw", ""),
                        hList
                    )
                }
            }
        }
        items = list
        return list
    }

    private fun save(context: Context, list: List<RelayHistoryEntry>) {
        val arr = JSONArray()
        list.forEach { e ->
            val hArr = JSONArray(); e.rawHeaders.forEach { hArr.put(it) }
            arr.put(
                JSONObject()
                    .put("time", e.time)
                    .put("title", e.title)
                    .put("seg", e.segmentsSummary)
                    .put("tgt", e.target)
                    .put("url", e.urlInfo)
                    .put("hdr", e.headersInfo)
                    .put("raw", e.rawUrl)
                    .put("rh", hArr)
            )
        }
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_HISTORY, arr.toString()).commit()
    }

    @Synchronized fun record(context: Context, title: String, segmentsSummary: String, target: String, urlInfo: String, headersInfo: String, rawUrl: String, rawHeaders: List<String>) {
        val list = ensureLoaded(context)
        val now = SimpleDateFormat("h:mm:ss a", Locale.US).format(Date())
        list.add(0, RelayHistoryEntry(now, title, segmentsSummary, target, urlInfo, headersInfo, rawUrl, rawHeaders))
        while (list.size > MAX_ITEMS) list.removeAt(list.lastIndex)
        save(context, list)
    }

    @Synchronized fun updateLatestNote(context: Context, note: String) {
        val list = ensureLoaded(context)
        if (list.isEmpty()) return
        val cur = list[0]
        if (!cur.segmentsSummary.contains(note)) {
            list[0] = cur.copy(segmentsSummary = "${cur.segmentsSummary} ($note)")
            save(context, list)
        }
    }

    @Synchronized fun latest(context: Context): RelayHistoryEntry? = ensureLoaded(context).firstOrNull()
    @Synchronized fun snapshot(context: Context): List<RelayHistoryEntry> = ensureLoaded(context).toList()
    @Synchronized fun count(context: Context): Int = ensureLoaded(context).size
}

object RelayPrefs {
    private const val PREFS = "relay_prefs"
    private const val KEY_TIMEOUT_SEC = "timeout_sec"
    private const val KEY_SCOPE = "segment_scope"
    private const val KEY_FALLBACK = "fallback_enabled"
    const val SCOPE_BOTH = "both"
    const val SCOPE_INTRO = "intro"
    const val SCOPE_CREDITS = "credits"

    private fun prefs(context: Context): SharedPreferences = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun timeoutSec(context: Context): Int = prefs(context).getInt(KEY_TIMEOUT_SEC, 7).coerceIn(6, 9)
    fun cycleTimeoutSec(context: Context): Int {
        val next = when (timeoutSec(context)) { 6 -> 7; 7 -> 8; 8 -> 9; else -> 6 }
        prefs(context).edit().putInt(KEY_TIMEOUT_SEC, next).apply()
        return next
    }

    fun segmentScope(context: Context): String = prefs(context).getString(KEY_SCOPE, SCOPE_BOTH) ?: SCOPE_BOTH
    fun cycleSegmentScope(context: Context): String {
        val next = when (segmentScope(context)) { SCOPE_BOTH -> SCOPE_INTRO; SCOPE_INTRO -> SCOPE_CREDITS; else -> SCOPE_BOTH }
        prefs(context).edit().putString(KEY_SCOPE, next).apply()
        return next
    }

    fun nameStyle(context: Context): Int = if (prefs(context).getInt("name_style", 0) == 2) 2 else 0
    fun cycleNameStyle(context: Context): Int { val next = if (nameStyle(context) == 0) 2 else 0; prefs(context).edit().putInt("name_style", next).apply(); return next }
    fun getOpt(context: Context, key: String, def: Int): Int = prefs(context).getInt(key, def); fun cycleOpt(context: Context, key: String, n: Int, def: Int): Int { val nx = (getOpt(context, key, def) + 1) % n; prefs(context).edit().putInt(key, nx).apply(); return nx }; fun overlayScale(context: Context): Float = when (getOpt(context, "size", 1)) { 0 -> 0.8f; 2 -> 1.3f; else -> 1f }; fun pillDark(context: Context): Boolean = getOpt(context, "pill", 0) == 1; fun animMode(context: Context): Int = getOpt(context, "anim", 1); fun earlyMs(context: Context): Long = when (getOpt(context, "early", 0)) { 1 -> 3000L; 2 -> 5000L; 3 -> 10000L; else -> 0L }; fun showOnPause(context: Context): Boolean = getOpt(context, "show_again", 0) == 1 && getOpt(context, "show_on_pause", 1) == 1
    fun fallbackEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_FALLBACK, true)
    fun toggleFallback(context: Context): Boolean {
        val next = !fallbackEnabled(context)
        prefs(context).edit().putBoolean(KEY_FALLBACK, next).apply()
        return next
    }
}