package com.tim.relay

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.abs

object PollLog {
    private val q = java.util.ArrayDeque<String>()
    @Synchronized fun add(s: String) {
        q.addLast("t=" + (SystemClock.elapsedRealtime() / 1000L) + "s " + s)
        while (q.size > 300) { q.removeFirst() }
    }
    @Synchronized fun dump(): String = if (q.isEmpty()) "(none yet)" else q.joinToString("\n")
}

class SkipSessionService : Service() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var executor: ScheduledExecutorService? = null
    private var overlay: SkipOverlay? = null

    @Volatile private var activeSegments: List<SkipSegment> = emptyList()
    @Volatile private var timeoutSec: Int = 7
    @Volatile private var boundFileKey: String? = null
    @Volatile private var startedMs: Long = 0L
    @Volatile private var stoppedStreak: Int = 0
    @Volatile private var overlayDeniedLogged: Boolean = false
    @Volatile private var keepLoopback: Boolean = false
    @Volatile private var autoMode: Int = 0
    @Volatile private var leadMs: Long = 0L
    @Volatile private var showAgain: Boolean = false
    @Volatile private var visibleKey: String? = null
    @Volatile private var ownSeekUntil: Long = 0L

    // poll-thread state
    private var lastPos: Long = -1L
    private var lastWall: Long = 0L
    private var seeking: Boolean = false
    private var lastSeekWall: Long = 0L
    private val handledKeys: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val rearmed: MutableSet<String> = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        overlay = SkipOverlay(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundNotification()
        stopPoller()
        val rawSegments = intent?.getStringExtra(EXTRA_SKIP_SEGMENTS)
        activeSegments = SkipSegmentsParser.parse(rawSegments, RelayPrefs.segmentScope(this))
        keepLoopback = intent?.getBooleanExtra(EXTRA_KEEP_LOOPBACK, false) ?: false
        timeoutSec = RelayPrefs.timeoutSec(this)
        autoMode = RelayPrefs.getOpt(this, "auto_skip", 0)
        leadMs = if (autoMode == 0) RelayPrefs.earlyMs(this) else 0L
        showAgain = RelayPrefs.getOpt(this, "show_again", 0) == 1
        PollLog.add("SESSION start segs=" + activeSegments.size + " showAgain=" + showAgain + " auto=" + autoMode)

        boundFileKey = null
        startedMs = SystemClock.elapsedRealtime()
        stoppedStreak = 0
        overlayDeniedLogged = false
        handledKeys.clear()
        rearmed.clear()
        lastPos = -1L
        lastWall = 0L
        seeking = false
        lastSeekWall = 0L
        visibleKey = null
        ownSeekUntil = 0L

        if (activeSegments.isEmpty() && !keepLoopback) { stopSelf(); return START_NOT_STICKY }
        val exec = Executors.newSingleThreadScheduledExecutor()
        executor = exec
        loop(exec, 1500L)
        return START_NOT_STICKY
    }

    private fun loop(exec: ScheduledExecutorService, delayMs: Long) {
        try {
            exec.schedule(Runnable {
                val next = try {
                    pollOnce()
                } catch (e: Throwable) {
                    PollLog.add("EXCEPTION " + e.javaClass.simpleName + ": " + (e.message ?: ""))
                    1500L
                }
                if (executor === exec && !exec.isShutdown) { loop(exec, next) }
            }, delayMs, TimeUnit.MILLISECONDS)
        } catch (e: Exception) { }
    }

    private fun hideOverlay() {
        visibleKey = null
        mainHandler.post { overlay?.hide() }
    }

    private fun pollOnce(): Long {
        val status = ZidooContract.getPlayStatus()
        val now = SystemClock.elapsedRealtime()
        val elapsed = now - startedMs

        if (status == null) {
            if (boundFileKey != null || elapsed > 40000L) {
                stoppedStreak++
                if (stoppedStreak >= 2) { shutdownSelf() }
            }
            PollLog.add("no status streak=" + stoppedStreak)
            return 1500L
        }
        stoppedStreak = 0

        if (boundFileKey == null) {
            boundFileKey = status.fileKey
        } else if (status.fileKey.isNotBlank() && boundFileKey!!.isNotBlank() && status.fileKey != boundFileKey) {
            PollLog.add("file changed, shutting down")
            shutdownSelf()
            return 1500L
        }
        if (activeSegments.isEmpty()) { return 3500L }

        val posMs = status.positionMs
        val durMs = status.durationMs
        if (durMs <= 0L) { return 1500L }

        // ---- seek detection (FFW and RWD): actual position vs expected position
        var seekDiff = 0L
        var seekNow = false
        if (showAgain && lastPos >= 0L) {
            val expected = lastPos + (now - lastWall)
            seekDiff = posMs - expected
            if (abs(seekDiff) > SEEK_THRESHOLD_MS) seekNow = true
        }
        lastPos = posMs
        lastWall = now

        if (seekNow) {
            if (now < ownSeekUntil) {
                PollLog.add("own seek ignored")
            } else {
                seeking = true
                lastSeekWall = now
                PollLog.add((if (seekDiff > 0) "SEEK+ " else "SEEK- ") + "pos=" + posMs + " diff=" + seekDiff)
                if (visibleKey != null) hideOverlay()
                return 500L
            }
        }

        if (seeking) {
            if (now - lastSeekWall < SETTLE_MS) { return 500L }
            seeking = false
            var n = 0
            for (s in activeSegments) {
                if (s.endMs - 1500L > posMs && handledKeys.remove(s.key)) { rearmed.add(s.key); n++ }
            }
            PollLog.add("SETTLED pos=" + posMs + " rearmed=" + n)
        }

        // ---- hide the visible button if the position left its window
        val vk = visibleKey
        if (vk != null) {
            val cur = activeSegments.firstOrNull { it.key == vk }
            val showingNow = overlay?.showing == true
            if (cur == null || !showingNow) {
                visibleKey = null
            } else if (posMs < (cur.startMs - leadMs).coerceAtLeast(0L) || posMs > cur.endMs) {
                hideOverlay()
            }
        }

        // ---- normal show
        val base = if (showAgain) 1000L else 1500L
        val seg = activeSegments.firstOrNull { s ->
            !handledKeys.contains(s.key) &&
                posMs >= (s.startMs - leadMs).coerceAtLeast(0L) &&
                posMs <= s.endMs - 1500L
        }
        val nearEdge = activeSegments.any { s ->
            abs(posMs - (s.startMs - leadMs)) < 5000L || abs(posMs - (s.endMs - 1500L)) < 5000L
        }
        val next = if (nearEdge) 500L else base
        PollLog.add("pos=" + posMs + " dur=" + durMs + " st=" + status.state + " next=" + next + "ms" + (if (seg != null) " SHOW " + seg.key else ""))
        if (seg == null) { return next }

        handledKeys.add(seg.key)
        val auto = !rearmed.contains(seg.key) && (autoMode == 2 || (autoMode == 1 && seg.autoOk))
        val targetMs = if (seg.endMs >= durMs - 1500L) (durMs - 1000L).coerceAtLeast(posMs) else seg.endMs
        visibleKey = seg.key
        mainHandler.post {
            val ov = overlay ?: return@post
            if (!Settings.canDrawOverlays(this)) {
                if (!overlayDeniedLogged) {
                    overlayDeniedLogged = true
                    RelayHistory.updateLatestNote(this, "Display over video permission missing")
                }
                visibleKey = null
                return@post
            }
            ov.show(
                seg, targetMs, timeoutSec, auto,
                RelayPrefs.overlayScale(this), RelayPrefs.pillDark(this), RelayPrefs.animMode(this),
                {
                    visibleKey = null
                    handledKeys.add(seg.key)
                    ownSeekUntil = SystemClock.elapsedRealtime() + 4000L
                    Executors.newSingleThreadExecutor().execute {
                        Log.i(TAG, "seekTo -> " + ZidooContract.seekTo(targetMs))
                    }
                },
                {
                    visibleKey = null
                    Log.i(TAG, "dismissed " + seg.key)
                }
            )
        }
        return next
    }

    private fun shutdownSelf() {
        stopPoller()
        mainHandler.post { overlay?.dismiss(); stopSelf() }
    }

    private fun stopPoller() {
        executor?.shutdownNow()
        executor = null
        mainHandler.post { overlay?.dismiss() }
    }

    override fun onDestroy() {
        stopPoller()
        @Suppress("DEPRECATION") stopForeground(true)
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Playback Helper", NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        startForeground(
            NOTIF_ID,
            builder.setContentTitle("Nuvio Zidoo Relay")
                .setContentText("Watching Zidoo playback")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setOngoing(true)
                .build()
        )
    }

    companion object {
        private const val TAG = "SkipSession"
        private const val CHANNEL_ID = "relay_skip_channel"
        private const val NOTIF_ID = 9529
        private const val SEEK_THRESHOLD_MS = 2000L
        private const val SETTLE_MS = 450L
        const val EXTRA_SKIP_SEGMENTS = "skip_segments"
        const val EXTRA_KEEP_LOOPBACK = "keep_loopback"
    }
}