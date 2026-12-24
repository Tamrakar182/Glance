package com.manjul.glance.feature.drawer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.text.TextPaint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import com.manjul.glance.core.rendering.ScrollSurface
import com.manjul.glance.core.rendering.Target
import com.manjul.glance.core.storage.Align
import com.manjul.glance.core.storage.GlanceConfig
import com.manjul.glance.core.theme.Palette
import com.manjul.glance.core.typography.Type
import com.manjul.glance.core.typography.fit
import com.manjul.glance.core.typography.lineHeight

/** The drawer's list. Rows have one fixed height, so finding the visible ones is arithmetic. */
class AppListView(
    context: Context,
    private val type: Type,
    private val onOpen: (AppEntry, Target) -> Unit,
    private val onMenu: (AppEntry) -> Unit,
    private val onScroll: () -> Unit,
) : ScrollSurface(context) {
    private var config = GlanceConfig()
    private var palette = Palette.of(config)
    private var entries: List<AppEntry> = emptyList()
    private var searching = false

    private var names = arrayOfNulls<String>(0)
    private var nameX = FloatArray(0)
    private var namePaint = TextPaint()
    private var bestPaint = TextPaint()
    private var sectionPaint = TextPaint()
    private var rowHeight = 1f
    private var firstRow = 0f
    private var empty: String? = null

    private var letters: List<String> = emptyList()
    private var letterRows = IntArray(0)
    private var letterPaint = TextPaint()
    private var letterActivePaint = TextPaint()
    private var letterTop = 0f
    private var letterStep = 0f
    private var activeLetter = -1
    private val exclusion = listOf(Rect())

    override val surfaceTitle get() = "Apps"
    override val workName get() = "layout.drawer"
    override val focusColor get() = palette.accent

    fun style(config: GlanceConfig, palette: Palette) {
        this.config = config
        this.palette = palette
        hapticsEnabled = config.haptics
        longPressMs = config.longPressMs
        relayout()
    }

    fun show(entries: List<AppEntry>, searching: Boolean, keepPosition: Boolean) {
        this.entries = entries
        this.searching = searching
        if (!keepPosition) scrollToTop()
        relayout()
    }

    override fun onScrollStarted() = onScroll()

    override fun layoutContent() {
        if (!type.isReady) return
        namePaint = type.paint(config.drawerTextSp.toFloat(), 450, palette.primary)
        bestPaint = type.paint(
            config.drawerTextSp.toFloat(), 600, if (palette.isDark) palette.accent else palette.primary,
        )
        sectionPaint = type.paint(13f, 600, palette.secondary)
        rowHeight = maxOf(namePaint.lineHeight + dp(14), dp(48))
        firstRow = dp(8)
        names = arrayOfNulls(entries.size)
        nameX = FloatArray(entries.size)
        contentHeight = firstRow + rowHeight * entries.size + insets.bottom + dp(24)
        empty = if (entries.isEmpty() && searching) "No matching apps" else null
        for ((position, entry) in entries.withIndex()) {
            lateinit var target: Target
            target = Target(
                position, entry.label, longPressLabel = "Options",
                onLongPress = { onMenu(entry) },
                onTap = { onOpen(entry, target) },
            )
            val top = firstRow + rowHeight * position
            target.bounds.set(insets.left, top.toInt(), width - insets.right, (top + rowHeight).toInt())
            targets += target
        }
        layoutLetters()
    }

    private fun layoutLetters() {
        letters = emptyList()
        activeLetter = -1
        if (config.fastScroller && !searching && entries.isNotEmpty()) {
            letters = entries.map { it.section }.distinct()
            letterRows = IntArray(letters.size) { i -> entries.indexOfFirst { it.section == letters[i] } }
            letterPaint = type.paint(12f, 600, palette.secondary)
            letterActivePaint = type.paint(12f, 800, if (palette.isDark) palette.accent else palette.primary)
            val available = height - insets.bottom - dp(16)
            letterStep = minOf(dp(24), available / letters.size)
            letterTop = (available - letterStep * letters.size) / 2
        }
        // Without this, Android's Back gesture would take touches meant for the strip.
        val strip = exclusion[0]
        if (letters.isEmpty()) strip.setEmpty()
        else strip.set((width - dp(STRIP_DP)).toInt(), letterTop.toInt(), width, (letterTop + letterStep * letters.size).toInt())
        systemGestureExclusionRects = if (letters.isEmpty()) emptyList() else exclusion
    }

    @SuppressLint("ClickableViewAccessibility") // The strip only speeds up scrolling, which TalkBack does its own way.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && exclusion[0].contains(event.x.toInt(), event.y.toInt())) {
            parent.requestDisallowInterceptTouchEvent(true)
            onScroll()
            scrubTo(event.y)
            return true
        }
        if (activeLetter < 0) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> scrubTo(event.y)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                activeLetter = -1
                invalidate()
            }
        }
        return true
    }

    private fun scrubTo(y: Float) {
        val next = ((y - letterTop) / letterStep).toInt().coerceIn(letters.indices)
        if (next == activeLetter) return
        activeLetter = next
        tick(HapticFeedbackConstants.CLOCK_TICK)
        jumpTo(firstRow + rowHeight * letterRows[next])
        invalidate()
    }

    override fun drawOverlay(canvas: Canvas) {
        drawBars(canvas, palette.background)
        for (i in letters.indices) {
            val paint = if (i == activeLetter) letterActivePaint else letterPaint
            val x = width - insets.right - dp(STRIP_DP) / 2 - paint.measureText(letters[i]) / 2
            canvas.drawText(letters[i], x, letterTop + letterStep * i + letterStep / 2 - (paint.ascent() + paint.descent()) / 2, paint)
        }
    }

    override fun drawBackdrop(canvas: Canvas) = canvas.drawColor(palette.background)

    override fun drawScrolled(canvas: Canvas, top: Float, bottom: Float) {
        val message = empty
        if (message != null) {
            canvas.drawText(message, insets.left + dp(MARGIN_DP), firstRow - namePaint.ascent() + dp(8), sectionPaint)
            return
        }
        val first = ((top - firstRow) / rowHeight).toInt().coerceAtLeast(0)
        val last = ((bottom - firstRow) / rowHeight).toInt().coerceAtMost(entries.size - 1)
        for (i in first..last) {
            val paint = if (searching && i == 0) bestPaint else namePaint
            // Fitted when a row is first seen, then reused for as long as this list is shown.
            val name = names[i] ?: fitRow(i, paint)
            val baseline = firstRow + rowHeight * i + (rowHeight - paint.lineHeight) / 2 - paint.ascent()
            val down = targets[i] === pressed
            if (down) paint.alpha = 120
            canvas.drawText(name, nameX[i], baseline, paint)
            if (down) paint.alpha = 255
            if (!searching && (i == 0 || entries[i].section != entries[i - 1].section)) {
                val x = if (config.drawerAlign == Align.RIGHT) width - insets.right - dp(MARGIN_DP) - dp(12)
                else insets.left + dp(MARGIN_DP)
                canvas.drawText(entries[i].section, x, baseline, sectionPaint)
            }
        }
    }

    private fun fitRow(i: Int, paint: TextPaint): String {
        // Section letters live in a gutter; search results have none, so they line up with the search field.
        val gutter = if (searching) 0f else dp(GUTTER_DP)
        val left = insets.left + dp(MARGIN_DP) + if (config.drawerAlign == Align.RIGHT) 0f else gutter
        val right = width - insets.right - dp(MARGIN_DP) - if (config.drawerAlign == Align.LEFT) 0f else gutter
        val text = paint.fit(entries[i].label, right - left)
        val textWidth = paint.measureText(text)
        nameX[i] = when (config.drawerAlign) {
            Align.LEFT -> left
            Align.CENTER -> left + (right - left - textWidth) / 2
            Align.RIGHT -> right - textWidth
        }
        names[i] = text
        return text
    }

    private companion object {
        const val MARGIN_DP = 28
        const val GUTTER_DP = 36
        const val STRIP_DP = 28
    }
}
