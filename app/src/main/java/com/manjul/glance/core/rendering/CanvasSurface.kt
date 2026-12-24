package com.manjul.glance.core.rendering

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.os.Trace
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityNodeProvider
import com.manjul.glance.BuildConfig
import com.manjul.glance.core.debug.Inspector
import com.manjul.glance.core.diagnostics.Diagnostics
import kotlin.math.hypot

/** Something on a [CanvasSurface] that can be touched, focused and read aloud. */
class Target(
    val id: Int,
    val label: String,
    val longPressLabel: String? = null,
    val onLongPress: (() -> Unit)? = null,
    val onTap: (() -> Unit)? = null,
) {
    /** In content coordinates: view coordinates plus the scroll offset of the surface. */
    val bounds = Rect()
}

/**
 * A view that draws its whole interface on a Canvas. Subclasses fill [targets] in [layoutContent], which runs only
 * when size, insets or content change; [drawContent] then draws from what layout prepared.
 */
abstract class CanvasSurface(context: Context) : View(context) {
    protected val density = resources.displayMetrics.density
    protected val targets = ArrayList<Target>()
    protected val insets = Rect()
    protected var pressed: Target? = null
        private set
    var hapticsEnabled = true
    var longPressMs = ViewConfiguration.getLongPressTimeout()

    /** How far the content is scrolled; target bounds are in content coordinates. */
    protected open val contentOffset: Float get() = 0f

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var downX = 0f
    private var downY = 0f
    private var tracking = false
    private var lastEmptyTap = 0L
    private var keyFocus = NO_ID_FOCUSED
    private var a11yFocus = NO_ID_FOCUSED
    private var hovered = NO_ID_FOCUSED
    private val a11y = context.getSystemService(AccessibilityManager::class.java)
    private val nodes = Nodes()
    private val longPress = Runnable(::performLongPressAtDown)

    init {
        isFocusable = true
        defaultFocusHighlightEnabled = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    protected abstract val surfaceTitle: String

    /** Fixed name for measurements. Not the title, which can quote a note. */
    protected open val workName: String get() = "layout.sheet"
    protected abstract val focusColor: Int
    protected abstract fun layoutContent()
    protected abstract fun drawContent(canvas: Canvas)
    protected open fun onEmptyLongPress(x: Float, y: Float) = Unit
    protected open fun onEmptyDoubleTap() = Unit

    fun dp(value: Int): Float = value * density

    fun setInsets(left: Int, top: Int, right: Int, bottom: Int) {
        if (insets.left == left && insets.top == top && insets.right == right && insets.bottom == bottom) return
        insets.set(left, top, right, bottom)
        relayout()
    }

    fun relayout() {
        if (width == 0 || height == 0) return
        pressed = null
        targets.clear()
        val start = if (BuildConfig.DEBUG) System.nanoTime() else 0L
        Trace.beginSection("Glance layout")
        Diagnostics.time(workName, ::layoutContent)
        Trace.endSection()
        if (BuildConfig.DEBUG) Inspector.laidOut(System.nanoTime() - start)
        if (targets.none { it.id == keyFocus }) keyFocus = NO_ID_FOCUSED
        invalidate()
        if (a11y.isEnabled) {
            sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
        }
    }

    /** Grows a target to at least 48dp in both directions around its drawn content. */
    protected fun Target.place(left: Float, top: Float, right: Float, bottom: Float): Target {
        val growX = maxOf(0f, (dp(MIN_TARGET_DP) - (right - left)) / 2)
        val growY = maxOf(0f, (dp(MIN_TARGET_DP) - (bottom - top)) / 2)
        bounds.set((left - growX).toInt(), (top - growY).toInt(), (right + growX).toInt(), (bottom + growY).toInt())
        targets += this
        return this
    }

    final override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = relayout()

    final override fun onDraw(canvas: Canvas) {
        val start = if (BuildConfig.DEBUG) System.nanoTime() else 0L
        Trace.beginSection("Glance draw")
        drawContent(canvas)
        Trace.endSection()
        if (BuildConfig.DEBUG) inspect(canvas, System.nanoTime() - start)
        val focused = if (hasFocus() && !isInTouchMode) find(keyFocus) else null
        if (focused != null) {
            highlight.color = focusColor
            highlight.strokeWidth = dp(2)
            canvas.save()
            canvas.translate(0f, -contentOffset)
            canvas.drawRect(focused.bounds, highlight)
            canvas.restore()
        }
    }

    private fun inspect(canvas: Canvas, nanos: Long) {
        val shown = if (Inspector.touchTargets.on) targets.map { RectF(it.bounds).apply { offset(0f, -contentOffset) } } else emptyList()
        Inspector.drawn(this, canvas, nanos, shown)
    }

    override fun invalidate() {
        if (BuildConfig.DEBUG) Inspector.invalidated()
        super.invalidate()
    }

    protected fun targetAt(x: Float, y: Float): Target? {
        val contentY = (y + contentOffset).toInt()
        for (i in targets.indices.reversed()) if (targets[i].bounds.contains(x.toInt(), contentY)) return targets[i]
        return null
    }

    private fun find(id: Int): Target? {
        for (i in targets.indices) if (targets[i].id == id) return targets[i]
        return null
    }

    private fun isOnScreen(target: Target) =
        target.bounds.bottom > contentOffset && target.bounds.top < contentOffset + height

    /** Lets scrolling surfaces bring a keyboard-focused target into view. */
    protected open fun reveal(target: Target) = Unit

    protected open fun initHostNode(info: AccessibilityNodeInfo) = Unit

    /** Named alternatives to gestures, offered in TalkBack's actions menu for the whole surface. */
    protected open val hostActions: List<Pair<String, () -> Unit>> get() = emptyList()

    protected fun tick(constant: Int) {
        if (hapticsEnabled) performHapticFeedback(constant)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                tracking = true
                setPressedTarget(targetAt(downX, downY))
                postDelayed(longPress, longPressMs.toLong())
            }
            MotionEvent.ACTION_MOVE ->
                if (tracking && hypot(event.x - downX, event.y - downY) > touchSlop) cancelPress()
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> cancelPress()
            MotionEvent.ACTION_UP -> if (tracking) {
                val target = pressed
                cancelPress()
                if (target != null) tap(target) else emptyTap(event.eventTime)
            }
        }
        return true
    }

    private fun emptyTap(time: Long) {
        if (time - lastEmptyTap <= ViewConfiguration.getDoubleTapTimeout()) {
            lastEmptyTap = 0L
            onEmptyDoubleTap()
        } else {
            lastEmptyTap = time
        }
    }

    /** Forgets the current touch, for when a parent takes it over without intercepting. */
    fun cancelTouch() = cancelPress()

    protected fun cancelPress() {
        tracking = false
        removeCallbacks(longPress)
        setPressedTarget(null)
    }

    private fun performLongPressAtDown() {
        val target = pressed
        cancelPress()
        if (target == null) {
            onEmptyLongPress(downX, downY)
        } else if (target.onLongPress != null) {
            tick(HapticFeedbackConstants.LONG_PRESS)
            target.onLongPress.invoke()
        }
    }

    private fun setPressedTarget(target: Target?) {
        if (pressed === target) return
        pressed = target
        invalidate()
    }

    private fun tap(target: Target) {
        val action = target.onTap ?: return
        playSoundEffect(android.view.SoundEffectConstants.CLICK)
        action()
    }

    override fun onDetachedFromWindow() {
        cancelPress()
        super.onDetachedFromWindow()
    }

    // Keyboard

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT -> moveKeyFocus(1)
        KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT -> moveKeyFocus(-1)
        KeyEvent.KEYCODE_TAB -> moveKeyFocus(if (event.isShiftPressed) -1 else 1)
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_DPAD_CENTER -> find(keyFocus)?.let { tap(it); true } ?: false
        KeyEvent.KEYCODE_MENU -> find(keyFocus)?.onLongPress?.let { it(); true } ?: false
        else -> super.onKeyDown(keyCode, event)
    }

    private fun moveKeyFocus(step: Int): Boolean {
        if (targets.isEmpty()) return false
        val at = targets.indexOfFirst { it.id == keyFocus }
        val next = if (at < 0) (if (step > 0) 0 else targets.lastIndex) else at + step
        if (next !in targets.indices) return false
        keyFocus = targets[next].id
        reveal(targets[next])
        invalidate()
        return true
    }

    // TalkBack

    override fun getAccessibilityNodeProvider(): AccessibilityNodeProvider = nodes

    override fun dispatchHoverEvent(event: MotionEvent): Boolean {
        if (!a11y.isTouchExplorationEnabled) return super.dispatchHoverEvent(event)
        val next = if (event.actionMasked == MotionEvent.ACTION_HOVER_EXIT) NO_ID_FOCUSED
        else targetAt(event.x, event.y)?.id ?: NO_ID_FOCUSED
        if (next != hovered) {
            if (hovered != NO_ID_FOCUSED) sendFor(hovered, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
            hovered = next
            if (next != NO_ID_FOCUSED) sendFor(next, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
        }
        return next != NO_ID_FOCUSED || super.dispatchHoverEvent(event)
    }

    private fun sendFor(id: Int, type: Int) {
        if (!a11y.isEnabled) return
        @Suppress("DEPRECATION") // The replacement constructor needs API 30.
        val event = AccessibilityEvent.obtain(type)
        event.packageName = context.packageName
        event.className = "android.widget.Button"
        event.contentDescription = find(id)?.label
        event.setSource(this, id)
        parent?.requestSendAccessibilityEvent(this, event)
    }

    private inner class Nodes : AccessibilityNodeProvider() {
        private val location = IntArray(2)
        private val screen = Rect()

        @Suppress("DEPRECATION") // obtain() is required below API 30 and harmless above it.
        override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
            if (id == HOST_VIEW_ID) {
                val info = AccessibilityNodeInfo.obtain(this@CanvasSurface)
                onInitializeAccessibilityNodeInfo(info)
                info.paneTitle = surfaceTitle
                for (target in targets) if (isOnScreen(target)) info.addChild(this@CanvasSurface, target.id)
                initHostNode(info)
                hostActions.forEachIndexed { i, (label, _) -> info.addAction(AccessibilityAction(FIRST_HOST_ACTION + i, label)) }
                return info
            }
            val target = find(id) ?: return null
            val info = AccessibilityNodeInfo.obtain(this@CanvasSurface, id)
            info.packageName = context.packageName
            info.className = if (target.onTap != null) "android.widget.Button" else "android.widget.TextView"
            info.contentDescription = target.label
            info.setParent(this@CanvasSurface)
            info.isEnabled = true
            info.isVisibleToUser = isShown && isOnScreen(target)
            getLocationOnScreen(location)
            screen.set(target.bounds)
            screen.offset(location[0], location[1] - contentOffset.toInt())
            info.setBoundsInScreen(screen)
            if (target.onTap != null) {
                info.isClickable = true
                info.addAction(AccessibilityAction.ACTION_CLICK)
            }
            if (target.onLongPress != null) {
                info.isLongClickable = true
                info.addAction(AccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, target.longPressLabel))
            }
            info.isAccessibilityFocused = id == a11yFocus
            info.addAction(
                if (id == a11yFocus) AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                else AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS,
            )
            return info
        }

        override fun performAction(id: Int, action: Int, arguments: Bundle?): Boolean {
            if (id == HOST_VIEW_ID) {
                val custom = hostActions.getOrNull(action - FIRST_HOST_ACTION) ?: return performAccessibilityAction(action, arguments)
                custom.second()
                return true
            }
            val target = find(id) ?: return false
            when (action) {
                AccessibilityNodeInfo.ACTION_CLICK -> target.onTap?.invoke() ?: return false
                AccessibilityNodeInfo.ACTION_LONG_CLICK -> target.onLongPress?.invoke() ?: return false
                AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                    if (a11yFocus == id) return false
                    a11yFocus = id
                    sendFor(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
                }
                AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> {
                    if (a11yFocus != id) return false
                    a11yFocus = NO_ID_FOCUSED
                    sendFor(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
                }
                else -> return false
            }
            return true
        }
    }

    private companion object {
        const val NO_ID_FOCUSED = -2
        const val FIRST_HOST_ACTION = 0x01000001 // Above the range Android reserves for its own actions.
        const val MIN_TARGET_DP = 48
    }
}
