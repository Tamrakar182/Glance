package com.manjul.glance.navigation

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowInsets
import com.manjul.glance.BuildConfig
import com.manjul.glance.core.animation.FrameLoop
import com.manjul.glance.core.animation.Spring
import com.manjul.glance.core.components.Sheet
import com.manjul.glance.core.debug.Inspector
import com.manjul.glance.core.storage.GlanceConfig
import com.manjul.glance.core.theme.Palette
import com.manjul.glance.feature.actionwheel.WheelView
import com.manjul.glance.feature.dashboard.DashboardView
import com.manjul.glance.feature.drawer.DrawerView
import com.manjul.glance.feature.home.HomeView
import com.manjul.glance.feature.pocket.PocketView
import com.manjul.glance.feature.sets.AppSet
import com.manjul.glance.feature.settings.SettingsView
import kotlin.math.hypot

/**
 * Root of the launcher and the only place that decides which surface owns a drag.
 * Surfaces move by translation, so transitions never redraw their text.
 */
@SuppressLint("ViewConstructor")
class Workspace(
    context: Context,
    private val home: HomeView,
    private val dashboard: DashboardView,
    private val pocket: PocketView,
    private val drawer: DrawerView,
    private val settings: SettingsView,
    private val wheel: WheelView,
    private val sheet: Sheet,
) : ViewGroup(context) {
    private enum class Drag { NONE, DRAWER, PULL, PAGE, WHEEL }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val maxFling = ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat()
    private val density = resources.displayMetrics.density
    private val drawerSpring = Spring() // Pixels: 0 is open, height is closed.
    private val pullSpring = Spring()
    private val pageSpring = Spring() // Pixels: page index times width.
    private var pages: List<View> = listOf(dashboard, home, pocket)
    private val homePage = pages.indexOf(home)
    private var page = homePage
    private val loop = FrameLoop(step = ::step)
    private var velocity: VelocityTracker? = null
    private var drag = Drag.NONE
    private var rejected = false
    private var startX = 0f
    private var startY = 0f
    private var grabX = 0f
    private var grabY = 0f
    private var grabValue = 0f

    private val customizeSpring = Spring(restDistance = 0.002f, restVelocity = 0.02f) // 0 is Home, 1 is the preview.
    private var pinchStart = 0f
    private var insetLeft = 0
    private var safeTop = 0
    private var insetRight = 0
    private var insetBottom = 0
    var onCustomize: (Boolean) -> Unit = {}
    var onSwipeDown: () -> Unit = {}

    /** Lets settings leave a page of their own first. Returns true if there was one. */
    var onSettingsBack: () -> Boolean = { false }
    var onSettingsClosed: () -> Unit = {}

    /** Fixed name of what the user is looking at, for measurements. */
    val showing: String
        get() = when {
            sheet.isOpen -> "sheet"
            wheel.visibility == VISIBLE -> "wheel"
            isSettingsOpen -> "settings"
            drawer.visibility == VISIBLE -> "drawer"
            dashboard.visibility == VISIBLE -> "dashboard"
            pocket.visibility == VISIBLE -> "pocket"
            else -> "home"
        }

    /** The dashboard is coming into view, so its data is worth refreshing. */
    var onDashboardShown: () -> Unit = {}

    /** Home shrinks to a live preview above a half-height settings panel. */
    var isCustomizing = false
        private set

    var isDrawerOpen = false
        private set
    val isSettingsOpen: Boolean get() = settings.visibility == VISIBLE
    val isWheelOpen: Boolean get() = wheel.visibility == VISIBLE

    init {
        addView(home)
        addView(dashboard)
        addView(pocket)
        dashboard.visibility = GONE
        pocket.visibility = GONE
        addView(drawer)
        addView(settings)
        addView(wheel)
        addView(sheet)
        wheel.visibility = GONE
        drawer.visibility = GONE
        settings.visibility = GONE
    }

    // Backdrop

    private var backdrop = 0
    private var dim = Fade(0f)
    private var entrance = Fade(1f)

    /** The colour behind every surface. Over a wallpaper it is translucent, and lifts whenever Glance loses focus. */
    fun setBackdrop(color: Int) {
        backdrop = color
        applyBackdrop()
    }

    /**
     * Opening Recents shrinks this whole window. A dimmed window would show as a dark card over the wallpaper,
     * so the dimming goes away first and comes back with the focus.
     */
    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        fade(dim, if (hasWindowFocus) 1f else 0f)
    }

    /** Home fades in over the wallpaper when coming back, instead of appearing at once. */
    fun returned() {
        if (backdrop ushr 24 == 0xFF) return
        entrance.value = 0f
        fade(entrance, 1f)
    }

    private fun fade(which: Fade, target: Float) {
        which.target = target
        if (FrameLoop.animationsEnabled) loop.start() else which.value = target
        applyBackdrop()
    }

    private fun applyBackdrop() {
        val alpha = backdrop ushr 24
        val shown = if (alpha == 0xFF) alpha else (alpha * dim.value).toInt()
        setBackgroundColor((backdrop and 0x00FFFFFF) or (shown shl 24))
        home.alpha = entrance.value
    }

    private class Fade(var value: Float) {
        var target = value
        val isRunning get() = value != target

        fun advance(seconds: Float) {
            val step = seconds / FADE_SECONDS
            value = if (value < target) minOf(target, value + step) else maxOf(target, value - step)
        }
    }

    // Navigation

    fun openDrawer(search: Boolean, startVelocity: Float = 0f) {
        isDrawerOpen = true
        drawer.visibility = VISIBLE
        if (search) drawer.focusSearch()
        moveDrawer(0f, startVelocity, animate = true)
        updateAccessibility()
    }

    fun closeDrawer(animate: Boolean, startVelocity: Float = 0f) {
        if (!isDrawerOpen && drawer.visibility == GONE) return
        isDrawerOpen = false
        drawer.closeKeyboard()
        moveDrawer(height.toFloat(), startVelocity, animate)
        updateAccessibility()
    }

    fun openCustomize() {
        if (isCustomizing || isSettingsOpen) return
        isCustomizing = true
        home.cancelTouch()
        onCustomize(true)
        requestLayout()
        openSettings()
        moveCustomize(1f)
    }

    private fun moveCustomize(target: Float) {
        if (FrameLoop.animationsEnabled) {
            customizeSpring.start(customizeSpring.value, target, customizeSpring.velocity)
            loop.start()
        } else {
            customizeSpring.snapTo(target)
        }
        applyCustomize()
    }

    private fun applyCustomize() {
        val amount = customizeSpring.value
        val scale = 1f - amount * (1f - PREVIEW_SCALE)
        home.pivotX = width / 2f
        home.pivotY = 0f
        home.scaleX = scale
        home.scaleY = scale
        if (isCustomizing) settings.translationY = (1f - amount) * settings.height
    }

    fun openSettings() {
        settings.scrollToTop()
        settings.setInsets(insetLeft, if (isCustomizing) 0 else safeTop, insetRight, insetBottom)
        settings.visibility = VISIBLE
        settings.requestFocus()
        updateAccessibility()
    }

    fun closeSettings() {
        settings.visibility = GONE
        settings.translationY = 0f
        onSettingsClosed()
        if (isCustomizing) {
            isCustomizing = false
            onCustomize(false)
            moveCustomize(0f)
            requestLayout()
        }
        home.requestFocus()
        updateAccessibility()
    }

    /** Handles BACK. Returns false when Home is already showing on its own. */
    fun goBack(): Boolean {
        when {
            sheet.isOpen -> sheet.close(animate = true)
            wheel.visibility == VISIBLE -> wheel.back()
            isSettingsOpen -> if (!onSettingsBack()) closeSettings()
            isDrawerOpen -> if (!drawer.clearQuery()) closeDrawer(animate = true)
            page != homePage -> showPage(homePage, animate = true)
            else -> return false
        }
        return true
    }

    fun goHome(animate: Boolean) {
        sheet.close(animate)
        wheel.close()
        if (isSettingsOpen) closeSettings()
        closeDrawer(animate)
        showPage(homePage, animate)
    }

    fun openDashboard() = showPage(pages.indexOf(dashboard), animate = true)

    /** Called while the finger is still down on Home; the rest of that touch then steers the wheel. */
    fun openWheel(config: GlanceConfig, palette: Palette, x: Float, y: Float, held: Boolean) {
        wheel.open(config, palette, x, y, tap = !held)
        if (held) drag = Drag.WHEEL
        updateAccessibility()
    }

    /** Shows the apps of one set around the middle of the screen, over whatever is there. */
    fun openSet(config: GlanceConfig, palette: Palette, set: AppSet) {
        wheel.openSet(config, palette, set, width / 2f, height / 2f)
        updateAccessibility()
    }

    /** The wheel, or one [set], with items that can be dragged to other places. */
    fun arrangeWheel(config: GlanceConfig, palette: Palette, set: AppSet?) {
        wheel.arrange(config, palette, set, width / 2f, height / 2f)
        updateAccessibility()
    }

    fun onWheelClosed() {
        if (drag == Drag.WHEEL) end()
        updateAccessibility()
    }

    /** Which page each sideways swipe reaches. Home always stays in the middle. */
    fun swapPages(swapped: Boolean) {
        val wanted = if (swapped) listOf(pocket, home, dashboard) else listOf(dashboard, home, pocket)
        if (wanted == pages) return
        val showing = pages[page]
        pages = wanted
        page = wanted.indexOf(showing)
        pageSpring.snapTo(page * width.toFloat())
        applyPages()
        updateAccessibility()
    }

    fun openPocket() = showPage(pages.indexOf(pocket), animate = true)

    private fun showPage(index: Int, animate: Boolean, startVelocity: Float = 0f) {
        val changed = index != page
        page = index
        val target = index * width.toFloat()
        if (animate && FrameLoop.animationsEnabled && width > 0) {
            pageSpring.start(pageSpring.value, target, startVelocity)
            loop.start()
        } else {
            pageSpring.snapTo(target)
        }
        applyPages()
        if (changed) {
            pages[index].requestFocus()
            updateAccessibility()
        }
    }

    private fun applyPages() {
        for (i in pages.indices) {
            val x = i * width - pageSpring.value
            val view = pages[i]
            view.translationX = x
            if (view === home) continue // applyDrawer decides when Home can be hidden.
            val visible = if (kotlin.math.abs(x) < width) VISIBLE else GONE
            if (view.visibility == visible) continue
            view.visibility = visible
            if (view === dashboard) if (visible == VISIBLE) onDashboardShown() else dashboard.scrollToTop()
        }
    }

    private fun updateAccessibility() {
        val covered = isDrawerOpen || isSettingsOpen || wheel.visibility == VISIBLE
        for (i in pages.indices) pages[i].importantForAccessibility =
            if (covered || i != page) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            else View.IMPORTANT_FOR_ACCESSIBILITY_YES
        settings.importantForAccessibility =
            if (wheel.visibility == VISIBLE) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            else View.IMPORTANT_FOR_ACCESSIBILITY_YES
        drawer.importantForAccessibility =
            if (isSettingsOpen || wheel.visibility == VISIBLE) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
    }

    /** Follows Android's predictive Back gesture: the drawer sinks slightly before it closes. */
    fun previewBack(progress: Float) {
        if (!isDrawerOpen || isSettingsOpen || sheet.isOpen || drawer.hasQuery || drag != Drag.NONE) return
        if (progress > 0f) {
            drawerSpring.snapTo(progress * height * BACK_PREVIEW)
            applyDrawer()
        } else if (drawerSpring.value > 0f) {
            moveDrawer(0f, 0f, animate = true)
        }
    }

    // Motion

    private fun moveDrawer(target: Float, startVelocity: Float, animate: Boolean) {
        if (animate && FrameLoop.animationsEnabled && height > 0) {
            drawerSpring.start(drawerSpring.value, target, startVelocity)
            loop.start()
        } else {
            drawerSpring.snapTo(target)
        }
        applyDrawer()
    }

    private fun step(seconds: Float): Boolean {
        if (drawerSpring.isRunning) {
            drawerSpring.advance(seconds)
            applyDrawer()
        }
        if (pullSpring.isRunning) {
            pullSpring.advance(seconds)
            home.translationY = pullSpring.value
        }
        if (customizeSpring.isRunning) {
            customizeSpring.advance(seconds)
            applyCustomize()
        }
        if (pageSpring.isRunning) {
            pageSpring.advance(seconds)
            applyPages()
        }
        if (dim.isRunning || entrance.isRunning) {
            dim.advance(seconds)
            entrance.advance(seconds)
            applyBackdrop()
        }
        return isMoving
    }

    private val isMoving: Boolean
        get() = drawerSpring.isRunning || pullSpring.isRunning || customizeSpring.isRunning || pageSpring.isRunning ||
            dim.isRunning || entrance.isRunning

    private fun applyDrawer() {
        drawer.translationY = drawerSpring.value.coerceAtLeast(0f)
        // Home is hidden once covered so it costs nothing to composite.
        home.visibility = if (drawerSpring.value <= 0f && drawer.visibility == VISIBLE) INVISIBLE else VISIBLE
        if (!isDrawerOpen && drag != Drag.DRAWER && !drawerSpring.isRunning && drawer.visibility == VISIBLE) {
            drawer.visibility = GONE
            drawer.onClosed()
            home.requestFocus()
        }
    }

    // Touch

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val handled = super.dispatchTouchEvent(event)
        if (BuildConfig.DEBUG) {
            Inspector.gesture = drag.name.lowercase()
            Inspector.touched(event)
        }
        return handled
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (drag == Drag.WHEEL) {
            wheel.drag(event)
            // A finger that never moved lifts here, not in onTouchEvent. Without this the next tap would still steer the wheel.
            if (event.actionMasked == MotionEvent.ACTION_UP) end()
            return true
        }
        if (sheet.visibility == VISIBLE || isSettingsOpen || wheel.visibility == VISIBLE) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                begin(event)
                // Catch a moving drawer under the finger instead of pressing through it.
                if (drawerSpring.isRunning) {
                    grab(Drag.DRAWER, event)
                    return true
                }
                if (pageSpring.isRunning) {
                    grab(Drag.PAGE, event)
                    return true
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                rejected = true
                pinchStart = if (event.pointerCount == 2 && !isDrawerOpen && page == homePage) spread(event) else 0f
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(event)
                if (pinchStart > 0f && event.pointerCount == 2 && spread(event) < pinchStart * PINCH_RATIO) {
                    pinchStart = 0f
                    openCustomize()
                    return true
                }
                return decide(event)
            }
            MotionEvent.ACTION_UP -> {
                // A quick swipe during a slow frame can arrive as nothing but its start and end.
                velocity?.addMovement(event)
                if (decide(event)) {
                    follow(event)
                    release(cancelled = false)
                    return true
                }
                end()
            }
            MotionEvent.ACTION_CANCEL -> end()
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility") // Taps belong to the child surfaces.
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (drag == Drag.WHEEL) {
            wheel.drag(event)
            if (event.actionMasked == MotionEvent.ACTION_UP) end()
            return true
        }
        velocity?.addMovement(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (drag != Drag.NONE || decide(event)) follow(event)
            MotionEvent.ACTION_UP -> {
                // After a slow frame the finger can be far from the last move that arrived.
                if (drag != Drag.NONE || decide(event)) follow(event)
                release(cancelled = false)
            }
            MotionEvent.ACTION_CANCEL -> release(cancelled = true)
        }
        return true
    }

    private fun spread(event: MotionEvent) = hypot(event.getX(0) - event.getX(1), event.getY(0) - event.getY(1))

    private fun begin(event: MotionEvent) {
        end()
        velocity = VelocityTracker.obtain().also { it.addMovement(event) }
        startX = event.x
        startY = event.y
    }

    private fun end() {
        velocity?.recycle()
        velocity = null
        drag = Drag.NONE
        rejected = false
        pinchStart = 0f
    }

    private fun decide(event: MotionEvent): Boolean {
        if (rejected || drag != Drag.NONE) return drag != Drag.NONE
        val dy = event.y - startY
        when (classifyDrag(event.x - startX, dy, slop)) {
            DragAxis.UNDECIDED -> return false
            DragAxis.HORIZONTAL -> if (isDrawerOpen) rejected = true else grab(Drag.PAGE, event)
            DragAxis.VERTICAL -> when {
                !isDrawerOpen && page != homePage -> rejected = true
                !isDrawerOpen -> grab(if (dy < 0) Drag.DRAWER else Drag.PULL, event)
                dy > 0 && drawer.isAtTop -> grab(Drag.DRAWER, event)
                else -> rejected = true
            }
        }
        return drag != Drag.NONE
    }

    private fun grab(kind: Drag, event: MotionEvent) {
        drag = kind
        // Measured from where the finger went down, so a slow frame at the start costs no distance.
        grabY = startY + (event.y - startY).coerceIn(-slop, slop)
        grabX = startX + (event.x - startX).coerceIn(-slop, slop)
        if (kind == Drag.DRAWER) {
            if (drawer.visibility != VISIBLE) {
                drawerSpring.snapTo(height.toFloat())
                drawer.translationY = height.toFloat()
                drawer.visibility = VISIBLE
            }
            grabValue = drawerSpring.value
            drawerSpring.snapTo(grabValue)
        } else if (kind == Drag.PAGE) {
            grabValue = pageSpring.value
            pageSpring.snapTo(grabValue)
        } else {
            grabValue = pullSpring.value
            pullSpring.snapTo(grabValue)
        }
        if (!isMoving) loop.stop()
    }

    private fun follow(event: MotionEvent) {
        if (drag == Drag.PAGE) {
            val wanted = grabValue - (event.x - grabX)
            val inside = wanted.coerceIn(0f, (pages.size - 1f) * width)
            pageSpring.snapTo(inside + (wanted - inside) * PAGE_EDGE_RESISTANCE)
            applyPages()
            return
        }
        val moved = event.y - grabY
        if (drag == Drag.DRAWER) {
            drawerSpring.snapTo((grabValue + moved).coerceIn(0f, height.toFloat()))
            applyDrawer()
        } else {
            // Approaches PULL_LIMIT without reaching it, so the pull always feels attached but never runs away.
            val limit = PULL_LIMIT_DP * density
            val pull = (grabValue + moved).coerceAtLeast(0f)
            pullSpring.snapTo(limit * pull / (pull + limit))
            home.translationY = pullSpring.value
        }
    }

    private fun release(cancelled: Boolean) {
        val tracker = velocity
        tracker?.computeCurrentVelocity(1000, maxFling)
        val speed = if (cancelled) 0f else tracker?.yVelocity ?: 0f
        val speedX = if (cancelled) 0f else tracker?.xVelocity ?: 0f
        val released = drag
        end()
        val flick = FLICK_DP * density
        if (released == Drag.PAGE) {
            val size = width.coerceAtLeast(1).toFloat()
            val next = if (cancelled) page
            else settledPage(page, pageSpring.value / size, -speedX / size, flick / size, pages.lastIndex)
            showPage(next, animate = true, startVelocity = -speedX)
        } else if (released == Drag.DRAWER) {
            val progress = 1f - drawerSpring.value / height.coerceAtLeast(1)
            val open = if (cancelled) isDrawerOpen else settlesOpen(progress, -speed, flick)
            if (open) openDrawer(search = false, startVelocity = speed)
            else closeDrawer(animate = true, startVelocity = speed)
        } else if (released == Drag.PULL) {
            val search = !cancelled && speed > -flick &&
                (speed > flick || pullSpring.value > PULL_TRIGGER_DP * density)
            if (FrameLoop.animationsEnabled) {
                pullSpring.start(pullSpring.value, 0f, 0f)
                loop.start()
            } else {
                pullSpring.snapTo(0f)
                home.translationY = 0f
            }
            if (search) onSwipeDown()
        }
    }

    // Layout

    @Suppress("DEPRECATION") // Typed insets need API 30.
    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            val safe = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val keyboard = insets.getInsets(WindowInsets.Type.ime()).bottom
            spreadInsets(safe.left, safe.top, safe.right, safe.bottom, maxOf(safe.bottom, keyboard))
        } else {
            // stableInsetBottom is 0 on Android 10 in this window; these two leave the keyboard out as well.
            val bottom = minOf(
                insets.systemWindowInsetBottom,
                maxOf(insets.tappableElementInsets.bottom, insets.mandatorySystemGestureInsets.bottom),
            )
            spreadInsets(
                insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight,
                bottom, maxOf(bottom, insets.systemWindowInsetBottom),
            )
        }
        return insets
    }

    private fun spreadInsets(left: Int, top: Int, right: Int, bottom: Int, bottomWithKeyboard: Int) {
        home.setInsets(left, top, right, bottom)
        dashboard.setInsets(left, top, right, bottom)
        pocket.setInsets(left, top, right, bottom)
        insetLeft = left
        safeTop = top
        insetRight = right
        insetBottom = bottom
        settings.setInsets(left, if (isCustomizing) 0 else top, right, bottom)
        wheel.setInsets(left, top, right, bottom)
        drawer.setInsets(left, top, right, bottomWithKeyboard)
        sheet.setInsets(left, top, right, bottomWithKeyboard)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
        val width = MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY)
        val height = MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(width, height)
        if (isCustomizing) {
            settings.measure(width, MeasureSpec.makeMeasureSpec((measuredHeight * PREVIEW_SCALE).toInt(), MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) getChildAt(i).let { it.layout(0, b - t - it.measuredHeight, r - l, b - t) }
        applyCustomize()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (drag != Drag.NONE) return
        if (!dim.isRunning && !entrance.isRunning) loop.stop()
        pullSpring.snapTo(0f)
        home.translationY = 0f
        drawerSpring.snapTo(if (isDrawerOpen) 0f else h.toFloat())
        pageSpring.snapTo(page * w.toFloat())
        applyPages()
        applyDrawer()
    }

    private companion object {
        const val FLICK_DP = 400f
        const val FADE_SECONDS = 0.16f
        const val BACK_PREVIEW = 0.12f
        const val PAGE_EDGE_RESISTANCE = 0.25f
        const val PULL_LIMIT_DP = 120f
        const val PULL_TRIGGER_DP = 40f
        const val PREVIEW_SCALE = 0.5f
        const val PINCH_RATIO = 0.8f
    }
}
