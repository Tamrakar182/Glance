package com.manjul.glance.core.rendering

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import com.manjul.glance.core.animation.Decay
import com.manjul.glance.core.animation.FrameLoop
import com.manjul.glance.core.animation.Spring
import kotlin.math.abs

/** A [CanvasSurface] taller than the screen. Subclasses set [contentHeight] during layout and cull while drawing. */
abstract class ScrollSurface(context: Context) : CanvasSurface(context) {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private val maxFling = ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat()
    private val fling = Decay()
    private val settle = Spring()
    private val loop = FrameLoop(isTransition = false, step = ::step)
    private val barPaint = Paint()
    private var velocity: VelocityTracker? = null
    private var startY = 0f
    private var lastY = 0f
    private var dragging = false

    protected var contentHeight = 0f
    protected var offset = 0f
        private set
    final override val contentOffset: Float get() = offset
    private val maxOffset: Float get() = maxOf(0f, contentHeight - height)
    val isAtTop: Boolean get() = offset <= 0f

    protected open fun onScrollStarted() = Unit

    fun scrollToTop() {
        stopMotion()
        moveTo(0f)
    }

    protected fun jumpTo(value: Float) {
        stopMotion()
        moveTo(value.coerceIn(0f, maxOffset))
    }

    protected fun clampOffset() {
        if (!dragging && !loop.isRunning) offset = offset.coerceIn(0f, maxOffset)
    }

    final override fun drawContent(canvas: Canvas) {
        clampOffset()
        drawBackdrop(canvas)
        canvas.save()
        canvas.translate(0f, -offset)
        drawScrolled(canvas, offset, offset + height)
        canvas.restore()
        drawOverlay(canvas)
    }

    /** Keeps scrolled text from colliding with the status bar and with navigation buttons. */
    protected fun drawBars(canvas: Canvas, color: Int) {
        barPaint.color = (color and 0x00FFFFFF) or BAR_ALPHA
        if (offset > 0f && insets.top > 0) canvas.drawRect(0f, 0f, width.toFloat(), insets.top.toFloat(), barPaint)
        // A gesture handle is thin enough to read around; buttons are not.
        if (insets.bottom >= dp(40)) canvas.drawRect(0f, (height - insets.bottom).toFloat(), width.toFloat(), height.toFloat(), barPaint)
    }

    /** Drawn above the scrolled content, in view coordinates. */
    protected open fun drawOverlay(canvas: Canvas) = Unit

    protected abstract fun drawBackdrop(canvas: Canvas)

    /** Draws in content coordinates; anything outside [top]..[bottom] is off screen. */
    protected abstract fun drawScrolled(canvas: Canvas, top: Float, bottom: Float)

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val wasMoving = loop.isRunning
                stopMotion()
                startY = event.y
                lastY = event.y
                dragging = false
                velocity?.recycle()
                velocity = VelocityTracker.obtain().also { it.addMovement(event) }
                // Touching a moving list catches it instead of pressing whatever is underneath.
                if (!wasMoving) super.onTouchEvent(event)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(event)
                if (!dragging && abs(event.y - startY) > slop) {
                    dragging = true
                    lastY = event.y
                    cancelPress()
                    // The workspace saw this move first and declined it, so the drag stays here.
                    parent?.requestDisallowInterceptTouchEvent(true)
                    onScrollStarted()
                }
                if (dragging) {
                    dragBy(lastY - event.y)
                    lastY = event.y
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val tracker = velocity
                velocity = null
                if (dragging && tracker != null) {
                    tracker.addMovement(event)
                    tracker.computeCurrentVelocity(1000, maxFling)
                    release(if (event.actionMasked == MotionEvent.ACTION_UP) -tracker.yVelocity else 0f)
                }
                tracker?.recycle()
                if (dragging) {
                    dragging = false
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun dragBy(delta: Float) {
        val outside = offset < 0f || offset > maxOffset
        moveTo(offset + if (outside) delta * EDGE_RESISTANCE else delta)
    }

    private fun release(speed: Float) {
        if (offset < 0f || offset > maxOffset) {
            settleTo(offset.coerceIn(0f, maxOffset), 0f)
        } else {
            fling.start(offset, speed)
            if (fling.isRunning) loop.start()
        }
    }

    private fun settleTo(target: Float, speed: Float) {
        fling.stop()
        if (!FrameLoop.animationsEnabled) {
            moveTo(target)
            return
        }
        settle.start(offset, target, speed)
        loop.start()
    }

    private fun step(seconds: Float): Boolean {
        if (settle.isRunning) {
            settle.advance(seconds)
            moveTo(settle.value)
            return settle.isRunning
        }
        fling.advance(seconds)
        moveTo(fling.value.coerceIn(0f, maxOffset))
        if (fling.value < 0f || fling.value > maxOffset) fling.stop()
        return fling.isRunning
    }

    private fun stopMotion() {
        loop.stop()
        fling.stop()
        settle.snapTo(offset)
    }

    private fun moveTo(value: Float) {
        if (value == offset) return
        offset = value
        invalidate()
    }

    override fun onDetachedFromWindow() {
        stopMotion()
        super.onDetachedFromWindow()
    }

    override fun reveal(target: Target) {
        val margin = dp(24)
        val top = target.bounds.top - margin - insets.top
        val bottom = target.bounds.bottom + margin + insets.bottom - height
        stopMotion()
        moveTo(offset.coerceIn(minOf(bottom, top), maxOf(top, bottom)).coerceIn(0f, maxOffset))
    }

    override fun initHostNode(info: AccessibilityNodeInfo) {
        info.isScrollable = maxOffset > 0f
        if (offset > 0f) info.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD)
        if (offset < maxOffset) info.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val direction = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1
            else -> return super.performAccessibilityAction(action, arguments)
        }
        val target = (offset + direction * height * 0.8f).coerceIn(0f, maxOffset)
        if (target == offset) return false
        stopMotion()
        moveTo(target)
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED)
        return true
    }

    private companion object {
        const val EDGE_RESISTANCE = 0.35f
        const val BAR_ALPHA = 0xE6 shl 24
    }
}
