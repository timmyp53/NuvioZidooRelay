package com.tim.relay

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale

class SkipOverlay(private val context: Context) {
    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var rootView: View? = null
    private var leaving: View? = null
    private var tickRunnable: Runnable? = null
    private var animMode = 0
    val showing: Boolean get() = rootView != null

    /**
     * pausedHold = true: used while the video is paused. No countdown, never auto-skips.
     * Play/Pause keys call onResume, OK calls onSkip, any other key calls onDismiss.
     */
    fun show(
        segment: SkipSegment,
        targetMs: Long,
        timeoutSec: Int,
        auto: Boolean,
        scale: Float,
        dark: Boolean,
        anim: Int,
        onSkip: () -> Unit,
        onDismiss: () -> Unit,
        pausedHold: Boolean = false,
        onResume: () -> Unit = {}
    ): Boolean {
        dismiss()
        if (!Settings.canDrawOverlays(context)) return false
        animMode = anim
        val hold = pausedHold
        val totalMs = timeoutSec * 1000L
        val startElapsed = SystemClock.elapsedRealtime()
        fun d(v: Int): Int = (TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics) * scale).toInt()
        val pad = dp(28)

        val txt = if (dark) 0xFFF9FAFB.toInt() else 0xFF111111.toInt()
        val pillBg = if (dark) 0xF21F2937.toInt() else 0xF2FFFFFF.toInt()
        val arcCol = if (dark) 0xFF34D399.toInt() else 0xFF059669.toInt()
        val track = (txt and 0x00FFFFFF) or 0x33000000
        val ring = CountdownRingView(context, timeoutSec, arcCol, track, txt)
        val glyph = PauseGlyphView(context, txt)

        val container = object : LinearLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (rootView !== this) return true
                val k = event.keyCode
                if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE) {
                    return super.dispatchKeyEvent(event)
                }
                if (event.action == KeyEvent.ACTION_DOWN) {
                    val isOk = k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER || k == KeyEvent.KEYCODE_NUMPAD_ENTER
                    val isPlayKey = k == KeyEvent.KEYCODE_MEDIA_PLAY || k == KeyEvent.KEYCODE_MEDIA_PAUSE || k == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                    if (isOk) {
                        close(true); onSkip()
                    } else if (hold && isPlayKey) {
                        close(true); onResume()
                    } else {
                        close(true); onDismiss()
                    }
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            isFocusable = true
            isFocusableInTouchMode = true
            clipChildren = false
            clipToPadding = false
            setPadding(pad, pad, pad, pad)
        }

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(d(16), d(10), d(20), d(10))
            background = GradientDrawable().apply { setColor(pillBg); cornerRadius = d(28).toFloat(); if (dark) setStroke(dp(1), 0x66FFFFFF) }
            elevation = d(6).toFloat()
            setOnClickListener { close(true); onSkip() }
        }
        val lead: View = if (hold) glyph else ring
        pill.addView(lead, LinearLayout.LayoutParams(d(28), d(28)).apply { marginEnd = d(10) })
        val label = if (auto && !hold) "Skipping " + segment.label.removePrefix("Skip ").lowercase(Locale.US) + "\u2026" else segment.label
        pill.addView(TextView(context).apply { text = label; textSize = 17f * scale; typeface = Typeface.DEFAULT_BOLD; setTextColor(txt) })

        val hintText = when {
            hold -> "OK \u2192 Skip to ${formatTime(targetMs)}  \u2022  Play \u2192 Resume  \u2022  Other key \u2192 Hide"
            auto -> "OK \u2192 Skip now  \u2022  Any other key \u2192 Cancel"
            else -> "OK \u2192 Skip to ${formatTime(targetMs)}  \u2022  Any other key \u2192 Hide"
        }
        val hint = TextView(context).apply {
            text = hintText
            textSize = 12f * scale
            setTextColor(0xFFE5E7EB.toInt())
            setPadding(d(12), d(5), d(12), d(5))
            background = GradientDrawable().apply { setColor(0xCC111827.toInt()); cornerRadius = d(12).toFloat(); if (dark) setStroke(dp(1), 0x66FFFFFF) }
        }
        container.addView(pill)
        container.addView(hint, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = d(6) })

        @Suppress("DEPRECATION") val type = if (Build.VERSION.SDK_INT >= 26) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, type,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = (dp(40) - pad).coerceAtLeast(0)
            y = (dp(40) - pad).coerceAtLeast(0)
        }

        return try {
            container.alpha = if (anim == 0) 1f else 0f
            if (anim == 2) container.translationY = dp(30).toFloat()
            wm.addView(container, lp)
            rootView = container
            container.requestFocus()
            if (anim != 0) { container.animate().alpha(1f).translationY(0f).setDuration(200L).start() }
            if (!hold) {
                val ticker = object : Runnable {
                    override fun run() {
                        if (rootView !== container) return
                        val remMs = (totalMs - (SystemClock.elapsedRealtime() - startElapsed)).coerceAtLeast(0L)
                        ring.update(remMs.toFloat() / totalMs.toFloat(), ((remMs + 999L) / 1000L).toInt())
                        if (remMs <= 0L) {
                            close(true)
                            if (auto) { onSkip() } else { onDismiss() }
                        } else {
                            mainHandler.postDelayed(this, 100L)
                        }
                    }
                }
                tickRunnable = ticker
                mainHandler.postDelayed(ticker, 100L)
            }
            true
        } catch (e: Exception) { rootView = null; false }
    }

    fun dismiss() {
        tickRunnable?.let { mainHandler.removeCallbacks(it) }
        tickRunnable = null
        leaving?.let { lv -> lv.animate().cancel(); runCatching { wm.removeViewImmediate(lv) } }
        leaving = null
        val v = rootView ?: return
        rootView = null
        v.animate().cancel()
        runCatching { wm.removeViewImmediate(v) }
    }

    fun hide() { close(true) }

    private fun close(animated: Boolean) {
        tickRunnable?.let { mainHandler.removeCallbacks(it) }
        tickRunnable = null
        val v = rootView ?: return
        rootView = null
        if (!animated || animMode == 0) { runCatching { wm.removeViewImmediate(v) }; return }
        leaving = v
        v.animate().alpha(0f).translationY(if (animMode == 2) dp(30).toFloat() else 0f).setDuration(200L).withEndAction {
            if (leaving === v) { leaving = null }
            runCatching { wm.removeViewImmediate(v) }
        }.start()
    }

    private fun dp(v: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), context.resources.displayMetrics).toInt()

    private fun formatTime(ms: Long): String {
        val s = (ms / 1000L).coerceAtLeast(0L)
        val h = s / 3600L
        val m = (s % 3600L) / 60L
        val r = s % 60L
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, r) else String.format(Locale.US, "%d:%02d", m, r)
    }

    private class PauseGlyphView(context: Context, tint: Int) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = tint }
        private val r = RectF()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val barW = w * 0.2f
            val top = h * 0.22f
            val bot = h * 0.78f
            r.set(w * 0.28f, top, w * 0.28f + barW, bot)
            canvas.drawRoundRect(r, barW / 3f, barW / 3f, p)
            r.set(w * 0.72f - barW, top, w * 0.72f, bot)
            canvas.drawRoundRect(r, barW / 3f, barW / 3f, p)
        }
    }

    private class CountdownRingView(context: Context, initialSec: Int, arcColor: Int, trackColor: Int, textColor: Int) : View(context) {
        private var fraction = 1f
        private var secondsLeft = initialSec
        private val oval = RectF()
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = trackColor }
        private val arcPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = arcColor }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = textColor; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }

        fun update(frac: Float, sec: Int) { fraction = frac.coerceIn(0f, 1f); secondsLeft = sec.coerceAtLeast(0); invalidate() }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val stroke = width * 0.12f
            trackPaint.strokeWidth = stroke
            arcPaint.strokeWidth = stroke
            textPaint.textSize = height * 0.46f
            val pd = stroke / 2f + 1f
            oval.set(pd, pd, width - pd, height - pd)
            canvas.drawArc(oval, 0f, 360f, false, trackPaint)
            canvas.drawArc(oval, -90f, 360f * fraction, false, arcPaint)
            val y = height / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(secondsLeft.toString(), width / 2f, y, textPaint)
        }
    }
}