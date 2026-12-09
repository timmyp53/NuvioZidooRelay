package com.tim.relay

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.URL
import java.util.Collections
import java.util.Locale
import java.util.concurrent.Executors

class SetupActivity : Activity() {
    private lateinit var rootLayout: LinearLayout
    private lateinit var headerDot: View
    private lateinit var headerBadgeText: TextView
    private lateinit var headerBadge: LinearLayout
    private lateinit var zidooStatusView: TextView
    private lateinit var overlayStatusView: TextView
    private lateinit var overlayBtn: TextView
    private lateinit var historyBtn: TextView
    private lateinit var latestTitleView: TextView
    private lateinit var latestDetailView: TextView
    private lateinit var timeoutValView: TextView
    private lateinit var scopeValView: TextView
    private lateinit var fallbackValView: TextView
    private lateinit var nameValView: TextView
    private val optViews = mutableListOf<Pair<TextView, () -> String>>()
    private var testOverlay: SkipOverlay? = null
    private var earlyRow: View? = null
    private lateinit var firstSettingRow: View
    private lateinit var previewLabelView: TextView
    private lateinit var previewHintView: TextView
    private lateinit var previewCaptionView: TextView
    private lateinit var previewRingView: MiniRingView
    private lateinit var historyModal: FrameLayout
    private lateinit var historyListBox: LinearLayout
    private lateinit var historyProbeView: TextView
    private lateinit var historyUrlView: TextView
    private lateinit var historyCheckBtn: TextView
    private lateinit var historyCloseBtn: TextView
    private val mainHandler = Handler(Looper.getMainLooper())
    private var dotAnimator: ObjectAnimator? = null
    private var previewTick: Runnable? = null
    private var previewStartElapsed = 0L
    private var webSocket: ServerSocket? = null
    @Volatile private var probing: Boolean = false
    @Volatile private var lastProbeText: String = "Select Check All URLs to test all saved history links."

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try { buildUi(); refreshStatus() } catch (e: Throwable) { CrashLog.capture(this, "SetupActivity.onCreate", e) }
    }

    override fun onResume() { super.onResume(); if (::zidooStatusView.isInitialized) { refreshStatus(); startAnimations() } }
    override fun onPause() { stopAnimations(); stopWebServer(); testOverlay?.dismiss(); super.onPause() }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (::historyModal.isInitialized && historyModal.visibility == View.VISIBLE && event.action == KeyEvent.ACTION_DOWN && event.keyCode == KeyEvent.KEYCODE_BACK) {
            closeHistoryModal(); return true
        }
        return super.dispatchKeyEvent(event)
    }

    private fun buildUi() {
        val frame = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        rootLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false; background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF0B101B.toInt(), 0xFF0F172A.toInt(), 0xFF070A10.toInt())); setPadding(dp(56), dp(34), dp(56), dp(30)) }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(16)) }
        val logo = TextView(this).apply { text = "\u25B6|"; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER; background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF3B82F6.toInt(), 0xFF1D4ED8.toInt())).apply { cornerRadius = dp(9).toFloat() } }
        header.addView(logo, LinearLayout.LayoutParams(dp(38), dp(38)).apply { marginEnd = dp(12) })
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        titleBox.addView(TextView(this).apply { text = "Nuvio Zidoo Relay"; textSize = 21f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE) })
        titleBox.addView(TextView(this).apply { text = "Play NuvioTV videos in Zidoo\u2019s player with skip buttons (IntroDB/AnimeSkip)"; textSize = 12f; setTextColor(0xFF94A3B8.toInt()) })
        header.addView(titleBox)
        headerDot = View(this).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF34D399.toInt()) } }
        headerBadgeText = TextView(this).apply { textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF34D399.toInt()) }
        headerBadge = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(6), dp(12), dp(6)); background = GradientDrawable().apply { setColor(0x1F34D399); cornerRadius = dp(16).toFloat(); setStroke(dp(1), 0x5534D399) } }
        headerBadge.addView(headerDot, LinearLayout.LayoutParams(dp(8), dp(8)).apply { marginEnd = dp(6) }); headerBadge.addView(headerBadgeText)
        header.addView(headerBadge); rootLayout.addView(header)

        val cols = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false; clipToPadding = false; layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.MATCH_PARENT) }
        val leftCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.96f).apply { marginEnd = dp(20) } }
        val rightCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1.04f) }

        val statusCard = card(14); statusCard.addView(sectionTitle("SYSTEM STATUS"))
        zidooStatusView = statusLine(); overlayStatusView = statusLine()
        statusCard.addView(zidooStatusView); statusCard.addView(overlayStatusView)
        val btnRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false; clipToPadding = false; setPadding(dp(2), dp(10), dp(2), dp(2)) }
        overlayBtn = actionButton("Allow Display Over Video", 0xFF2563EB.toInt(), 0xFF1E3A8A.toInt()) { openOverlaySettings() }.apply { id = View.generateViewId() }
        historyBtn = actionButton("History (0/10)", 0xFF334155.toInt(), 0xFF1E293B.toInt()) { openHistoryModal() }.apply { id = View.generateViewId() }
        btnRow.addView(overlayBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(12) })
        btnRow.addView(historyBtn); statusCard.addView(btnRow); leftCol.addView(statusCard)

        val latestCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(13), dp(18), dp(13)); background = GradientDrawable().apply { setColor(0xE6131C2E.toInt()); cornerRadius = dp(12).toFloat(); setStroke(dp(1), 0x883B82F6.toInt()) }; layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(14) } }
        latestCard.addView(sectionTitle("LATEST RELAYED").apply { setTextColor(0xFF93C5FD.toInt()); setPadding(0, 0, 0, dp(4)) })
        latestTitleView = TextView(this).apply { textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        latestDetailView = TextView(this).apply { textSize = 11.5f; setTextColor(0xFFCBD5E1.toInt()); maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setPadding(0, dp(3), 0, 0) }
        latestCard.addView(latestTitleView); latestCard.addView(latestDetailView); leftCol.addView(latestCard)

        val guideCard = card(0); guideCard.addView(sectionTitle("NUVIOTV SETUP"))
        guideCard.addView(bodyLine("1. In NuvioTV \u2192 Playback settings, turn ON \"Send intro and outro timestamps\"."))
        guideCard.addView(bodyLine("2. To reset NuvioTV\u2019s \"Open with\" prompt, go to Android Settings \u2192 Apps, clear defaults on NuvioTV or the player it auto-opens."))
        guideCard.addView(bodyLine("3. Play a video in NuvioTV (External Player) \u2192 pick Nuvio Zidoo Relay \u2192 Always."))
        guideCard.addView(bodyLine("4. Once set up, forget this app exists \u2014 just open NuvioTV and enjoy!").apply { setTextColor(0xFF6EE7B7.toInt()); setPadding(0, dp(4), 0, 0) })
        leftCol.addView(guideCard)

leftCol.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 0.9f).apply { marginEnd = dp(16) }
        val skipCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = dp(12) } }
        rightCol.layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        val skipCard = card(0); skipCard.addView(sectionTitle("SKIPPING"))
        val lookCard = card(12); lookCard.addView(sectionTitle("BUTTON LOOK"))
        val genCard = card(0); genCard.addView(sectionTitle("GENERAL"))
        fun addOpt(into: LinearLayout, title: String, sub: String, key: String, n: Int, def: Int, label: (Int) -> String): View {
            lateinit var vv: TextView
            val pr = settingRow(title, sub) { RelayPrefs.cycleOpt(this, key, n, def); refreshSettingsLabels(); popBadge(vv) }
            vv = pr.second; pr.first.id = View.generateViewId()
            optViews.add(vv to { label(RelayPrefs.getOpt(this, key, def)) })
            into.addView(pr.first); return pr.first
        }
        val (sRow, sVal) = settingRow("What to skip", "Show button for intros, credits, or both") { RelayPrefs.cycleSegmentScope(this); refreshSettingsLabels(); popBadge(scopeValView) }
        sRow.id = View.generateViewId(); firstSettingRow = sRow; skipCard.addView(sRow)
        val aRow = addOpt(skipCard, "Auto-skip", "Skips for you when the countdown ends. Credits only skip on Everything.", "auto_skip", 3, 0) { when (it) { 0 -> "Off"; 1 -> "Intros & recaps"; else -> "Everything" } }
        val (tRow, tVal) = settingRow("Button countdown", "Seconds before the button hides, or auto-skips") { RelayPrefs.cycleTimeoutSec(this); refreshSettingsLabels(); popBadge(timeoutValView) }
        tRow.id = View.generateViewId(); skipCard.addView(tRow)
        val eRow = addOpt(skipCard, "Show button early", "Shows the button before the segment starts. Not used while Auto-skip is on.", "early", 4, 0) { if (RelayPrefs.getOpt(this, "auto_skip", 0) != 0) "Auto-skip on" else when (it) { 0 -> "Off"; 1 -> "3s early"; 2 -> "5s early"; else -> "10s early" } }
        earlyRow = eRow
        val rRow = addOpt(skipCard, "Bring button back on seek", "Rewinding or fast-forwarding inside a skippable segment and the button returns. It won\u2019t auto-skip again.", "show_again", 2, 0) { if (it == 1) "On" else "Off" }
        addOpt(lookCard, "Animation", "How the button enters and leaves.", "anim", 3, 1) { when (it) { 0 -> "Off"; 1 -> "Fade"; else -> "Slide" } }
        addOpt(lookCard, "Button size", "Size of the skip button on screen.", "size", 3, 1) { when (it) { 0 -> "Small"; 2 -> "Large"; else -> "Medium" } }
        addOpt(lookCard, "Button color", "Light or dark pill.", "pill", 2, 0) { if (it == 1) "Dark" else "Light" }
        val tst = settingRow("Test skip button", "Shows the real button using these settings.") { testSkipButton() }
        tst.second.text = "Test"; tst.first.id = View.generateViewId(); lookCard.addView(tst.first)
        val (fRow, fVal) = settingRow("Backup video player", "Ask to open another app if Zidoo player is missing") { RelayPrefs.toggleFallback(this); refreshSettingsLabels(); popBadge(fallbackValView) }
        fRow.id = View.generateViewId(); genCard.addView(fRow)
        val (nRow, nVal) = settingRow("Zidoo Video Player\u2019s Subtitle Downloader Improvement", "Fixes wrong subtitle results for some TV episodes.") { RelayPrefs.cycleNameStyle(this); refreshSettingsLabels(); popBadge(nameValView) }
        nRow.id = View.generateViewId(); genCard.addView(nRow)
        timeoutValView = tVal; scopeValView = sVal; fallbackValView = fVal; nameValView = nVal
        overlayBtn.nextFocusRightId = historyBtn.id; historyBtn.nextFocusLeftId = overlayBtn.id; historyBtn.nextFocusRightId = sRow.id
        listOf(sRow, aRow, tRow, eRow, rRow).forEach { it.nextFocusLeftId = historyBtn.id }
        skipCol.addView(skipCard); rightCol.addView(lookCard); rightCol.addView(genCard)
        cols.addView(leftCol); cols.addView(skipCol); cols.addView(rightCol)
        val sv = ScrollView(this).apply { isVerticalScrollBarEnabled = false; clipChildren = false; clipToPadding = false; layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f) }
        sv.addView(cols, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT)); rootLayout.addView(sv)

        historyModal = FrameLayout(this).apply { setBackgroundColor(0xD905080F.toInt()); visibility = View.GONE; isClickable = true; isFocusable = false; setPadding(dp(56), dp(24), dp(56), dp(24)) }
        val modalCard = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false; setPadding(dp(20), dp(14), dp(20), dp(14)); background = GradientDrawable().apply { setColor(0xFF111827.toInt()); cornerRadius = dp(14).toFloat(); setStroke(dp(1), 0xFF3B82F6.toInt()) } }
        val modalHead = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false; clipToPadding = false; setPadding(0, 0, 0, dp(8)) }
        val modalTitleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        modalTitleBox.addView(TextView(this).apply { text = "Recent Relay History"; textSize = 17f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE) })
        historyUrlView = TextView(this).apply { textSize = 11f; setTextColor(0xFF93C5FD.toInt()) }; modalTitleBox.addView(historyUrlView)
        historyCheckBtn = actionButton("Check All URLs", 0xFF059669.toInt(), 0xFF065F46.toInt()) { probeAllUrls() }.apply { id = View.generateViewId() }
        historyCloseBtn = actionButton("Close", 0xFF2563EB.toInt(), 0xFF1E3A8A.toInt()) { closeHistoryModal() }.apply { id = View.generateViewId() }
        historyCheckBtn.nextFocusLeftId = historyCheckBtn.id; historyCheckBtn.nextFocusRightId = historyCloseBtn.id; historyCheckBtn.nextFocusUpId = historyCheckBtn.id; historyCheckBtn.nextFocusDownId = historyCheckBtn.id; historyCheckBtn.nextFocusForwardId = historyCloseBtn.id
        historyCloseBtn.nextFocusLeftId = historyCheckBtn.id; historyCloseBtn.nextFocusRightId = historyCloseBtn.id; historyCloseBtn.nextFocusUpId = historyCloseBtn.id; historyCloseBtn.nextFocusDownId = historyCloseBtn.id; historyCloseBtn.nextFocusForwardId = historyCheckBtn.id
        modalHead.addView(modalTitleBox); modalHead.addView(historyCheckBtn, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(10) }); modalHead.addView(historyCloseBtn); modalCard.addView(modalHead)

        historyProbeView = TextView(this).apply { textSize = 11f; setTextColor(0xFFE2E8F0.toInt()); maxLines = 3; ellipsize = TextUtils.TruncateAt.END; setPadding(dp(12), dp(7), dp(12), dp(7)); background = GradientDrawable().apply { setColor(0xFF0B1220.toInt()); cornerRadius = dp(8).toFloat(); setStroke(dp(1), 0xFF243044.toInt()) } }
        modalCard.addView(historyProbeView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })

        historyListBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        modalCard.addView(historyListBox)
        historyModal.addView(modalCard, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))

        frame.addView(rootLayout, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        frame.addView(historyModal, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        setContentView(frame)

        if (Settings.canDrawOverlays(this)) firstSettingRow.requestFocus() else overlayBtn.requestFocus()
    }

    private fun refreshStatus() {
        val zidoo = ZidooContract.installed(this); val canOverlay = Settings.canDrawOverlays(this)
        if (zidoo != null) { zidooStatusView.text = "\u2713  Zidoo player ready (" + zidoo.pkg + ")"; zidooStatusView.setTextColor(0xFF34D399.toInt()) } else { zidooStatusView.text = "\u2717  Zidoo player not found"; zidooStatusView.setTextColor(0xFFF87171.toInt()) }
        if (canOverlay) { overlayStatusView.text = "\u2713  Display over video allowed"; overlayStatusView.setTextColor(0xFF34D399.toInt()); overlayBtn.text = "Display Permission (Allowed)" } else { overlayStatusView.text = "!  Permission needed to show Skip button over video"; overlayStatusView.setTextColor(0xFFFBBF24.toInt()); overlayBtn.text = "Allow Display Over Video" }
        val ready = (zidoo != null && canOverlay)
        val dotColor = if (ready) 0xFF34D399.toInt() else 0xFFFBBF24.toInt()
        val bgColor = if (ready) 0x1F34D399 else 0x1FFBBF24; val strokeColor = if (ready) 0x5534D399 else 0x55FBBF24
        (headerDot.background as GradientDrawable).setColor(dotColor); headerBadgeText.setTextColor(dotColor); headerBadgeText.text = if (ready) "READY" else "SETUP NEEDED"
        (headerBadge.background as GradientDrawable).apply { setColor(bgColor); setStroke(dp(1), strokeColor) }

        val latest = RelayHistory.latest(this)
        if (latest == null) {
            latestTitleView.text = "Nothing played yet"
            latestDetailView.text = "Play any NuvioTV stream via External Player to see segments here."
        } else {
            latestTitleView.text = latest.title + "   (" + latest.time + ")"
            val u = if (latest.urlInfo.isNotBlank()) latest.urlInfo else latest.target
            latestDetailView.text = latest.segmentsSummary + "  \u2022  " + u
        }
        historyBtn.text = "History (" + RelayHistory.count(this) + "/10)"
        refreshSettingsLabels()
    }

    private fun openHistoryModal() {
        rootLayout.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        historyListBox.removeAllViews()
        val list = RelayHistory.snapshot(this)
        if (list.isEmpty()) {
            historyListBox.addView(TextView(this).apply { text = "No relays recorded yet."; textSize = 13f; setTextColor(0xFF94A3B8.toInt()); setPadding(0, dp(8), 0, dp(8)) })
            lastProbeText = "No relayed URLs recorded yet."
            historyProbeView.text = lastProbeText
        } else {
            list.forEachIndexed { i, item ->
                val isFirst = (i == 0)
                val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(10), if (isFirst) dp(6) else dp(3), dp(10), if (isFirst) dp(6) else dp(3)); background = GradientDrawable().apply { setColor(if (isFirst) 0xFF1E293B.toInt() else 0xFF0F172A.toInt()); cornerRadius = dp(6).toFloat(); if (isFirst) setStroke(dp(1), 0x883B82F6.toInt()) }; layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(2) } }
                val num = TextView(this).apply { text = if (isFirst) "#1 LATEST" else "#" + (i + 1); textSize = 10.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(if (isFirst) 0xFF60A5FA.toInt() else 0xFF64748B.toInt()) }
                row.addView(num, LinearLayout.LayoutParams(dp(58), LinearLayout.LayoutParams.WRAP_CONTENT))
                val mid = TextView(this).apply { text = item.time + " \u2022 " + item.title + " \u2014 " + item.segmentsSummary; textSize = if (isFirst) 11.5f else 10.5f; setTextColor(if (isFirst) Color.WHITE else 0xFFCBD5E1.toInt()); maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
                row.addView(mid, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                val tgt = TextView(this).apply { text = if (item.urlInfo.isNotBlank()) item.urlInfo else item.target; textSize = 10f; setTextColor(0xFF94A3B8.toInt()); maxLines = 1; ellipsize = TextUtils.TruncateAt.START; maxWidth = dp(250); setPadding(dp(8), 0, 0, 0) }
                row.addView(tgt); historyListBox.addView(row)
            }
            historyProbeView.text = "Ready to check " + list.size + " saved URL(s). Click Check All URLs, then copy the full hop report in your browser."
        }
        startWebServer()
        historyModal.visibility = View.VISIBLE
        if (list.isNotEmpty()) historyCheckBtn.requestFocus() else historyCloseBtn.requestFocus()
    }

    private fun closeHistoryModal() {
        stopWebServer()
        historyModal.visibility = View.GONE
        rootLayout.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        historyBtn.requestFocus()
    }

    private fun probeAllUrls() {
        if (probing) return
        val list = RelayHistory.snapshot(this)
        if (list.isEmpty()) { lastProbeText = "No relayed URLs recorded yet."; historyProbeView.text = lastProbeText; return }
        probing = true
        Executors.newSingleThreadExecutor().execute {
            try {
                val report = StringBuilder()
                val shortList = mutableListOf<String>()
                list.forEachIndexed { idx, item ->
                    mainHandler.post { if (::historyProbeView.isInitialized) historyProbeView.text = "Checking " + (idx + 1) + "/" + list.size + ": " + item.title + " ..." }
                    report.append("#").append(idx + 1).append(" [").append(item.time).append("] ").append(item.title).append("\n")
                    report.append("   Segments: ").append(item.segmentsSummary).append("\n")
                    report.append("   Target: ").append(item.target).append(" | URL: ").append(item.urlInfo).append(" | Headers: ").append(item.headersInfo).append("\n")
                    val startUrl = item.rawUrl
                    if (startUrl.isBlank()) {
                        report.append("   Raw URL: (none)\n\n")
                        shortList += "#" + (idx + 1) + ": no-raw-url"
                        return@forEachIndexed
                    }
                    var cur = startUrl
                    val ua = item.rawHeaders.firstOrNull { it.lowercase(Locale.US).startsWith("user-agent:") }?.substringAfter(":")?.trim()
                    val codes = mutableListOf<String>()
                    var finalType = ""
                    for (hop in 1..5) {
                        val unsafe = findUnsafeChars(cur)
                        report.append("   Hop ").append(hop).append(": ").append(redactUrl(cur))
                        if (unsafe.isNotEmpty()) report.append(" [UNSAFE_CHARS: ").append(unsafe).append("]")
                        report.append("\n")
                        var conn: HttpURLConnection? = null
                        try {
                            conn = (URL(cur).openConnection() as HttpURLConnection).apply {
                                instanceFollowRedirects = false; connectTimeout = 4000; readTimeout = 4000; requestMethod = "GET"
                                setRequestProperty("Range", "bytes=0-0")
                                if (!ua.isNullOrBlank()) setRequestProperty("User-Agent", ua)
                            }
                            val code = conn.responseCode
                            val ctype = conn.contentType ?: "none"
                            val clen = conn.getHeaderField("Content-Range") ?: conn.getHeaderField("Content-Length") ?: "?"
                            val loc = conn.getHeaderField("Location")
                            codes += code.toString()
                            finalType = ctype.substringBefore(";").trim()
                            report.append("    -> HTTP ").append(code).append(" | Type: ").append(ctype).append(" | Len: ").append(clen).append("\n")
                            if (code in 300..399 && !loc.isNullOrBlank()) { cur = URL(URL(cur), loc).toString(); continue }
                            break
                        } catch (e: Exception) {
                            codes += e.javaClass.simpleName
                            report.append("    -> ERROR: ").append(e.javaClass.simpleName).append(": ").append(e.message ?: "").append("\n")
                            break
                        } finally { conn?.disconnect() }
                    }
                    report.append("\n")
                    shortList += "#" + (idx + 1) + " " + item.title.take(14) + ": " + codes.joinToString("->") + " (" + finalType + ")"
                }
                lastProbeText = report.toString().trim()
                val screenLine = "Checked " + list.size + ": " + shortList.joinToString("  |  ")
                mainHandler.post { if (::historyProbeView.isInitialized) historyProbeView.text = screenLine }
            } finally { probing = false }
        }
    }

    private fun buildWebReport(): String {
        val sb = StringBuilder()
        sb.append("=== Nuvio Zidoo Relay v2 Diagnostics ===\n"); sb.append("Recent polls (newest last):\n").append(PollLog.dump()).append("\n\n")
        sb.append("Live :9529 getPlayStatus: ").append(ZidooContract.getPlayStatus()?.toString() ?: "not playing").append("\n\n")
        if (lastProbeText.startsWith("#1")) {
            sb.append(lastProbeText).append("\n")
        } else {
            sb.append("History (").append(RelayHistory.count(this)).append("/10):\n")
            RelayHistory.snapshot(this).forEachIndexed { i, it ->
                sb.append("#").append(i + 1).append(" [").append(it.time).append("] ").append(it.title).append("\n")
                sb.append("   Segments: ").append(it.segmentsSummary).append("\n")
                sb.append("   Target: ").append(it.target).append(" | URL: ").append(it.urlInfo).append(" | Headers: ").append(it.headersInfo).append("\n")
                sb.append("   Raw URL: ").append(redactUrl(it.rawUrl.ifBlank { it.urlInfo })).append("\n\n")
            }
        }
        return sb.toString()
    }

    private fun startWebServer() {
        stopWebServer()
        val ip = localIpAddress()
        val ss = runCatching { ServerSocket(9530) }.getOrNull() ?: runCatching { ServerSocket(0) }.getOrNull()
        if (ss == null) { historyUrlView.text = "Saved locally (newest first, keeps last 10)"; return }
        webSocket = ss
        val webAddress = ip + ":" + ss.localPort
        historyUrlView.text = "Copy full log in browser: http://" + webAddress + "  (saved locally, max 10)"
        Executors.newSingleThreadExecutor().execute {
            while (!ss.isClosed) {
                try {
                    val sock = ss.accept()
                    Executors.newSingleThreadExecutor().execute {
                        try {
                            val reader = BufferedReader(InputStreamReader(sock.getInputStream()))
                            val reqLine = reader.readLine() ?: ""
                            val report = buildWebReport()
                            val isRaw = reqLine.contains("/raw")
                            val body = if (isRaw) report else ("<!doctype html><html><head><meta charset=\"utf-8\"><title>Nuvio Zidoo Relay Log</title><style>body{background:#0b101b;color:#e2e8f0;font-family:monospace;padding:24px}button{background:#2563eb;color:#fff;border:0;padding:10px 16px;border-radius:8px;font-weight:bold;cursor:pointer;margin-bottom:12px}pre{background:#111827;border:1px solid #243044;padding:16px;border-radius:10px;white-space:pre-wrap;word-break:break-all}</style></head><body><h2>Nuvio Zidoo Relay - Diagnostics</h2><button id=\"cp\">Copy All</button><pre id=\"log\">" + escapeHtml(report) + "</pre><script>document.getElementById(\"cp\").onclick=function(){var r=document.createRange();r.selectNodeContents(document.getElementById(\"log\"));var s=window.getSelection();s.removeAllRanges();s.addRange(r);document.execCommand(\"copy\");this.innerText=\"Copied!\";};</script></body></html>")
                            val bytes = body.toByteArray(Charsets.UTF_8)
                            val ctype = if (isRaw) "text/plain; charset=utf-8" else "text/html; charset=utf-8"
                            val hdr = "HTTP/1.1 200 OK\r\nContent-Type: " + ctype + "\r\nContent-Length: " + bytes.size + "\r\nConnection: close\r\n\r\n"
                            val out = sock.getOutputStream(); out.write(hdr.toByteArray(Charsets.US_ASCII)); out.write(bytes); out.flush()
                        } catch (_: Exception) {} finally { runCatching { sock.close() } }
                    }
                } catch (_: Exception) { break }
            }
        }
    }

    private fun stopWebServer() { runCatching { webSocket?.close() }; webSocket = null }
    private fun localIpAddress(): String = runCatching {
        val ifaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching "127.0.0.1"
        for (iface in Collections.list(ifaces)) {
            if (!iface.isUp || iface.isLoopback) continue
            for (addr in Collections.list(iface.inetAddresses)) {
                if (!addr.isLoopbackAddress && addr is Inet4Address) return@runCatching addr.hostAddress ?: continue
            }
        }
        "127.0.0.1"
    }.getOrDefault("127.0.0.1")

    private fun redactUrl(url: String): String {
        if (url.isBlank()) return ""
        val qIdx = url.indexOf("?")
        if (qIdx < 0) return url
        val base = url.substring(0, qIdx)
        val query = url.substring(qIdx + 1).split("&").joinToString("&") { pair ->
            val eq = pair.indexOf("=")
            if (eq > 0) {
                val k = pair.substring(0, eq).lowercase(Locale.US)
                if (k in setOf("token", "apikey", "api_key", "key", "pass", "password", "auth", "sig", "signature", "secret")) pair.substring(0, eq) + "=***" else pair
            } else pair
        }
        return base + "?" + query
    }

    private fun findUnsafeChars(url: String): String {
        val found = mutableListOf<String>()
        for (i in url.indices) {
            val c = url[i].code
            when (c) {
                32 -> found.add("SPACE")
                35 -> found.add("#")
                91, 93 -> found.add("BRACKET")
                123, 125 -> found.add("BRACE")
                else -> if (c < 32 || c >= 127) found.add("NON_ASCII")
            }
        }
        return found.distinct().joinToString(",")
    }

    private fun escapeHtml(s: String): String = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    private fun refreshSettingsLabels() {
        timeoutValView.text = RelayPrefs.timeoutSec(this).toString() + "s"
        val scope = RelayPrefs.segmentScope(this)
        scopeValView.text = when (scope) { RelayPrefs.SCOPE_INTRO -> "Intro only"; RelayPrefs.SCOPE_CREDITS -> "Credits only"; else -> "Intro + Credits" }
        nameValView.text = if (RelayPrefs.nameStyle(this) == 0) "ON" else "OFF"; optViews.forEach { (v, f) -> v.text = f() }; earlyRow?.alpha = if (RelayPrefs.getOpt(this, "auto_skip", 0) != 0) 0.45f else 1f
        val fallback = RelayPrefs.fallbackEnabled(this)
        fallbackValView.text = if (fallback) "ON" else "OFF"
        (fallbackValView.background as GradientDrawable).setColor(if (fallback) 0x3334D399 else 0x33F87171)
        fallbackValView.setTextColor(if (fallback) 0xFF6EE7B7.toInt() else 0xFFFCA5A5.toInt())
    }

    private fun startAnimations() {
        stopAnimations()
        dotAnimator = ObjectAnimator.ofFloat(headerDot, "alpha", 1f, 0.3f).apply { duration = 900L; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE; start() }
        restartPreview()
    }

    private fun stopAnimations() {
        dotAnimator?.cancel(); dotAnimator = null
        previewTick?.let { mainHandler.removeCallbacks(it) }; previewTick = null
    }

    private fun restartPreview() { }

    private fun popBadge(v: View) { v.scaleX = 0.88f; v.scaleY = 0.88f; v.animate().scaleX(1f).scaleY(1f).setDuration(180L).setInterpolator(OvershootInterpolator(2f)).start() }
    private fun attachFocusAnim(v: View) { v.setOnFocusChangeListener { view, hasFocus -> val s = if (hasFocus) 1.015f else 1f; view.animate().scaleX(s).scaleY(s).setDuration(130L).start(); view.elevation = if (hasFocus) dp(6).toFloat() else 0f } }

    private fun testSkipButton() { val ov = testOverlay ?: SkipOverlay(this).also { testOverlay = it }; val auto = RelayPrefs.getOpt(this, "auto_skip", 0) != 0; val seg = SkipSegment("intro", "Skip Intro", false, 0L, 90000L); val ok = ov.show(seg, 92000L, RelayPrefs.timeoutSec(this), auto, RelayPrefs.overlayScale(this), RelayPrefs.pillDark(this), RelayPrefs.animMode(this), { Toast.makeText(this, "Would skip to 1:32", Toast.LENGTH_SHORT).show() }, { Toast.makeText(this, "Button hidden", Toast.LENGTH_SHORT).show() }); if (!ok) { Toast.makeText(this, "Allow display over other apps first", Toast.LENGTH_LONG).show() } }
    private fun openOverlaySettings() {
        val ok = runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + packageName))); true }.getOrDefault(false)
        if (!ok && !runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)); true }.getOrDefault(false)) Toast.makeText(this, "Open Settings \u2192 Apps \u2192 Special app access \u2192 Display over other apps", Toast.LENGTH_LONG).show()
    }

    private fun card(bottomGapDp: Int): LinearLayout = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false; setPadding(dp(18), dp(14), dp(18), dp(14)); background = GradientDrawable().apply { setColor(0xCC111827.toInt()); cornerRadius = dp(12).toFloat(); setStroke(dp(1), 0xFF243044.toInt()) }; layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(bottomGapDp) } }
    private fun sectionTitle(label: String): TextView = TextView(this).apply { text = label; textSize = 11f; typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF60A5FA.toInt()); setPadding(0, 0, 0, dp(6)) }
    private fun statusLine(): TextView = TextView(this).apply { textSize = 13f; setTextColor(Color.WHITE); setPadding(0, dp(2), 0, dp(2)) }
    private fun bodyLine(msg: String): TextView = TextView(this).apply { text = msg; textSize = 12f; setTextColor(0xFFCBD5E1.toInt()); setPadding(0, dp(2), 0, dp(2)) }
    private fun actionButton(label: String, focusCol: Int, normCol: Int, onClick: () -> Unit): TextView = TextView(this).apply { text = label; textSize = 12.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER; setPadding(dp(16), dp(8), dp(16), dp(8)); isFocusable = true; isFocusableInTouchMode = true; isClickable = true; background = focusableBg(focusCol, normCol, 8); attachFocusAnim(this); setOnClickListener { onClick() } }

    private fun settingRow(title: String, subtitle: String, onClick: () -> Unit): Pair<View, TextView> {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(7), dp(12), dp(7)); isFocusable = true; isFocusableInTouchMode = true; isClickable = true; background = focusableBg(0xFF1E293B.toInt(), 0xFF151E2E.toInt(), 9); layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(5); leftMargin = dp(2); rightMargin = dp(2) }; attachFocusAnim(this); setOnClickListener { onClick() } }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f) }
        left.addView(TextView(this).apply { text = title; textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE) })
        left.addView(TextView(this).apply { text = subtitle; textSize = 10.5f; setTextColor(0xFF94A3B8.toInt()) })
        val valueView = TextView(this).apply { textSize = 12.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF93C5FD.toInt()); setPadding(dp(11), dp(4), dp(11), dp(4)); background = GradientDrawable().apply { setColor(0x333B82F6); cornerRadius = dp(12).toFloat() } }
        row.addView(left); row.addView(valueView, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(10) }); return row to valueView
    }

    private fun focusableBg(focusedColor: Int, normalColor: Int, radiusDp: Int): StateListDrawable {
        val focused = GradientDrawable().apply { setColor(focusedColor); cornerRadius = dp(radiusDp).toFloat(); setStroke(dp(2), 0xFF93C5FD.toInt()) }
        val normal = GradientDrawable().apply { setColor(normalColor); cornerRadius = dp(radiusDp).toFloat(); setStroke(dp(1), 0xFF243044.toInt()) }
        return StateListDrawable().apply { addState(intArrayOf(android.R.attr.state_focused), focused); addState(intArrayOf(android.R.attr.state_selected), focused); addState(intArrayOf(), normal) }
    }

    private fun dp(v: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private class MiniRingView(context: Context, initialSec: Int) : View(context) {
        private var fraction = 1f; private var secondsLeft = initialSec; private val oval = RectF()
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0x33111111 }
        private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = 0xFF111111.toInt() }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF111111.toInt(); textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

        fun update(frac: Float, sec: Int) { fraction = frac.coerceIn(0f, 1f); secondsLeft = sec.coerceAtLeast(0); invalidate() }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val stroke = width * 0.13f; trackPaint.strokeWidth = stroke; arcPaint.strokeWidth = stroke; textPaint.textSize = height * 0.48f
            val pad = stroke / 2f + 1f; oval.set(pad, pad, width - pad, height - pad)
            canvas.drawArc(oval, 0f, 360f, false, trackPaint); canvas.drawArc(oval, -90f, 360f * fraction, false, arcPaint)
            val y = height / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(secondsLeft.toString(), width / 2f, y, textPaint)
        }
    }
}