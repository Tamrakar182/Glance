package np.com.manjultamrakar.glance.feature.actionwheel

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.text.TextPaint
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import np.com.manjultamrakar.glance.core.animation.FrameLoop
import np.com.manjultamrakar.glance.core.animation.Spring
import np.com.manjultamrakar.glance.core.rendering.CanvasSurface
import np.com.manjultamrakar.glance.core.rendering.Target
import np.com.manjultamrakar.glance.core.storage.GlanceConfig
import np.com.manjultamrakar.glance.core.theme.Palette
import np.com.manjultamrakar.glance.core.typography.Type
import np.com.manjultamrakar.glance.core.typography.fit
import np.com.manjultamrakar.glance.feature.sets.AppSet
import np.com.manjultamrakar.glance.feature.sets.SetIcon
import np.com.manjultamrakar.glance.integration.launcher.AppIcons
import np.com.manjultamrakar.glance.integration.launcher.AppKey

class WheelView(
    context: Context,
    private val type: Type,
    private val icons: AppIcons,
    private val actions: Actions,
) : CanvasSurface(context) {
    interface Actions {
        fun runWheelAction(action: WheelAction)
        fun editWheel(index: Int)
        fun onSwapped(setId: Int?, a: Int, b: Int)
        fun editSetApp(set: AppSet, key: AppKey)
        fun nameOf(key: AppKey): String
        fun onWheelClosed()
    }

    private val appear = Spring(stiffness = 1100f, restDistance = 0.005f, restVelocity = 0.05f)
    private val loop = FrameLoop {
        appear.advance(it)
        val moving = slide(it)
        invalidate()
        appear.isRunning || moving
    }
    private var config = GlanceConfig()
    private var palette = Palette.of(config)

    private var set: AppSet? = null
    private var nested = false
    private var items: List<WheelAction> = emptyList()

    private var originX = 0f
    private var originY = 0f
    private var aimX = 0f
    private var aimY = 0f
    private var restX = 0f
    private var restY = 0f
    private var centerX = 0f
    private var centerY = 0f
    private var radius = 0f
    private var selected = WheelMath.NONE
    private var hasLeftCenter = false
    private var steering = false
    private var arranging = false
    private var touching = false
    private var lifted = WheelMath.NONE
    private var over = WheelMath.NONE
    private var hasMoved = false
    private val offsetX = FloatArray(WheelAction.MAX)
    private val offsetY = FloatArray(WheelAction.MAX)
    private val rest = Runnable(::openUnderFinger)
    private val iconsArrived: () -> Unit = ::relayout

    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private var count = 0
    private val glyphs = arrayOfNulls<Path>(WheelAction.MAX)
    private val images = arrayOfNulls<Bitmap>(WheelAction.MAX)
    private val emoji = BooleanArray(WheelAction.MAX)
    private val labels = Array(WheelAction.MAX) { "" }
    private val initials = Array(WheelAction.MAX) { "" }
    private val isSet = BooleanArray(WheelAction.MAX)
    private val spokeX = FloatArray(WheelAction.MAX)
    private val spokeY = FloatArray(WheelAction.MAX)
    private val matrix = Matrix()
    private var labelPaint = TextPaint()
    private var initialPaint = TextPaint()
    private var titlePaint = TextPaint()
    private val grey = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    private val imagePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private var emojiPaint = TextPaint()
    private var title = ""
    private var ink = 0

    override val surfaceTitle get() = set?.label ?: "Action wheel"
    override val workName get() = "layout.wheel"
    override val focusColor get() = palette.accent

    fun open(config: GlanceConfig, palette: Palette, x: Float, y: Float, tap: Boolean) {
        begin(config, palette)
        show(null, x, y)
        tick(HapticFeedbackConstants.LONG_PRESS)
        if (tap) requestFocus()
    }

    fun openSet(config: GlanceConfig, palette: Palette, set: AppSet, x: Float, y: Float) {
        begin(config, palette)
        show(set, x, y)
        requestFocus()
    }

    fun arrange(config: GlanceConfig, palette: Palette, set: AppSet?, x: Float, y: Float) {
        begin(config, palette)
        arranging = true
        show(set, x, y)
        requestFocus()
    }

    private fun begin(config: GlanceConfig, palette: Palette) {
        arranging = false
        this.config = config
        this.palette = palette
        hapticsEnabled = config.haptics
        longPressMs = config.longPressMs
        nested = false
        steering = false
        icons.onLoaded = iconsArrived
        visibility = VISIBLE
    }

    private fun show(set: AppSet?, x: Float, y: Float) {
        removeCallbacks(rest)
        this.set = set
        putDown()
        fillItems()
        originX = x
        originY = y
        aimFrom(x, y)
        icons.load(items.mapNotNull(WheelAction::appKey))
        relayout()
        if (FrameLoop.animationsEnabled) {
            appear.start(0f, 1f, 0f)
            loop.start()
        } else {
            appear.snapTo(1f)
        }
    }

    private fun fillItems() {
        items = set?.apps?.map { WheelAction.App(it, actions.nameOf(it)) } ?: config.wheel
    }

    private fun putDown() {
        lifted = WheelMath.NONE
        over = WheelMath.NONE
        offsetX.fill(0f)
        offsetY.fill(0f)
    }

    private fun aimFrom(x: Float, y: Float) {
        aimX = x
        aimY = y
        restX = x
        restY = y
        selected = WheelMath.NONE
        hasLeftCenter = false
    }

    fun close() {
        if (visibility != VISIBLE) return
        loop.stop()
        removeCallbacks(rest)
        steering = false
        touching = false
        putDown()
        forgetIcons()
        cancelTouch()
        visibility = GONE
        actions.onWheelClosed()
    }

    private fun forgetIcons() {
        if (icons.onLoaded === iconsArrived) icons.onLoaded = null
    }

    fun back() {
        if (!nested) return close()
        nested = false
        steering = false
        cancelTouch()
        show(null, originX, originY)
    }

    fun drag(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                point(event.x, event.y)
                if (event.actionMasked == MotionEvent.ACTION_UP) release()
            }
            MotionEvent.ACTION_CANCEL -> close()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (lifted != WheelMath.NONE) {
            carry(event)
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val id = targetAt(event.x, event.y)?.id ?: ID_CLOSE
                steering = id == ID_CLOSE && !arranging
                touching = true
                aimFrom(event.x, event.y)
                if (arranging && id >= ID_FIRST) {
                    lift(id - ID_FIRST)
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> if (steering) point(event.x, event.y)
            MotionEvent.ACTION_UP -> {
                touching = false
                if (steering) {
                    point(event.x, event.y)
                    steering = false
                    if (hasLeftCenter) {
                        cancelTouch()
                        release()
                        return true
                    }
                }
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                steering = false
                touching = false
                removeCallbacks(rest)
                aimFrom(event.x, event.y)
                invalidate()
            }
        }
        return super.onTouchEvent(event)
    }

    private fun lift(index: Int) {
        lifted = index
        over = index
        hasMoved = false
        invalidate()
    }

    private fun carry(event: MotionEvent) {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                if (!hasMoved && hypot(x - aimX, y - aimY) > dp(REST_SLOP_DP)) hasMoved = true
                if (hasMoved) {
                    offsetX[lifted] = x - aimX
                    offsetY[lifted] = y - aimY
                    val at = WheelMath.select(x - centerX, y - centerY, dp(DEAD_ZONE_DP), count, over)
                    val next = if (at == WheelMath.NONE) lifted else at
                    if (next != over) {
                        over = next
                        tick(HapticFeedbackConstants.CLOCK_TICK)
                    }
                }
                if (event.actionMasked == MotionEvent.ACTION_UP) drop() else settle()
            }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                touching = false
                lifted = WheelMath.NONE
                over = WheelMath.NONE
                settle()
            }
        }
    }

    private fun drop() {
        val from = lifted
        val to = over
        touching = false
        lifted = WheelMath.NONE
        over = WheelMath.NONE
        if (!hasMoved) return change(from)
        if (from != to) {
            val dx = (spokeX[to] - spokeX[from]) * radius
            val dy = (spokeY[to] - spokeY[from]) * radius
            val fromX = offsetX[from] - dx
            val fromY = offsetY[from] - dy
            offsetX[from] = offsetX[to] + dx
            offsetY[from] = offsetY[to] + dy
            offsetX[to] = fromX
            offsetY[to] = fromY
            config = config.withSwapped(set?.id, from, to)
            set = set?.let { old -> config.set(old.id) ?: old }
            fillItems()
            relayout()
            tick(HapticFeedbackConstants.LONG_PRESS)
            actions.onSwapped(set?.id, from, to)
        }
        settle()
    }

    private fun settle() {
        if (FrameLoop.animationsEnabled) loop.start() else slide(1f)
        invalidate()
    }

    private fun slide(seconds: Float): Boolean {
        val step = minOf(1f, seconds * SLIDE_SPEED)
        var moving = false
        for (i in 0 until count) {
            if (i == lifted) continue
            val yields = lifted != WheelMath.NONE && i == over
            val goalX = if (yields) (spokeX[lifted] - spokeX[i]) * radius else 0f
            val goalY = if (yields) (spokeY[lifted] - spokeY[i]) * radius else 0f
            offsetX[i] += (goalX - offsetX[i]) * step
            offsetY[i] += (goalY - offsetY[i]) * step
            if (hypot(goalX - offsetX[i], goalY - offsetY[i]) < 0.5f) {
                offsetX[i] = goalX
                offsetY[i] = goalY
            } else {
                moving = true
            }
        }
        return moving
    }

    private fun point(x: Float, y: Float) {
        val next = WheelMath.select(x - aimX, y - aimY, dp(DEAD_ZONE_DP), count, selected)
        if (next != WheelMath.NONE) hasLeftCenter = true
        val changed = next != selected
        if (changed) {
            selected = next
            if (next != WheelMath.NONE) tick(HapticFeedbackConstants.CLOCK_TICK)
            invalidate()
        }
        if (changed || hypot(x - restX, y - restY) > dp(REST_SLOP_DP)) {
            restX = x
            restY = y
            removeCallbacks(rest)
            if (setAt(next) != null) postDelayed(rest, longPressMs.toLong())
        }
    }

    private fun openUnderFinger() {
        val inner = setAt(selected) ?: return
        tick(HapticFeedbackConstants.LONG_PRESS)
        nested = true
        show(inner, restX, restY)
    }

    private fun release() {
        removeCallbacks(rest)
        val choice = selected
        when {
            choice != WheelMath.NONE -> choose(choice)
            hasLeftCenter -> close()
            else -> requestFocus()
        }
    }

    private fun setAt(index: Int): AppSet? =
        (items.getOrNull(index) as? WheelAction.OpenSet)?.let { config.set(it.id) }?.takeIf { it.apps.isNotEmpty() }

    private fun change(index: Int) {
        val set = set
        close()
        if (set != null) actions.editSetApp(set, set.apps[index]) else actions.editWheel(index)
    }

    private fun choose(index: Int) {
        val action = items.getOrNull(index) ?: return change(index)
        val inner = setAt(index)
        if (inner != null) {
            nested = true
            show(inner, originX, originY)
            requestFocus()
            return
        }
        close()
        actions.runWheelAction(action)
    }

    override fun layoutContent() {
        if (!type.isReady) return
        radius = dp(config.wheelRadiusDp)
        val extent = radius + dp(48)
        centerX = WheelMath.fit(originX, extent, insets.left.toFloat(), (width - insets.right).toFloat())
        centerY = WheelMath.fit(originY, extent, insets.top.toFloat(), (height - insets.bottom).toFloat())
        labelPaint = type.paint(12f, 500, palette.secondary)
        initialPaint = type.paint(20f, 500, palette.primary)
        emojiPaint = type.paint(16f, 500, palette.primary)
        titlePaint = type.paint(15f, 500, palette.secondary)
        val heading = if (arranging) "Drag to move" else set?.label
        title = heading?.let { titlePaint.fit(it, (radius - dp(44)) * 2) }.orEmpty()
        ink = if (palette.isDark) palette.accent else palette.primary
        targets += Target(ID_CLOSE, "Close ${surfaceTitle.replaceFirstChar(Char::lowercase)}", onTap = ::close)
            .also { it.bounds.set(0, 0, width, height) }
        count = maxOf(1, items.size)
        for (i in 0 until count) {
            val angle = Math.toRadians(i * 360.0 / count)
            spokeX[i] = sin(angle).toFloat()
            spokeY[i] = -cos(angle).toFloat()
            val action = items.getOrNull(i)
            val name = action?.let(config::labelOf) ?: "Add action"
            labels[i] = labelPaint.fit(name, dp(84))
            val setIcon = (action as? WheelAction.OpenSet)?.let { config.set(it.id)?.icon }.orEmpty()
            val lineIcon = SetIcon.of(setIcon)
            isSet[i] = action is WheelAction.OpenSet
            glyphs[i] = (if (action is WheelAction.System) Glyphs.of(action.action) else lineIcon?.let(Glyphs::of))?.apply {
                val scale = if (isSet[i]) density * SET_GLYPH_SCALE else density
                matrix.setScale(scale, scale)
                matrix.postTranslate(-12 * scale, -12 * scale)
                transform(matrix)
            }
            val app = action?.appKey
            images[i] = app?.let(icons::get)
            emoji[i] = setIcon.isNotEmpty() && lineIcon == null
            initials[i] = when {
                action == null -> "+"
                emoji[i] -> setIcon
                app != null && !icons.isKnown(app) -> ""
                else -> name.take(1).uppercase()
            }
            val spoken = if (isSet[i]) "$name, set of apps" else name
            val hold = { if (touching && items.isNotEmpty()) lift(i) else change(i) }
            Target(ID_FIRST + i, spoken, "Change", hold, { if (arranging) change(i) else choose(i) }).place(
                centerX + spokeX[i] * radius - dp(28), centerY + spokeY[i] * radius - dp(28),
                centerX + spokeX[i] * radius + dp(28), centerY + spokeY[i] * radius + dp(28),
            )
        }
    }

    override fun drawContent(canvas: Canvas) {
        val progress = appear.value.coerceIn(0f, 1f)
        val veil = if (arranging) 0xFF else 0xE6
        val cover = if (nested) 1f else progress
        canvas.drawColor((palette.background and 0x00FFFFFF) or ((cover * veil).toInt() shl 24))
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
        } else if (title.isNotEmpty()) {
            canvas.drawText(
                title, centerX - titlePaint.measureText(title) / 2, centerY - (titlePaint.ascent() + titlePaint.descent()) / 2, titlePaint,
            )
        }
        for (i in 0 until count) if (i != lifted) drawItem(canvas, i, reach)
        if (lifted != WheelMath.NONE) drawItem(canvas, lifted, reach)
    }

    private fun drawItem(canvas: Canvas, i: Int, reach: Float) {
        val x = centerX + spokeX[i] * reach + offsetX[i]
        val y = centerY + spokeY[i] * reach + offsetY[i]
        val active = i == selected || i == lifted || pressed?.id == ID_FIRST + i
        val glyph = glyphs[i]
        val image = images[i]
        if (image != null) {
            imagePaint.colorFilter = if (active) null else grey
            canvas.drawBitmap(image, x - image.width / 2f, y - dp(6) - image.height / 2f, imagePaint)
        } else if (glyph != null) {
            stroke.color = if (active) ink else palette.primary
            stroke.strokeWidth = dp(1) * 1.5f
            canvas.save()
            canvas.translate(x, y - dp(6))
            canvas.drawPath(glyph, stroke)
            canvas.restore()
        } else if (emoji[i]) {
            emojiPaint.colorFilter = if (active) null else grey
            canvas.drawText(
                initials[i], x - emojiPaint.measureText(initials[i]) / 2,
                y - dp(6) - (emojiPaint.ascent() + emojiPaint.descent()) / 2, emojiPaint,
            )
        } else {
            initialPaint.color = if (active) ink else palette.primary
            canvas.drawText(initials[i], x - initialPaint.measureText(initials[i]) / 2, y + dp(1), initialPaint)
        }
        if (isSet[i]) {
            stroke.color = if (active) ink else palette.secondary
            stroke.strokeWidth = dp(1)
            canvas.drawCircle(x, y - dp(6), dp(AppIcons.SIZE_DP) / 2, stroke)
        }
        labelPaint.color = if (active) palette.primary else palette.secondary
        canvas.drawText(labels[i], x - labelPaint.measureText(labels[i]) / 2, y + dp(22), labelPaint)
    }

    override fun onDetachedFromWindow() {
        loop.stop()
        removeCallbacks(rest)
        forgetIcons()
        super.onDetachedFromWindow()
    }

    private companion object {
        const val DEAD_ZONE_DP = 32
        const val REST_SLOP_DP = 8
        const val SLIDE_SPEED = 18f
        const val SET_GLYPH_SCALE = 0.7f
        const val ID_CLOSE = 1
        const val ID_FIRST = 10
    }
}
