package com.manjul.glance.core.debug

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.view.MotionEvent
import android.view.View
import android.view.Window

/**
 * Numbers and overlays for finding out why something is slow or hard to hit.
 * Every use sits behind BuildConfig.DEBUG, so release builds do not contain this file at all.
 */
object Inspector {
    class Toggle(val label: String) {
        var on = false
    }

    val readings = Toggle("performance readings")
    val touchTargets = Toggle("touch targets")
    val surfaceBounds = Toggle("surface bounds")
    val redraws = Toggle("redrawn surfaces")
    val gestures = Toggle("gesture directions")
    val slow = Toggle("slow animations")
    val still = Toggle("no animations")
    val toggles = listOf(readings, touchTargets, surfaceBounds, redraws, gestures, slow, still)

    private const val FRAMES = 120
    private const val JANK_FACTOR = 1.5f
    private val frames = FloatArray(FRAMES) // Milliseconds, as a ring.
    private var frameCount = 0
    private var janky = 0
    private var inputMs = 0f
    private var drawMs = 0f
    private var layoutMs = 0f
    private var invalidations = 0
    private var hue = 0
    private var budgetMs = 16.7f
    var activeAnimations = 0
    var gesture = "none"
    var indexSize = 0

    private val overlayWanted get() = toggles.any { it.on && it !== slow && it !== still }
    private var overlay: Overlay? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.MONOSPACE }
    private val path = ArrayList<Float>()

    fun invalidated() {
        invalidations++
    }

    fun laidOut(nanos: Long) {
        layoutMs = nanos / 1e6f
    }

    /** Called at the end of a surface's own drawing. */
    fun drawn(surface: View, canvas: Canvas, nanos: Long, targets: List<RectF>) {
        drawMs = nanos / 1e6f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3f
        if (touchTargets.on) {
            paint.color = 0xFF00C8FF.toInt()
            for (bounds in targets) canvas.drawRect(bounds, paint)
        }
        if (surfaceBounds.on) {
            paint.color = 0xFFFF00AA.toInt()
            canvas.drawRect(2f, 2f, surface.width - 2f, surface.height - 2f, paint)
        }
        if (redraws.on) {
            // A new tint on every draw: what flickers is being redrawn.
            hue = (hue + 67) % 360
            canvas.drawColor(android.graphics.Color.HSVToColor(40, floatArrayOf(hue.toFloat(), 1f, 1f)))
        }
    }

    fun touched(event: MotionEvent) {
        if (!gestures.on) return
        if (event.actionMasked == MotionEvent.ACTION_DOWN) path.clear()
        path += event.x
        path += event.y
        overlay?.invalidate()
    }

    fun attach(activity: Activity): View {
        val metrics = Window.OnFrameMetricsAvailableListener { _, m, _ ->
            if (m.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return@OnFrameMetricsAvailableListener
            val total = m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6f
            frames[frameCount++ % FRAMES] = total
            if (total > budgetMs * JANK_FACTOR) janky++
            inputMs = m.getMetric(FrameMetrics.INPUT_HANDLING_DURATION) / 1e6f
        }
        val view = Overlay(activity) { wanted ->
            if (wanted) activity.window.addOnFrameMetricsAvailableListener(metrics, Handler(Looper.getMainLooper()))
            else activity.window.removeOnFrameMetricsAvailableListener(metrics)
        }
        overlay = view
        return view
    }

    fun detach(view: View) {
        if (overlay === view) overlay = null
    }

    fun changed() {
        frameCount = 0
        janky = 0
        invalidations = 0
        overlay?.update()
    }

    private class Overlay(context: Context, private val listen: (Boolean) -> Unit) : View(context) {
        private var listening = false
        private val refresh = object : Runnable {
            override fun run() {
                invalidate()
                postDelayed(this, REFRESH_MS)
            }
        }

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            visibility = GONE
        }

        fun update() {
            visibility = if (overlayWanted) VISIBLE else GONE
            removeCallbacks(refresh)
            if (readings.on != listening) {
                listening = readings.on
                listen(listening)
            }
            // The overlay causes four frames a second itself, only while it shows readings.
            if (readings.on) refresh.run()
            invalidate()
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            update()
        }

        override fun onDetachedFromWindow() {
            removeCallbacks(refresh)
            if (listening) listen(false)
            listening = false
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            if (gestures.on) drawPath(canvas)
            if (readings.on) drawReadings(canvas)
        }

        private fun drawPath(canvas: Canvas) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 6f
            paint.color = 0xFFFF6262.toInt()
            for (i in 2 until path.size - 1 step 2) canvas.drawLine(path[i - 2], path[i - 1], path[i], path[i + 1], paint)
        }

        private fun drawReadings(canvas: Canvas) {
            val density = resources.displayMetrics.density
            val rate = display?.refreshRate ?: 60f
            budgetMs = 1000f / rate
            val known = minOf(frameCount, FRAMES)
            val sorted = frames.copyOf(known).also { it.sort() }
            val runtime = Runtime.getRuntime()
            val lines = listOf(
                "%.0f Hz, budget %.1f ms".format(rate, budgetMs),
                if (known == 0) "no frames yet" else
                    "frame p50 %.1f  p95 %.1f  max %.1f".format(sorted[known / 2], sorted[known * 95 / 100], sorted[known - 1]),
                "janky $janky of $frameCount",
                "input %.1f  layout %.2f  draw %.2f".format(inputMs, layoutMs, drawMs),
                "heap %d MB  native %d MB".format(
                    (runtime.totalMemory() - runtime.freeMemory()) shr 20, Debug.getNativeHeapAllocatedSize() shr 20,
                ),
                "animations $activeAnimations  invalidations $invalidations",
                "gesture $gesture  apps $indexSize",
            )
            paint.style = Paint.Style.FILL
            paint.textSize = 11 * density
            val step = paint.textSize * 1.4f
            val top = 48 * density
            val left = 12 * density
            val chart = 40 * density
            paint.color = 0xD0000000.toInt()
            canvas.drawRect(0f, top, width.toFloat(), top + step * lines.size + chart + 20 * density, paint)
            paint.color = 0xFFFFFFFF.toInt()
            for ((i, line) in lines.withIndex()) canvas.drawText(line, left, top + step * (i + 1), paint)
            val base = top + step * lines.size + chart + 12 * density
            val bar = (width - left * 2) / FRAMES
            for (i in 0 until known) {
                val value = frames[(frameCount - known + i) % FRAMES]
                paint.color = if (value > budgetMs * JANK_FACTOR) 0xFFFF6262.toInt() else 0xFFDFFF00.toInt()
                canvas.drawRect(left + bar * i, base - chart * (value / (budgetMs * 3)).coerceAtMost(1f), left + bar * (i + 0.8f), base, paint)
            }
        }
    }

    private const val REFRESH_MS = 250L
}
