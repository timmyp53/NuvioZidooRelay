package com.tim.relay
import org.json.JSONArray
import kotlin.math.roundToLong
data class SkipSegment(val type: String, val label: String, val isCredits: Boolean, val startMs: Long, val endMs: Long) {
    val key: String get() = "$type:$startMs:$endMs"; val autoOk: Boolean get() = !isCredits && (type == "intro" || type == "recap" || type == "mixed-op")
}
object SkipSegmentsParser {
    fun parse(rawJson: String?, scope: String): List<SkipSegment> {
        if (rawJson.isNullOrBlank()) return emptyList()
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<SkipSegment>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val type = obj.optString("type", "intro").trim().lowercase()
            val startSec = obj.optDouble("start", Double.NaN)
            val endSec = obj.optDouble("end", Double.NaN)
            if (startSec.isNaN() || endSec.isNaN()) continue
            val startMs = (startSec * 1000.0).roundToLong().coerceAtLeast(0L)
            val endMs = (endSec * 1000.0).roundToLong().coerceAtLeast(0L)
            if (endMs - startMs < 2000L) continue
            val isCredits = type in setOf("outro", "credits", "end-credits", "ending", "ed", "mixed-ed", "preview") || type.contains("credit")
            if (scope == RelayPrefs.SCOPE_INTRO && isCredits) continue
            if (scope == RelayPrefs.SCOPE_CREDITS && !isCredits) continue
            val label = when { type == "recap" -> "Skip Recap"; type == "mixed-op" -> "Skip Mixed OP"; type == "mixed-ed" -> "Skip Mixed ED"; type == "preview" -> "Skip Preview"; isCredits -> "Skip Credits"; else -> "Skip Intro" }
            out += SkipSegment(type, label, isCredits, startMs, endMs)
        }
        return out.sortedBy { it.startMs }
    }
}