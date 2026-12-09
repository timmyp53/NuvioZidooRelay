package com.tim.relay
import java.util.Locale
object NameNormalizer {
    const val STYLE_SIMPLE = 0
    const val STYLE_YEAR_TV = 1
    const val STYLE_RELEASE = 2
    @Volatile var style: Int = 0
    data class Parsed(val title: String, val year: Int?, val season: Int?, val episode: Int?)
    private val EXT = Regex("\\.(mkv|mp4|avi|mov|ts|m2ts|webm)$", RegexOption.IGNORE_CASE)
    private val SXXEXX = Regex("(?i)(?<![a-z0-9])S(\\d{1,2}) ?E(\\d{1,3})(?![0-9])")
    private val YEAR = Regex("(?<![0-9])((?:19|20)\\d{2})(?![0-9])")
    private val TAG = Regex("(?i)(?<![a-z0-9])(2160p|1080p|720p|480p|4k|uhd|web ?dl|webrip|web|bluray|brrip|remux|hdr10?|hevc|x26[45]|h ?26[45]|atmos)(?![a-z0-9])")
    private fun clean(s: String): String = s.replace("&", " and ").replace("\u0027", "").replace("\u2019", "").replace(Regex("[^\\p{L}\\p{N} ]+"), " ").replace(Regex("\\s{2,}"), " ").trim()
    private fun parseOne(src: String?): Parsed? {
        if (src.isNullOrBlank()) return null
        val raw = src.replace(EXT, "").replace(Regex("[._]+"), " ").trim()
        val sx = SXXEXX.find(raw)
        val tag = TAG.find(raw)
        val cut = listOfNotNull(sx?.range?.first, tag?.range?.first).minOrNull() ?: raw.length
        val head = raw.substring(0, cut)
        val ym = YEAR.findAll(head).filter { it.range.first > 0 }.lastOrNull()
        val titlePart = if (ym != null) head.substring(0, ym.range.first) else head
        return Parsed(clean(titlePart), ym?.groupValues?.get(1)?.toInt(), sx?.groupValues?.get(1)?.toInt(), sx?.groupValues?.get(2)?.toInt())
    }
    fun merge(sceneName: String?, nuvioTitle: String?): Parsed? {
        val s = parseOne(sceneName)
        val n = parseOne(nuvioTitle)
        if (s == null && n == null) return null
        return Parsed((n?.title?.takeIf { it.isNotBlank() } ?: s?.title).orEmpty(), s?.year ?: n?.year, s?.season ?: n?.season, s?.episode ?: n?.episode)
    }
    fun format(p: Parsed, style: Int): String {
        val t = p.title.ifBlank { "Stream" }.take(80)
        val sn = p.season
        val ep = p.episode
        return if (sn != null && ep != null) {
            val se = String.format(Locale.US, "S%02dE%02d", sn, ep)
            if (style == STYLE_YEAR_TV && p.year != null) "$t (${p.year}) $se.mkv" else "$t $se.mkv"
        } else {
            if (p.year != null) "$t (${p.year}).mkv" else "$t.mkv"
        }
    }
}