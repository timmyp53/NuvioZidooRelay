package com.tim.relay
import android.net.Uri
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
object LocalRedirectServer {
    private class Entry(val rawUrl: String, val ua: String?, val resolve307: Boolean) { @Volatile var resolvedUrl: String? = null }
    private val entries = ConcurrentHashMap<String, Entry>()
    private val order = ArrayDeque<String>()
    private val acceptExec = Executors.newSingleThreadExecutor()
    private val clientExec = Executors.newCachedThreadPool()
    private var serverSocket: ServerSocket? = null
    private var port: Int = 0
    @Synchronized fun register(rawUrl: String, title: String?, ua: String?): Pair<String, String>? {
        if (serverSocket == null || serverSocket!!.isClosed) {
            val addr = InetAddress.getByName("127.0.0.1")
            val ss = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(addr, 9531), 32) } }.getOrNull() ?: runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(addr, 0), 32) } }.getOrNull() ?: return null
            serverSocket = ss; port = ss.localPort
            acceptExec.execute {
                while (!ss.isClosed) {
                    try { val sock = ss.accept(); clientExec.execute { handle(sock) } } catch (_: Exception) { break }
                }
            }
        }
        val id = UUID.randomUUID().toString().substring(0, 8)
        val isDmm = rawUrl.contains("debridmediamanager.com", ignoreCase = true)
        entries[id] = Entry(rawUrl, ua, isDmm)
        order.addLast(id)
        while (order.size > 12) { entries.remove(order.removeFirst()) }
        val cleanFile = buildCleanFilename(rawUrl, title)
        val encPath = Uri.encode(cleanFile)
        return "http://127.0.0.1:" + port + "/" + id + "/" + encPath to cleanFile
    }
    private fun handle(sock: Socket) {
        try {
            sock.soTimeout = 3000
            val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
            val reqLine = reader.readLine() ?: ""
            while (true) { val line = reader.readLine(); if (line.isNullOrEmpty()) break }
            val parts = reqLine.split(" ")
            val path = if (parts.size >= 2) parts[1] else ""
            val id = path.replace(Regex("^/+"), "").substringBefore("/")
            val entry = entries[id]
            val resp = if (entry != null) {
                val target = resolveTarget(entry)
                "HTTP/1.1 302 Found\r\nLocation: " + target + "\r\nCache-Control: no-store\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
            } else {
                "HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
            }
            val out = sock.getOutputStream(); out.write(resp.toByteArray(Charsets.US_ASCII)); out.flush()
        } catch (_: Exception) {} finally { runCatching { sock.close() } }
    }
    private fun resolveTarget(entry: Entry): String {
        if (!entry.resolve307) return entry.rawUrl
        entry.resolvedUrl?.let { return it }
        synchronized(entry) {
            entry.resolvedUrl?.let { return it }
            var cur = entry.rawUrl
            for (hop in 1..5) {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(cur).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false; connectTimeout = 4000; readTimeout = 7000; requestMethod = "GET"
                        setRequestProperty("Range", "bytes=0-0")
                        if (!entry.ua.isNullOrBlank()) setRequestProperty("User-Agent", entry.ua)
                    }
                    val code = conn.responseCode
                    val loc = conn.getHeaderField("Location")
                    if (code in 300..399 && !loc.isNullOrBlank()) { cur = URL(URL(cur), loc).toString(); continue }
                    break
                } catch (_: Exception) { break } finally { conn?.disconnect() }
            }
            entry.resolvedUrl = cur
            return cur
        }
    }
    private fun buildCleanFilename(rawUrl: String, title: String?): String {
        if (NameNormalizer.style != NameNormalizer.STYLE_RELEASE) {
            val u0 = runCatching { Uri.parse(rawUrl) }.getOrNull()
            val sc = u0?.getQueryParameter("torrent_name") ?: u0?.getQueryParameter("file") ?: u0?.getQueryParameter("filename") ?: u0?.lastPathSegment?.takeIf { it.contains(".") }
            val pp = NameNormalizer.merge(sc, title)
            if (pp != null && pp.season != null && pp.episode != null) return NameNormalizer.format(pp, NameNormalizer.style)
        }
        val u = runCatching { Uri.parse(rawUrl) }.getOrNull()
        val qName = u?.getQueryParameter("torrent_name") ?: u?.getQueryParameter("file") ?: u?.getQueryParameter("filename")
        val segName = u?.lastPathSegment?.takeIf { it.matches(Regex(".*\\.(mkv|mp4|avi|mov|ts|m2ts|webm)$", RegexOption.IGNORE_CASE)) }
        val sceneCandidate = qName ?: segName
        if (!sceneCandidate.isNullOrBlank() && sceneCandidate.matches(Regex(".*(19\\d\\d|20\\d\\d|[sS]\\d{1,2}[eE]\\d{1,2}|2160p|1080p|720p).*", RegexOption.IGNORE_CASE))) {
            val raw = sceneCandidate.trim()
            val m = Regex("^(.*)\\.(mkv|mp4|avi|mov|ts|m2ts|webm)$", RegexOption.IGNORE_CASE).find(raw)
            val stemRaw = m?.groupValues?.get(1) ?: raw
            val ext = (m?.groupValues?.get(2) ?: "mkv").lowercase()
            val stem = stemRaw.replace(Regex("[^A-Za-z0-9._-]+"), ".").replace(Regex("\\.{2,}"), ".").replace(Regex("^\\.+|\\.+$"), "").take(110).ifBlank { "Stream" }
            return stem + "." + ext
        }
        val rawTitle = title?.trim() ?: "Stream"
        val tvMatch = Regex("^(.*?)\\s*-\\s*[sS](\\d{1,2})[eE](\\d{1,2})", RegexOption.IGNORE_CASE).find(rawTitle)
        if (tvMatch != null) {
            val show = tvMatch.groupValues[1].replace(Regex("[^A-Za-z0-9 ]+"), " ").replace(Regex("\\s{2,}"), " ").trim()
            val s = tvMatch.groupValues[2].padStart(2, "0"[0])
            val e = tvMatch.groupValues[3].padStart(2, "0"[0])
            return show + " S" + s + "E" + e + ".mkv"
        }
        val movieYearMatch = Regex("^(.*?)[\\s._(]+((?:19|20)\\d{2})[\\s._)]*", RegexOption.IGNORE_CASE).find(rawTitle)
        if (movieYearMatch != null) {
            val name = movieYearMatch.groupValues[1].replace(Regex("[^A-Za-z0-9 ]+"), " ").replace(Regex("\\s{2,}"), " ").trim()
            val year = movieYearMatch.groupValues[2]
            return name + " (" + year + ").mkv"
        }
        val cleanName = rawTitle.replace(Regex("[^A-Za-z0-9 ]+"), " ").replace(Regex("\\s{2,}"), " ").trim().take(80).ifBlank { "Stream" }
        return cleanName + ".mkv"
    }
}