package com.manjul.glance.core.components

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.text.TextPaint
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import com.manjul.glance.core.animation.FrameLoop
import com.manjul.glance.core.animation.Spring
import com.manjul.glance.core.rendering.CanvasSurface
import com.manjul.glance.core.rendering.Target
import com.manjul.glance.core.theme.Palette
import com.manjul.glance.core.typography.Type
import com.manjul.glance.core.typography.fit
import com.manjul.glance.core.typography.lineHeight

/** The optional [glyph] is a line drawing on a 24 by 24 grid. */
class SheetItem(val label: String, val destructive: Boolean = false, val glyph: Path? = null, val action: () -> Unit)

/** A titled list of actions rising from the bottom edge, optionally with one text field above them. */
@SuppressLint("ViewConstructor")
class Sheet(context: Context, private val type: Type) : ViewGroup(context) {
    private class Row(val text: String, val baseline: Float, val paint: TextPaint, val target: Target, val glyph: Path?)

    private val panel = Panel(context)
    private var field: TextInput? = null
    private val spring = Spring(stiffness = 700f, restDistance = 0.002f, restVelocity = 0.02f)
    private val loop = FrameLoop(step = ::step)
    private var palette: Palette? = null
    private var title = ""
    private var items: List<SheetItem> = emptyList()
    private val inset = Rect()
    private var fieldTop = 0
    val inputText: String get() = this.field?.text?.toString()?.trim().orEmpty()
    var isOpen = false
        private set

    init {
        addView(panel)
        visibility = GONE
    }

    fun showMenu(palette: Palette, title: String, items: List<SheetItem>) = open(palette, title, items, null)

    fun showInput(palette: Palette, title: String, text: String, save: (String) -> Unit, extra: List<SheetItem>, saveLabel: String = "Save") {
        lateinit var input: TextInput
        val submit = {
            val value = input.text.toString().trim()
            close(animate = true)
            save(value)
        }
        input = TextInput(context, EditorInfo.IME_ACTION_DONE, {}, submit)
        input.style(type, palette, 24f)
        input.contentDescription = title
        input.setTextQuietly(text)
        open(palette, title, listOf(SheetItem(saveLabel, action = submit)) + extra, input)
        input.selectAll()
        input.openKeyboard()
    }

    private fun open(palette: Palette, title: String, items: List<SheetItem>, input: TextInput?) {
        this.palette = palette
        this.title = title
        this.items = items
        field?.let(::removeView)
        field = input
        input?.let(::addView)
        isOpen = true
        visibility = VISIBLE
        panel.relayout()
        requestLayout()
        moveTo(1f, animate = true)
        if (input == null) panel.requestFocus()
    }

    fun close(animate: Boolean) {
        if (!isOpen) return
        isOpen = false
        field?.closeKeyboard()
        moveTo(0f, animate)
    }

    private fun moveTo(target: Float, animate: Boolean) {
        if (animate && FrameLoop.animationsEnabled) {
            spring.start(spring.value, target, spring.velocity)
            loop.start()
        } else {
            loop.stop()
            spring.snapTo(target)
            apply()
        }
    }

    private fun step(seconds: Float): Boolean {
        spring.advance(seconds)
        apply()
        return spring.isRunning
    }

    private fun apply() {
        field?.translationY = panel.slide()
        panel.invalidate()
        if (!isOpen && !spring.isRunning) {
            visibility = GONE
            field?.let(::removeView)
            field = null
            items = emptyList()
        }
    }

    fun setInsets(left: Int, top: Int, right: Int, bottom: Int) {
        inset.set(left, top, right, bottom)
        panel.setInsets(left, top, right, bottom)
        requestLayout()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
        panel.measure(widthMeasureSpec, heightMeasureSpec)
        field?.measure(
            MeasureSpec.makeMeasureSpec(
                (measuredWidth - inset.left - inset.right - panel.dp(56)).toInt(), MeasureSpec.EXACTLY,
            ),
            MeasureSpec.makeMeasureSpec(panel.dp(56).toInt(), MeasureSpec.EXACTLY),
        )
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        panel.layout(0, 0, r - l, b - t)
        field?.let {
            val left = inset.left + panel.dp(28).toInt()
            it.layout(left, fieldTop, left + it.measuredWidth, fieldTop + it.measuredHeight)
            it.translationY = panel.slide()
        }
    }

    private inner class Panel(context: Context) : CanvasSurface(context) {
        private val rows = ArrayList<Row>()
        private val fill = Paint()
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private var indent = 0f
        private var titleText = ""
        private var titlePaint = TextPaint()
        private var titleBaseline = 0f
        private var panelTop = 0f
        private val scrim = Target(0, "Close", onTap = { close(animate = true) })

        override val surfaceTitle get() = title
        override val focusColor get() = palette?.accent ?: 0

        fun slide(): Float = (1f - spring.value) * (height - panelTop)

        override fun layoutContent() {
            val palette = palette ?: return
            if (!type.isReady) return
            rows.clear()
            val left = insets.left + dp(28)
            val contentWidth = width - left - insets.right - dp(28)
            titlePaint = type.paint(15f, 500, palette.secondary)
            titleText = titlePaint.fit(title, contentWidth)
            indent = if (items.any { it.glyph != null }) dp(40) else 0f
            stroke.color = palette.primary
            stroke.strokeWidth = dp(1) * 1.5f
            val normal = type.paint(22f, 500, palette.primary)
            val danger = type.paint(22f, 500, palette.error)
            val natural = maxOf(normal.lineHeight + dp(18), dp(48))
            val fixed = dp(24) + titlePaint.lineHeight + dp(12) + (if (field != null) dp(64) else 0f) + dp(16)
            // Long shortcut lists compress rather than running off a short screen.
            val row = if (items.isEmpty()) natural
            else minOf(natural, (height - insets.top - insets.bottom - fixed) / items.size)
            panelTop = height - insets.bottom - fixed - row * items.size
            scrim.bounds.set(0, 0, width, panelTop.toInt())
            targets += scrim
            titleBaseline = panelTop + dp(24) - titlePaint.ascent()
            var y = panelTop + dp(24) + titlePaint.lineHeight + dp(12)
            if (field != null) {
                fieldTop = y.toInt()
                y += dp(64)
            }
            for ((position, item) in items.withIndex()) {
                val paint = if (item.destructive) danger else normal
                val target = Target(position + 1, item.label, onTap = {
                    if (field == null) close(animate = true)
                    item.action()
                })
                target.bounds.set(0, y.toInt(), width, (y + row).toInt())
                targets += target
                rows += Row(
                    paint.fit(item.label, contentWidth - indent), y + (row - paint.lineHeight) / 2 - paint.ascent(), paint, target,
                    item.glyph?.let { glyph ->
                        val matrix = Matrix()
                        matrix.setScale(density, density)
                        matrix.postTranslate(left, y + row / 2 - dp(12))
                        Path().also { glyph.transform(matrix, it) }
                    },
                )
                y += row
            }
        }

        override fun drawContent(canvas: Canvas) {
            val palette = palette ?: return
            val progress = spring.value.coerceIn(0f, 1f)
            canvas.drawColor((progress * 0x99).toInt() shl 24)
            canvas.save()
            canvas.translate(0f, slide())
            fill.color = palette.surface
            // Extends below the edge so spring overshoot never shows a gap.
            canvas.drawRect(0f, panelTop, width.toFloat(), height * 2f, fill)
            val left = insets.left + dp(28)
            canvas.drawText(titleText, left, titleBaseline, titlePaint)
            for (i in rows.indices) {
                val row = rows[i]
                if (row.target === pressed) {
                    fill.color = palette.elevated
                    canvas.drawRect(row.target.bounds, fill)
                }
                row.glyph?.let { canvas.drawPath(it, stroke) }
                canvas.drawText(row.text, left + indent, row.baseline, row.paint)
            }
            canvas.restore()
        }
    }
}
