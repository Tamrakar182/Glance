package com.manjul.glance.feature.home

import android.content.Context
import android.graphics.Canvas
import android.text.TextPaint
import android.text.format.DateFormat
import com.manjul.glance.core.rendering.CanvasSurface
import com.manjul.glance.core.rendering.Target
import com.manjul.glance.core.storage.Align
import com.manjul.glance.core.storage.GlanceConfig
import com.manjul.glance.core.storage.VerticalPosition
import com.manjul.glance.core.theme.Palette
import com.manjul.glance.core.typography.Type
import com.manjul.glance.core.typography.fit
import com.manjul.glance.core.typography.lineHeight
import com.manjul.glance.feature.drawer.AppIndex
import com.manjul.glance.integration.calendar.Agenda
import com.manjul.glance.integration.calendar.CalendarEvent
import com.manjul.glance.integration.launcher.AppKey
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Clock and date at the top, favourite applications as plain type at the bottom, nothing in between. */
class HomeView(context: Context, private val type: Type, private val actions: Actions) : CanvasSurface(context) {
    interface Actions {
        fun openAlarms()
        fun openCalendar()
        fun createEvent()
        fun openEvent(event: CalendarEvent)
        fun openDashboard()
        fun openPocket()
        fun acceptExpenseOffer()
        fun dismissExpenseOffer()
        fun openApps()
        fun openSettings()
        fun openWheel()
        fun launchFavourite(key: AppKey, target: Target)
        fun editFavourite(key: AppKey)
        fun chooseDefaultLauncher()
        fun onHomeDoubleTap()
        fun onHomeLongPress(x: Float, y: Float)
    }

    private class Line(val text: String, val x: Float, val baseline: Float, val paint: TextPaint, val target: Target?)

    private val lines = ArrayList<Line>()
    private var config = GlanceConfig()
    private var palette = Palette.of(config)
    private var index: AppIndex? = null
    private var battery: Int? = null
    private var isDefaultLauncher = true
    private var nextEvent: CalendarEvent? = null
    private var expense: String? = null
    private var offersExpense = false
    private var batching = false
    private var outdated = false
    private var timeShown: List<Any> = emptyList()
    private var datePattern = ""
    private var datePatternLocale: Locale? = null
    private var columnLeft = 0f
    private var columnWidth = 0f

    override val surfaceTitle get() = "Home"
    override val workName get() = "layout.home"
    override val focusColor get() = palette.accent

    fun show(config: GlanceConfig, palette: Palette, index: AppIndex?) {
        this.config = config
        this.palette = palette
        this.index = index
        hapticsEnabled = config.haptics
        longPressMs = config.longPressMs
        update()
    }

    override val hostActions = listOf(
        "Open apps" to actions::openApps,
        "Open dashboard" to actions::openDashboard,
        "Add expense" to actions::openPocket,
        "Open action wheel" to actions::openWheel,
        "Open settings" to actions::openSettings,
    )

    fun setNextEvent(event: CalendarEvent?) {
        if (nextEvent == event) return
        nextEvent = event
        update()
    }

    /** An expense still waiting for the user, so it cannot be forgotten on another page. */
    fun setPendingExpense(text: String?) {
        if (expense == text) return
        expense = text
        update()
    }

    /** A question after paying. An expense already begun takes its place. */
    fun setExpenseOffer(offered: Boolean) {
        if (offersExpense == offered) return
        offersExpense = offered
        update()
    }

    fun setBattery(percent: Int?) {
        if (battery == percent) return
        battery = percent
        update()
    }

    fun setDefaultLauncher(isDefault: Boolean) {
        if (isDefaultLauncher == isDefault) return
        isDefaultLauncher = isDefault
        update()
    }

    /** Several changes at once, such as when coming back to Home, need only one layout. */
    fun batch(changes: () -> Unit) {
        if (batching) return changes()
        batching = true
        try {
            changes()
        } finally {
            batching = false
            if (outdated) update()
        }
    }

    private fun update() {
        outdated = batching
        if (!batching) relayout()
    }

    /** Lays out again only if the clock would show something else. */
    fun updateTime() {
        if (timeShown != timeNow()) update()
    }

    private fun timeNow() = listOf(System.currentTimeMillis() / 60_000, DateFormat.is24HourFormat(context), TimeZone.getDefault().id)

    override fun onEmptyDoubleTap() = actions.onHomeDoubleTap()
    override fun onEmptyLongPress(x: Float, y: Float) = actions.onHomeLongPress(x, y)

    override fun layoutContent() {
        lines.clear()
        if (!type.isReady) return
        timeShown = timeNow()
        var y = insets.top + dp(40)
        columnLeft = insets.left + dp(MARGIN_DP)
        columnWidth = width - insets.left - insets.right - dp(MARGIN_DP) * 2
        // On wide, short screens the favourites get their own column beside the clock.
        val split = width > height
        if (split) columnWidth = (columnWidth - dp(MARGIN_DP)) / 2
        val top = y
        if (config.showClock) y = layoutClock(y)
        if (config.showDate) y = layoutDate(y)
        nextEvent?.let { y = layoutEvent(it, y) }
        expense?.let {
            val paint = type.paint(15f, 500, quiet)
            y = addLine(it, y + dp(12), paint, Target(ID_EXPENSE, "$it, open Pocket", onTap = actions::openPocket))
        }
        if (offersExpense && expense == null) {
            val target = Target(ID_EXPENSE, OFFER, "Dismiss", actions::dismissExpenseOffer, actions::acceptExpenseOffer)
            y = addLine(OFFER, y + dp(12), type.paint(17f, 550, palette.primary), target)
        }
        if (split) columnLeft += columnWidth + dp(MARGIN_DP)
        layoutFavourites(if (split) top else y + dp(24))
    }

    private fun layoutClock(top: Float): Float {
        val now = Date()
        val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
        val text = DateFormat.format(pattern, now).toString()
        val paint = type.paint(CLOCK_SP, 300, palette.primary, tabularDigits = true)
        paint.letterSpacing = -0.04f
        // Large text sits visibly inside its own side bearing; shrink instead of clipping on narrow or scaled screens.
        val available = columnWidth
        val measured = paint.measureText(text)
        if (measured > available) paint.textSize *= available / measured
        val spoken = DateFormat.getTimeFormat(context).format(now)
        return addLine(text, top, paint, Target(ID_CLOCK, "$spoken, open alarms", onTap = actions::openAlarms))
    }

    private fun layoutDate(top: Float): Float {
        val locale = resources.configuration.locales[0] ?: Locale.getDefault()
        if (locale != datePatternLocale) {
            // Slow to work out, and the same for as long as the language is.
            datePattern = DateFormat.getBestDateTimePattern(locale, "EEEEdMMMM")
            datePatternLocale = locale
        }
        val date = DateFormat.format(datePattern, Date()).toString()
        val text = battery?.let { "$date  ·  $it%" } ?: date
        val paint = type.paint(17f, 450, quiet)
        val target = Target(ID_DATE, "$text, open calendar", "Create event", actions::createEvent, actions::openCalendar)
        return addLine(text, top + dp(4), paint, target)
    }

    private fun layoutEvent(event: CalendarEvent, top: Float): Float {
        val paint = type.paint(17f, 550, palette.primary)
        val time = Agenda.countdown(event.begin, System.currentTimeMillis())
        // The title gives way first, so the time is never cut off.
        val suffix = "  ·  $time"
        val text = paint.fit(event.title, columnWidth - paint.measureText(suffix)) + suffix
        return addLine(text, top + dp(12), paint, Target(ID_EVENT, "${event.title}, $time", onTap = { actions.openEvent(event) }))
    }

    /** Nothing on Home overlaps, so fading it needs no off-screen buffer. */
    override fun hasOverlappingRendering() = false

    /** Grey text is lost on a photograph, so everything is primary over a wallpaper. */
    private val quiet get() = if (config.wallpaper) palette.primary else palette.secondary

    private fun layoutFavourites(top: Float) {
        val bottom = height - insets.bottom - dp(48)
        if (!isDefaultLauncher) {
            val paint = type.paint(15f, 550, palette.accent.readableOn(palette))
            addLine(
                "Set as default launcher", bottom - paint.lineHeight, paint,
                Target(ID_DEFAULT, "Set Glance as default launcher", onTap = actions::chooseDefaultLauncher),
            )
        }
        val listBottom = if (isDefaultLauncher) bottom else bottom - dp(64)
        val index = index ?: return
        if (config.favourites.isEmpty()) {
            val paint = type.paint(17f, 450, quiet)
            addLine("Swipe up, then hold an app to keep it here", listBottom - paint.lineHeight, paint, null)
            return
        }
        val paint = type.paint(config.homeTextSp.toFloat(), config.homeWeight, palette.primary)
        val missing = TextPaint(paint).apply { color = palette.muted }
        // Rows tighten, then text shrinks, so ten favourites still fit at the largest font scale.
        val count = config.favourites.size
        val available = (listBottom - top) / count
        val wanted = maxOf(paint.lineHeight + dp(config.homeSpacingDp), dp(48))
        val row = minOf(wanted, available)
        if (paint.lineHeight > row && row > 0) {
            val scale = row / paint.lineHeight
            paint.textSize *= scale
            missing.textSize *= scale
        }
        val slack = listBottom - top - row * count
        var y = when (config.homePosition) {
            VerticalPosition.TOP -> top
            VerticalPosition.MIDDLE -> top + slack / 2
            VerticalPosition.BOTTOM -> top + slack
        }
        for ((position, key) in config.favourites.withIndex()) {
            val entry = index[key]
            val name = entry?.label ?: config.aliases[key] ?: key.packageName.substringAfterLast('.')
            lateinit var target: Target
            target = Target(
                ID_FAVOURITE + position,
                if (entry == null) "$name, unavailable" else name,
                longPressLabel = "Edit",
                onLongPress = { actions.editFavourite(key) },
                onTap = { actions.launchFavourite(key, target) },
            )
            val style = if (entry == null) missing else paint
            val text = style.fit(name, columnWidth)
            val width = style.measureText(text)
            val x = alignedX(width)
            lines += Line(text, x, y + (row - style.lineHeight) / 2 - style.ascent(), style, target)
            // Rows never overlap, so a target is exactly its row and at least 48dp wide.
            target.bounds.set(
                (x - dp(12)).toInt(), y.toInt(), (x + maxOf(width, dp(48)) + dp(12)).toInt(), (y + row).toInt(),
            )
            targets += target
            y += row
        }
    }

    private fun addLine(raw: String, top: Float, paint: TextPaint, target: Target?): Float {
        val text = paint.fit(raw, columnWidth)
        val width = paint.measureText(text)
        val x = alignedX(width)
        lines += Line(text, x, top - paint.ascent(), paint, target)
        target?.place(x, top, x + width, top + paint.lineHeight)
        return top + paint.lineHeight
    }

    private fun alignedX(textWidth: Float): Float = when (config.homeAlign) {
        Align.LEFT -> columnLeft
        Align.CENTER -> columnLeft + (columnWidth - textWidth) / 2
        Align.RIGHT -> columnLeft + columnWidth - textWidth
    }

    override fun drawContent(canvas: Canvas) {
        for (i in lines.indices) {
            val line = lines[i]
            val down = line.target != null && line.target === pressed
            if (down) line.paint.alpha = PRESSED_ALPHA
            canvas.drawText(line.text, line.x, line.baseline, line.paint)
            if (down) line.paint.alpha = 255
        }
    }

    private companion object {
        const val CLOCK_SP = 88f
        const val MARGIN_DP = 28
        const val PRESSED_ALPHA = 120
        const val OFFER = "Add expense?"
        const val ID_CLOCK = 1
        const val ID_DATE = 2
        const val ID_DEFAULT = 3
        const val ID_EVENT = 4
        const val ID_EXPENSE = 5
        const val ID_FAVOURITE = 100
    }
}

/** The default lime accent disappears on a light background, so text falls back to the primary colour there. */
private fun Int.readableOn(palette: Palette): Int = if (palette.isDark) this else palette.primary
