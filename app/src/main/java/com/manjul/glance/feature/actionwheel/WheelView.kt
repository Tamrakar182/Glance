package com.manjul.glance.feature.actionwheel

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.text.TextPaint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import com.manjul.glance.core.animation.FrameLoop
import com.manjul.glance.core.animation.Spring
import com.manjul.glance.core.rendering.CanvasSurface
import com.manjul.glance.core.rendering.Target
import com.manjul.glance.core.storage.GlanceConfig
import com.manjul.glance.core.theme.Palette
import com.manjul.glance.core.typography.Type
import com.manjul.glance.core.typography.fit
import kotlin.math.cos
import kotlin.math.sin

/**
 * Hold, drag towards an action, release. Direction is measured from the finger's starting point, so it works by muscle
 * memory even where the drawn wheel has been moved away from a screen edge. Releasing without dragging leaves the wheel
 * open for tapping instead, and there a hold changes what a direction does.
 */
class WheelView(
    context: Context,
    private val type: Type,
    private val run: (WheelAction) -> Unit,
    private val edit: (Int) -> Unit,
    private val onClosed: () -> Unit,
) : CanvasSurface(context) {
    private val appear = Spring(stiffness = 1100f, restDistance = 0.005f, restVelocity = 0.05f)
    private val loop = FrameLoop {
        appear.advance(it)
        invalidate()
        appear.isRunning
    }
    private var config = GlanceConfig()
    private var palette = Palette.of(config)
    private var originX = 0f
    private var originY = 0f
    private var centerX = 0f
    private var centerY = 0f
    private var radius = 0f
    private var selected = WheelMath.NONE
    private var hasLeftCenter = false
    private var tapMode = false

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val glyphs = arrayOfNulls<Path>(WheelMath.COUNT)
    private val labels = Array(WheelMath.COUNT) { "" }
    private val initials = Array(WheelMath.COUNT) { "" }
    private val spokeX = FloatArray(WheelMath.COUNT)
    private val spokeY = FloatArray(WheelMath.COUNT)
    private val matrix = Matrix()
    private var labelPaint = TextPaint()
    private var initialPaint = TextPaint()
    private var ink = 0

    override val surfaceTitle get() = "Action wheel"
    override val workName get() = "layout.wheel"
    override val focusColor get() = palette.accent

    fun open(config: GlanceConfig, palette: Palette, x: Float, y: Float, tap: Boolean) {
        this.config = config
        this.palette = palette
        hapticsEnabled = config.haptics
        longPressMs = config.longPressMs
        originX = x
        originY = y
        selected = WheelMath.NONE
        hasLeftCenter = false
        tapMode = tap
        visibility = VISIBLE
        relayout()
        tick(HapticFeedbackConstants.LONG_PRESS)
        if (FrameLoop.animationsEnabled) {
            appear.start(0f, 1f, 0f)
            loop.start()
        } else {
            appear.snapTo(1f)
        }
        if (tap) requestFocus()
    }

    fun close() {
        if (visibility != VISIBLE) return
        loop.stop()
        cancelTouch()
        visibility = GONE
        onClosed()
    }

    /** Feeds the touch that opened the wheel. Works from the first frame, whatever the animation is doing. */
    fun drag(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                val pointed = WheelMath.select(event.x - originX, event.y - originY, dp(DEAD_ZONE_DP), selected)
                if (pointed != WheelMath.NONE) hasLeftCenter = true
                val next = if (pointed != WheelMath.NONE && config.wheel[pointed] == WheelAction.Empty) WheelMath.NONE else pointed
                if (next != selected) {
                    selected = next
                    if (next != WheelMath.NONE) {
                        tick(HapticFeedbackConstants.CLOCK_TICK)
                    }
                    invalidate()
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) release()
            }
            MotionEvent.ACTION_CANCEL -> close()
        }
    }

    private fun release() {
        val choice = selected
        when {
            choice != WheelMath.NONE -> choose(choice)
            hasLeftCenter -> close()
            else -> {
                tapMode = true
                relayout()
                requestFocus()
            }
        }
    }

    private fun change(index: Int) {
        close()
        edit(index)
    }

    private fun choose(index: Int) {
        if (config.wheel[index] == WheelAction.Empty) return change(index)
        close()
        run(config.wheel[index])
    }

    override fun layoutContent() {
        if (!type.isReady) return
        radius = dp(config.wheelRadiusDp)
        val extent = radius + dp(48)
        centerX = WheelMath.fit(originX, extent, insets.left.toFloat(), (width - insets.right).toFloat())
        centerY = WheelMath.fit(originY, extent, insets.top.toFloat(), (height - insets.bottom).toFloat())
        labelPaint = type.paint(12f, 500, palette.secondary)
        initialPaint = type.paint(20f, 500, palette.primary)
        ink = if (palette.isDark) palette.accent else palette.primary
        targets += Target(ID_CLOSE, "Close action wheel", onTap = ::close).also { it.bounds.set(0, 0, width, height) }
        for (i in 0 until WheelMath.COUNT) {
            val angle = Math.toRadians(i * 360.0 / WheelMath.COUNT)
            spokeX[i] = sin(angle).toFloat()
            spokeY[i] = -cos(angle).toFloat()
            val action = config.wheel[i]
            val empty = action == WheelAction.Empty
            val name = config.labelOf(action)
            labels[i] = if (empty) "" else labelPaint.fit(name, dp(84))
            glyphs[i] = Glyphs.of(action)?.apply {
                matrix.setScale(density, density)
                matrix.postTranslate(-12 * density, -12 * density)
                transform(matrix)
            }
            initials[i] = if (empty) EMPTY_MARK else name.take(1).uppercase()
            Target(ID_FIRST + i, if (empty) "Empty, choose what it does" else name, "Change", { change(i) }, { choose(i) }).place(
                centerX + spokeX[i] * radius - dp(28), centerY + spokeY[i] * radius - dp(28),
                centerX + spokeX[i] * radius + dp(28), centerY + spokeY[i] * radius + dp(28),
            )
        }
    }

    override fun drawContent(canvas: Canvas) {
        val progress = appear.value.coerceIn(0f, 1f)
        canvas.drawColor((palette.background and 0x00FFFFFF) or ((progress * 0xE6).toInt() shl 24))
        val reach = radius * (0.8f + 0.2f * progress)
        stroke.color = palette.elevated
        stroke.strokeWidth = dp(1)
        canvas.drawCircle(centerX, centerY, reach - dp(30), stroke)
        if (selected != WheelMath.NONE) {
            stroke.color = ink
            stroke.strokeWidth = dp(2)
            canvas.drawLine(
                centerX, centerY, centerX + spokeX[selected] * (reach - dp(34)), centerY + spokeY[selected] * (reach - dp(34)), stroke,
            )
        }
        for (i in labels.indices) {
            val x = centerX + spokeX[i] * reach
            val y = centerY + spokeY[i] * reach
            val active = i == selected || (pressed != null && pressed?.id == ID_FIRST + i)
            val glyph = glyphs[i]
            if (glyph != null) {
                stroke.color = if (active) ink else palette.primary
                stroke.strokeWidth = dp(1) * 1.5f
                canvas.save()
                canvas.translate(x, y - dp(6))
                canvas.drawPath(glyph, stroke)
                canvas.restore()
            } else {
                // Nothing to aim for while dragging; once the wheel stays open, a dot marks where something can be added.
                if (initials[i] === EMPTY_MARK && !tapMode) continue
                initialPaint.color = if (active) ink else if (initials[i] === EMPTY_MARK) palette.secondary else palette.primary
                canvas.drawText(initials[i], x - initialPaint.measureText(initials[i]) / 2, y + dp(1), initialPaint)
            }
            labelPaint.color = if (active) palette.primary else palette.secondary
            canvas.drawText(labels[i], x - labelPaint.measureText(labels[i]) / 2, y + dp(22), labelPaint)
        }
    }

    override fun onDetachedFromWindow() {
        loop.stop()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val DEAD_ZONE_DP = 32
        const val EMPTY_MARK = "·"
        const val ID_CLOSE = 1
        const val ID_FIRST = 10
    }
}
