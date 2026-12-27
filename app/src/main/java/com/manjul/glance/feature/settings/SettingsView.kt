package com.manjul.glance.feature.settings

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.TextPaint
import com.manjul.glance.core.rendering.ScrollSurface
import com.manjul.glance.core.rendering.Target
import com.manjul.glance.core.theme.Palette
import com.manjul.glance.core.typography.Type
import com.manjul.glance.core.typography.fit
import com.manjul.glance.core.typography.lineHeight
import com.manjul.glance.core.typography.wrap

/** One line of settings. Tapping it runs [onTap]; [value] shows the current state. */
sealed class Setting(val label: String) {
    class Heading(label: String) : Setting(label)
    class Choice(label: String, val value: String, val onHold: (() -> Unit)? = null, val onTap: () -> Unit) : Setting(label)
    /** Something to read, not to change. */
    class Info(label: String, val value: String) : Setting(label)
    /** Text of any length, wrapped. */
    class Paragraph(text: String) : Setting(text)
    class Stepper(label: String, val value: String, val onStep: (Int) -> Unit) : Setting(label)
}

class SettingsView(context: Context, private val type: Type, private val close: () -> Unit) : ScrollSurface(context) {
    private class Text(val text: String, val x: Float, val baseline: Float, val paint: TextPaint, val target: Target?)

    private val texts = ArrayList<Text>()
    private val line = Paint()
    private var lineTops = FloatArray(0)
    private var settings: List<Setting> = emptyList()
    private var palette: Palette? = null
    private var title = ROOT
    private val arrow = Path()
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var leave: Target? = null

    override val surfaceTitle get() = title
    override val workName get() = "layout.settings"
    override val focusColor get() = palette?.accent ?: 0

    fun show(title: String, settings: List<Setting>, palette: Palette, haptics: Boolean) {
        this.title = title
        this.settings = settings
        this.palette = palette
        hapticsEnabled = haptics
        relayout()
    }

    override fun layoutContent() {
        val palette = palette ?: return
        if (!type.isReady) return
        texts.clear()
        line.color = palette.elevated
        val left = insets.left + dp(28)
        val right = width - insets.right - dp(28)
        val titlePaint = type.paint(if (title == CUSTOMIZE) 28f else 40f, 400, palette.primary)
        val heading = type.paint(13f, 600, if (palette.isDark) palette.accent else palette.primary)
        val label = type.paint(20f, 450, palette.primary)
        val value = type.paint(17f, 450, palette.secondary)
        val body = type.paint(15f, 450, palette.secondary)
        val symbol = type.paint(26f, 400, palette.primary)
        val tops = ArrayList<Float>()

        var y = insets.top + dp(24)
        val glyph = dp(24)
        arrowPaint.color = palette.primary
        arrowPaint.strokeWidth = dp(1) * 1.75f
        arrow.rewind()
        if (title == CUSTOMIZE) {
            // The panel goes down, and has no height to spare for a row above its title.
            val middle = y + titlePaint.lineHeight / 2
            arrow.moveTo(right - glyph * 0.75f, middle - glyph / 6)
            arrow.lineTo(right - glyph * 0.375f, middle + glyph / 6)
            arrow.lineTo(right, middle - glyph / 6)
            leave = Target(0, "Close customize", onTap = close).place(right - glyph, middle - glyph / 2, right, middle + glyph / 2)
        } else {
            y = insets.top + dp(12)
            val middle = y + dp(24)
            arrow.moveTo(left + glyph * 0.3f, middle - glyph * 0.3f)
            arrow.lineTo(left, middle)
            arrow.lineTo(left + glyph * 0.3f, middle + glyph * 0.3f)
            arrow.moveTo(left, middle)
            arrow.lineTo(left + glyph * 0.85f, middle)
            leave = Target(0, if (title == ROOT) "Close settings" else "Back", onTap = close)
                .place(left, middle - glyph / 2, left + glyph, middle + glyph / 2)
            y += dp(60)
        }
        texts += Text(title, left, y - titlePaint.ascent(), titlePaint, null)
        y += titlePaint.lineHeight + dp(8)

        val row = maxOf(label.lineHeight + dp(24), dp(56))
        for ((position, setting) in settings.withIndex()) {
            val id = (position + 1) * 10
            if (setting is Setting.Heading) {
                y += dp(32)
                texts += Text(setting.label, left, y - heading.ascent(), heading, null)
                y += heading.lineHeight + dp(8)
                tops += y
                continue
            }
            if (setting is Setting.Paragraph) {
                val start = y + dp(8)
                y = start
                for (part in body.wrap(setting.label, right - left)) {
                    texts += Text(part, left, y - body.ascent(), body, null)
                    y += body.lineHeight
                }
                Target(id, setting.label).place(left, start, right, y)
                y += dp(8)
                continue
            }
            val labelBaseline = y + (row - label.lineHeight) / 2 - label.ascent()
            when (setting) {
                is Setting.Choice -> {
                    val spoken = if (setting.value.isEmpty()) setting.label else "${setting.label}, ${setting.value}"
                    val target = Target(id, spoken, "More", onLongPress = setting.onHold, onTap = setting.onTap)
                    target.bounds.set(insets.left, y.toInt(), width - insets.right, (y + row).toInt())
                    targets += target
                    val shown = value.fit(setting.value, (right - left) * 0.5f)
                    val shownWidth = value.measureText(shown)
                    texts += Text(label.fit(setting.label, right - left - shownWidth - dp(12)), left, labelBaseline, label, target)
                    texts += Text(shown, right - shownWidth, labelBaseline, value, target)
                }
                is Setting.Stepper -> {
                    val cell = dp(48)
                    texts += Text(label.fit(setting.label, right - left - cell * 3), left, labelBaseline, label, null)
                    val minus = Target(id, "Decrease ${setting.label}, now ${setting.value}", onTap = { setting.onStep(-1) })
                    val plus = Target(id + 1, "Increase ${setting.label}, now ${setting.value}", onTap = { setting.onStep(1) })
                    minus.place(right - cell * 2.6f, y, right - cell * 1.6f, y + row)
                    plus.place(right - cell * 0.7f, y, right + cell * 0.3f, y + row)
                    texts += Text("–", minus.bounds.exactCenterX() - symbol.measureText("–") / 2, labelBaseline, symbol, minus)
                    texts += Text("+", plus.bounds.exactCenterX() - symbol.measureText("+") / 2, labelBaseline, symbol, plus)
                    val middle = (minus.bounds.exactCenterX() + plus.bounds.exactCenterX()) / 2
                    texts += Text(setting.value, middle - value.measureText(setting.value) / 2, labelBaseline, value, null)
                }
                is Setting.Info -> {
                    val target = Target(id, "${setting.label}, ${setting.value}")
                    target.bounds.set(insets.left, y.toInt(), width - insets.right, (y + row).toInt())
                    targets += target
                    val shown = value.fit(setting.value, (right - left) * 0.65f)
                    val shownWidth = value.measureText(shown)
                    texts += Text(label.fit(setting.label, right - left - shownWidth - dp(12)), left, labelBaseline, label, null)
                    texts += Text(shown, right - shownWidth, labelBaseline, value, null)
                }
                is Setting.Heading, is Setting.Paragraph -> Unit
            }
            y += row
        }
        lineTops = tops.toFloatArray()
        contentHeight = y + insets.bottom + dp(32)
    }

    override fun drawBackdrop(canvas: Canvas) {
        canvas.drawColor(palette?.background ?: 0)
        // The half-height panel needs an edge against the preview above it.
        if (title == CUSTOMIZE) canvas.drawRect(0f, 0f, width.toFloat(), dp(1), line)
    }

    override fun drawOverlay(canvas: Canvas) = drawBars(canvas, palette?.background ?: 0)

    override fun drawScrolled(canvas: Canvas, top: Float, bottom: Float) {
        for (i in lineTops.indices) {
            canvas.drawRect(insets.left + dp(28), lineTops[i], width - insets.right - dp(28), lineTops[i] + dp(1), line)
        }
        arrowPaint.alpha = if (leave != null && leave === pressed) 120 else 255
        canvas.drawPath(arrow, arrowPaint)
        for (i in texts.indices) {
            val text = texts[i]
            if (text.baseline + text.paint.descent() < top || text.baseline + text.paint.ascent() > bottom) continue
            val down = text.target != null && text.target === pressed
            if (down) text.paint.alpha = 120
            canvas.drawText(text.text, text.x, text.baseline, text.paint)
            if (down) text.paint.alpha = 255
        }
    }

    companion object {
        const val ROOT = "Settings"
        const val CUSTOMIZE = "Customize"
    }
}
