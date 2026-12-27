package np.com.manjultamrakar.glance.feature.dashboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.TextPaint
import android.text.format.DateFormat
import android.text.format.DateUtils
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Date
import java.util.Locale
import np.com.manjultamrakar.glance.core.rendering.ScrollSurface
import np.com.manjultamrakar.glance.core.rendering.Target
import np.com.manjultamrakar.glance.core.storage.GlanceConfig
import np.com.manjultamrakar.glance.core.theme.Palette
import np.com.manjultamrakar.glance.core.typography.Type
import np.com.manjultamrakar.glance.core.typography.fit
import np.com.manjultamrakar.glance.core.typography.lineHeight
import np.com.manjultamrakar.glance.feature.notes.Note
import np.com.manjultamrakar.glance.integration.battery.BatterySample
import np.com.manjultamrakar.glance.integration.battery.BatterySamples
import np.com.manjultamrakar.glance.integration.battery.BatteryState
import np.com.manjultamrakar.glance.integration.calendar.Agenda
import np.com.manjultamrakar.glance.integration.calendar.CalendarEvent
import np.com.manjultamrakar.glance.integration.github.GitHubState
import np.com.manjultamrakar.glance.integration.network.CachedSource
import np.com.manjultamrakar.glance.integration.screentime.DayUsage
import np.com.manjultamrakar.glance.integration.screentime.ScreenTime
import np.com.manjultamrakar.glance.integration.screentime.WellbeingReading
import np.com.manjultamrakar.glance.integration.weather.Forecast

class DeviceBattery(val name: String, val percent: Int?, val charging: Boolean, val level: Int? = null) {
    val fraction: Float? get() = percent?.let { it / 100f } ?: level?.let { it / 4f }
}

class DeviceGroup(val name: String, val own: DeviceBattery?, val connected: List<DeviceBattery>, val readAt: Long?)

class DashboardState(
    val config: GlanceConfig,
    val agenda: Agenda?,
    val calendarPermitted: Boolean,
    val notes: List<Note>,
    val usesWellbeing: Boolean,
    val wellbeingConnected: Boolean,
    val wellbeing: WellbeingReading?,
    val usagePermitted: Boolean,
    val week: List<DayUsage>?,
    val battery: BatteryState?,
    val batterySamples: List<BatterySample>,
    val deviceGroups: List<DeviceGroup>,
    val appName: (String) -> String,
    val weather: CachedSource<Forecast>?,
    val github: CachedSource<GitHubState>?,
)

class DashboardView(context: Context, private val type: Type, private val actions: Actions) : ScrollSurface(context) {
    interface Actions {
        fun openEvent(event: CalendarEvent)
        fun createEvent()
        fun openCalendar()
        fun enableCalendar()
        fun openWellbeing()
        fun chooseScreenTimeSource()
        fun quickNote()
        fun showNote(note: Note)
        fun toggleSection(section: Section)
        fun showSectionMenu(section: Section)
        fun chooseSections()
        fun manageBatteryDevices()
        fun chooseCity()
        fun openWeatherSource()
        fun setUpGitHub()
        fun openGitHub()
    }

    private class Text(val text: String, val x: Float, val baseline: Float, val paint: TextPaint, val target: Target?)
    private class Box(val left: Float, val top: Float, val right: Float, val bottom: Float, val color: Int)

    private val texts = ArrayList<Text>()
    private val boxes = ArrayList<Box>()
    private val fill = Paint()
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val batteryLine = Path()
    private var batteryTop = 0f
    private var batteryBottom = -1f
    private var state: DashboardState? = null
    private var palette = Palette.of(GlanceConfig())
    private var nextId = 1
    private var left = 0f
    private var right = 0f
    private var ink = 0

    private var title = TextPaint()
    private var heading = TextPaint()
    private var figure = TextPaint()
    private var body = TextPaint()
    private var strong = TextPaint()
    private var item = TextPaint()
    private var detail = TextPaint()

    override val surfaceTitle get() = "Glance dashboard"
    override val workName get() = "layout.dashboard"
    override val focusColor get() = palette.accent

    fun show(state: DashboardState, palette: Palette) {
        this.state = state
        this.palette = palette
        hapticsEnabled = state.config.haptics
        longPressMs = state.config.longPressMs
        if (isShown) relayout() else stale = true
    }

    private var stale = false

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (isVisible && stale) relayout()
    }

    override fun layoutContent() {
        val state = state ?: return
        if (!type.isReady) return
        stale = false
        texts.clear()
        boxes.clear()
        batteryBottom = -1f
        nextId = SECTION_IDS
        left = insets.left + dp(28)
        right = width - insets.right - dp(28)
        ink = if (palette.isDark) palette.accent else palette.primary
        title = type.paint(40f, 350, palette.primary)
        heading = type.paint(13f, 600, ink)
        figure = type.paint(32f, 400, palette.primary, tabularDigits = true)
        body = type.paint(20f, 450, palette.primary)
        strong = type.paint(20f, 600, palette.primary)
        item = type.paint(17f, 450, palette.primary)
        detail = type.paint(15f, 450, palette.secondary)

        val today = LocalDate.now()
        val locale = resources.configuration.locales[0] ?: Locale.getDefault()
        var y = insets.top + dp(40)
        val dateTarget = Target(ID_DATE, "Open calendar", "Create event", actions::createEvent, actions::openCalendar)
        val start = y
        y = text(today.format(DateTimeFormatter.ofPattern("EEEE", locale)), y, title, dateTarget)
        val pattern = DateFormat.getBestDateTimePattern(locale, "dMMMM")
        y = text(today.format(DateTimeFormatter.ofPattern(pattern, locale)), y, detail, dateTarget)
        dateTarget.place(left, start, right, y)

        val calendarOn = state.config.calendarEnabled && state.calendarPermitted
        for (section in state.config.sections) {
            if (section == Section.TOMORROW && !calendarOn && Section.TODAY in state.config.sections) continue
            val open = section !in state.config.collapsedSections
            y = header(section, open, y)
            if (!open) continue
            y = when (section) {
                Section.TODAY -> layoutAgenda(state, today, true, y)
                Section.TOMORROW -> layoutAgenda(state, today.plusDays(1), false, y)
                Section.NOTES -> layoutNotes(state, y)
                Section.SCREEN_TIME -> layoutScreenTime(state, locale, y)
                Section.BATTERY -> layoutDevices(state, layoutBattery(state, y))
                Section.WEATHER -> layoutWeather(state, locale, y)
                Section.GITHUB -> layoutGitHub(state, y)
            }
        }
        y = action("Choose sections", y + dp(32), detail, ID_CHOOSE, actions::chooseSections)
        contentHeight = y + insets.bottom + dp(40)
    }

    private fun layoutAgenda(state: DashboardState, date: LocalDate, isToday: Boolean, top: Float): Float {
        if (!state.config.calendarEnabled || !state.calendarPermitted) {
            return action("Show calendar events", top, body, nextId++, actions::enableCalendar)
        }
        val agenda = state.agenda ?: return top
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        val events = agenda.on(date, zone)
        if (events.isEmpty()) return text("Nothing scheduled", top + dp(8), detail, null) + dp(8)
        val next = if (isToday) agenda.upcoming(now, zone) else null
        var y = top
        val format = DateFormat.getTimeFormat(context)
        for (event in events) {
            val parts = ArrayList<String>()
            parts += if (event.allDay) "All day" else "${format.format(Date(event.begin))} – ${format.format(Date(event.end))}"
            if (event === next) parts += Agenda.countdown(event.begin, now)
            if (event.location.isNotEmpty()) parts += event.location
            y = entry(event.title, parts.joinToString("  ·  "), y, if (event === next) strong else body) { actions.openEvent(event) }
        }
        return y
    }

    private fun layoutNotes(state: DashboardState, top: Float): Float {
        var y = top
        for (note in state.notes) {
            val target = Target(nextId++, "Note: ${note.text}", onTap = { actions.showNote(note) })
            val start = y
            y += dp(10)
            for (line in wrap(note.text, body, NOTE_LINES)) y = text(line, y, body, target)
            y += dp(10)
            target.place(left, start, right, y)
        }
        return action("Write a note", y, detail, nextId++, actions::quickNote)
    }

    private fun layoutWellbeing(state: DashboardState, top: Float): Float {
        if (!state.wellbeingConnected) return action("Show screen time", top, body, nextId++, actions::chooseScreenTimeSource)
        val reading = state.wellbeing ?: return action("Open Digital Wellbeing", top, body, nextId++, actions::openWellbeing)
        val spoken = listOf(reading.spokenTotal) + reading.apps.map { (name, time) -> "$name $time" }
        val target = Target(nextId++, "${spoken.joinToString(", ")}. Open Digital Wellbeing", onTap = actions::openWellbeing)
        var y = text(reading.total, top + dp(8), figure, target)
        y = text("Today, from Digital Wellbeing", y, detail, target)
        if (reading.apps.isNotEmpty()) y += dp(12)
        for ((name, time) in reading.apps) y = appRow(name, time, y, target)
        target.place(left, top, right, y)
        return y
    }

    private fun appRow(name: String, time: String, top: Float, target: Target?): Float {
        val timeWidth = detail.measureText(time)
        val baseline = top + dp(6) - body.ascent()
        texts += Text(body.fit(name, right - left - timeWidth - dp(16)), left, baseline, body, target)
        texts += Text(time, right - timeWidth, baseline, detail, target)
        return top + body.lineHeight + dp(12)
    }

    private fun layoutScreenTime(state: DashboardState, locale: Locale, top: Float): Float {
        if (state.usesWellbeing) return layoutWellbeing(state, top)
        if (!state.usagePermitted) return action("Show screen time", top, body, nextId++, actions::chooseScreenTimeSource)
        val week = state.week ?: return top
        val today = week.last()
        val earlier = week.dropLast(1).filter { it.total > 0 }
        var y = text(ScreenTime.format(today.total), top + dp(8), figure, null)
        val average = if (earlier.isEmpty()) null else earlier.sumOf { it.total } / earlier.size
        val yesterday = week[week.size - 2].total
        val comparison = listOfNotNull(
            if (yesterday > 0) "Yesterday ${ScreenTime.format(yesterday)}" else null,
            average?.let { "Daily average ${ScreenTime.format(it)}" },
        ).joinToString("  ·  ")
        if (comparison.isNotEmpty()) y = text(comparison, y, detail, null)

        val chartTop = y + dp(16)
        val chartBottom = chartTop + dp(72)
        val most = maxOf(week.maxOf { it.total }, 1L)
        val step = (right - left) / week.size
        for ((i, day) in week.withIndex()) {
            val x = left + step * i
            val height = maxOf(dp(2), (chartBottom - chartTop) * day.total / most)
            boxes += Box(x, chartBottom - height, x + step - dp(10), chartBottom, if (day === today) ink else palette.muted)
            val name = day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale)
            texts += Text(name, x, chartBottom + dp(6) - detail.ascent(), detail, null)
        }
        y = chartBottom + dp(6) + detail.lineHeight
        val spoken = week.joinToString(", ") { "${it.date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)} ${ScreenTime.format(it.total)}" }
        Target(nextId++, "Screen time by day: $spoken").place(left, chartTop, right, y)

        y += dp(12)
        for ((packageName, time) in today.perApp.entries.sortedByDescending { it.value }.take(TOP_APPS)) {
            if (time < 60_000) break
            y = appRow(state.appName(packageName), ScreenTime.format(time), y, null)
        }
        return y
    }

    private fun layoutBattery(state: DashboardState, top: Float): Float {
        val battery = state.battery ?: return top
        var y = text("${battery.percent}%", top + dp(8), figure, null)
        val status = listOfNotNull(
            if (battery.full) "Full" else if (battery.charging) "Charging" else if (battery.source != null) "Plugged in" else "On battery",
            battery.source,
            battery.celsius?.let { "%.0f °C".format(it) },
        ).joinToString("  ·  ")
        y = text(status, y, detail, null)
        val samples = state.batterySamples
        if (samples.size < 2) return y + dp(8)

        batteryTop = y + dp(16)
        batteryBottom = batteryTop + dp(64)
        batteryLine.rewind()
        val end = System.currentTimeMillis()
        var previous = 0L
        for (sample in samples) {
            val x = right - (right - left) * (end - sample.time) / BatterySamples.WINDOW_MS
            val at = batteryBottom - (batteryBottom - batteryTop) * sample.percent / 100f
            if (previous == 0L || sample.time - previous > GAP_MS) batteryLine.moveTo(x, at) else batteryLine.lineTo(x, at)
            previous = sample.time
        }
        boxes += Box(left, batteryBottom, right, batteryBottom + dp(1), palette.elevated)
        return text("Last 24 hours, recorded while Glance is open", batteryBottom + dp(6), detail, null) + dp(8)
    }

    private fun layoutDevices(state: DashboardState, top: Float): Float {
        val now = System.currentTimeMillis()
        var y = top
        for (group in state.deviceGroups) {
            val age = group.readAt?.takeIf { now - it !in 0 until RECENT_MS }?.let { DateUtils.getRelativeTimeSpanString(it).toString() }
            y = deviceRow(group.name, group.own, listOfNotNull(group.name, group.own?.let(::reading), age), strong, left, y + dp(8), age)
            val branchTop = y
            for (device in group.connected) {
                y = deviceRow(device.name, device, listOf(device.name, "connected to ${group.name}", reading(device)), item, left + dp(16), y, null)
            }
            if (y > branchTop) boxes += Box(left, branchTop + dp(4), left + dp(1), y - dp(4), palette.muted)
        }
        return y
    }

    private fun deviceRow(
        name: String, battery: DeviceBattery?, spoken: List<String>, paint: TextPaint, start: Float, top: Float, note: String?,
    ): Float {
        val target = Target(nextId++, spoken.joinToString(", "), onTap = actions::manageBatteryDevices)
        val textHeight = paint.lineHeight + if (note == null) 0f else detail.lineHeight
        val bottom = top + maxOf(dp(48), textHeight + dp(16))
        val baseline = (top + bottom - textHeight) / 2 - paint.ascent()
        var end = right
        if (battery != null) {
            val reading = reading(battery)
            end -= dp(GAUGE_WIDTH) + dp(12) + detail.measureText(reading)
            texts += Text(reading, end, baseline, detail, target)
            end -= dp(16)
            battery.fraction?.let { gauge(it, baseline + (paint.ascent() + paint.descent()) / 2) }
        }
        texts += Text(paint.fit(name, end - start), start, baseline, paint, target)
        if (note != null) texts += Text(detail.fit(note, right - start), start, baseline + paint.descent() - detail.ascent(), detail, target)
        target.place(left, top, right, bottom)
        return bottom
    }

    private fun gauge(fraction: Float, middle: Float) {
        val start = right - dp(GAUGE_WIDTH)
        boxes += Box(start, middle - dp(2), right, middle + dp(2), palette.elevated)
        val color = if (fraction <= LOW) palette.error else ink
        boxes += Box(start, middle - dp(2), start + dp(GAUGE_WIDTH) * fraction, middle + dp(2), color)
    }

    private fun reading(battery: DeviceBattery): String = listOfNotNull(
        battery.percent?.let { "$it%" } ?: battery.level?.let(LEVELS::getOrNull) ?: "No reading",
        if (battery.charging) "Charging" else null,
    ).joinToString("  ·  ")

    private fun layoutWeather(state: DashboardState, locale: Locale, top: Float): Float {
        val city = state.config.city ?: return action("Choose a city", top, body, nextId++, actions::chooseCity)
        val source = state.weather
        val forecast = source?.value
            ?: return action(if (source?.failed == true) "Weather is unavailable" else "Loading ${city.name}", top, detail, nextId++, actions::chooseCity)
        val target = Target(nextId++, "${city.name}, ${forecast.temperature} degrees, ${forecast.condition}. Change city", onTap = actions::chooseCity)
        var y = text("${forecast.temperature}°", top + dp(8), figure, target)
        y = text("${forecast.condition}  ·  ${city.name}", y, detail, target)
        target.place(left, top, right, y)
        y += dp(12)
        for (day in forecast.days.filter { it.date > LocalDate.now() }.take(3)) {
            val range = "${day.high}°  ${day.low}°"
            val rangeWidth = detail.measureText(range)
            val name = day.date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
            val baseline = y + dp(6) - body.ascent()
            texts += Text(name, left, baseline, body, null)
            val x = left + (right - left) * 0.45f
            texts += Text(detail.fit(day.condition, right - x - rangeWidth - dp(12)), x, baseline, detail, null)
            texts += Text(range, right - rangeWidth, baseline, detail, null)
            y += body.lineHeight + dp(12)
        }
        return action("Weather data by Open-Meteo.com${age(source)}", y, detail, nextId++, actions::openWeatherSource)
    }

    private fun layoutGitHub(state: DashboardState, top: Float): Float {
        val user = state.config.githubUser
        if (user.isEmpty()) return action("Add a GitHub user", top, body, nextId++, actions::setUpGitHub)
        val source = state.github
        val github = source?.value
            ?: return action(if (source?.failed == true) "GitHub is unavailable for $user" else "Loading $user", top, detail, nextId++, actions::setUpGitHub)
        var y = top
        if (github.contributions.isNotEmpty()) y = layoutHeatmap(github, y + dp(12))
        for (activity in github.activity.take(3)) {
            y = entry(activity.summary, "${activity.repository}  ·  ${DateUtils.getRelativeTimeSpanString(activity.time)}", y, body, actions::openGitHub)
        }
        if (github.activity.isEmpty()) y = text("No recent public activity", y + dp(8), detail, null) + dp(8)
        return action("$user${age(source)}", y, detail, nextId++, actions::setUpGitHub)
    }

    private fun layoutHeatmap(github: GitHubState, top: Float): Float {
        val gap = dp(3)
        val columns = ((right - left + gap) / (dp(12) + gap)).toInt()
        val cell = (right - left + gap) / columns - gap
        val last = github.contributions.last().date
        val lastSunday = last.minusDays((last.dayOfWeek.value % 7).toLong())
        val first = lastSunday.minusWeeks(columns - 1L)
        val shown = github.contributions.filter { it.date >= first }
        val most = maxOf(shown.maxOfOrNull { it.count } ?: 0, 1)
        for (day in shown) {
            val days = ChronoUnit.DAYS.between(first, day.date).toInt()
            val x = left + (cell + gap) * (days / 7)
            val y = top + (cell + gap) * (days % 7)
            val color = if (day.count == 0) palette.elevated else {
                val alpha = 0x50 + (0xFF - 0x50) * day.count / most
                (ink and 0x00FFFFFF) or (alpha shl 24)
            }
            boxes += Box(x, y, x + cell, y + cell, color)
        }
        val bottom = top + (cell + gap) * 7
        val label = "${github.total} contributions in the last year"
        Target(nextId++, label).place(left, top, right, bottom)
        return text(label, bottom + dp(4), detail, null) + dp(8)
    }

    private fun age(source: CachedSource<*>): String =
        if (source.failed) "  ·  ${DateUtils.getRelativeTimeSpanString(source.fetchedAt)}" else ""

    private fun header(section: Section, open: Boolean, top: Float): Float {
        val y = top + dp(36)
        val target = Target(
            section.ordinal + 10, "${section.label}, ${if (open) "expanded" else "collapsed"}", "Move or hide",
            onLongPress = { actions.showSectionMenu(section) }, onTap = { actions.toggleSection(section) },
        )
        texts += Text(section.label, left, y - heading.ascent(), heading, target)
        if (!open) texts += Text("+", right - detail.measureText("+"), y - heading.ascent(), detail, target)
        val bottom = y + heading.lineHeight + dp(8)
        target.place(left, y, right, bottom)
        boxes += Box(left, bottom, right, bottom + dp(1), palette.elevated)
        return bottom + dp(4)
    }

    private fun entry(name: String, line: String, top: Float, paint: TextPaint, run: () -> Unit): Float {
        val target = Target(nextId++, "$name, $line", onTap = run)
        var y = text(name, top + dp(8), paint, target)
        y = text(line, y, detail, target) + dp(8)
        target.place(left, top, right, y)
        return y
    }

    private fun action(label: String, top: Float, paint: TextPaint, id: Int, run: () -> Unit): Float {
        val target = Target(id, label, onTap = run)
        val bottom = text(label, top + dp(14), paint, target) + dp(14)
        target.place(left, top, right, bottom)
        return bottom
    }

    private fun text(raw: String, top: Float, paint: TextPaint, target: Target?): Float {
        texts += Text(paint.fit(raw, right - left), left, top - paint.ascent(), paint, target)
        return top + paint.lineHeight
    }

    private fun wrap(text: String, paint: TextPaint, limit: Int): List<String> {
        val lines = ArrayList<String>()
        var offset = 0
        for (paragraph in text.split('\n')) {
            var from = 0
            while (from < paragraph.length) {
                if (lines.size == limit - 1) {
                    val rest = text.substring(offset + from).replace('\n', ' ')
                    return lines + paint.fit(rest, right - left)
                }
                var count = paint.breakText(paragraph, from, paragraph.length, true, right - left, null).coerceAtLeast(1)
                if (from + count < paragraph.length) {
                    val space = paragraph.lastIndexOf(' ', from + count)
                    if (space > from) count = space - from
                }
                lines += paragraph.substring(from, from + count).trim()
                from += count
                while (from < paragraph.length && paragraph[from] == ' ') from++
            }
            offset += paragraph.length + 1
        }
        return lines
    }

    override fun drawBackdrop(canvas: Canvas) = canvas.drawColor(palette.background)

    override fun drawOverlay(canvas: Canvas) = drawBars(canvas, palette.background)

    override fun drawScrolled(canvas: Canvas, top: Float, bottom: Float) {
        for (i in boxes.indices) {
            val box = boxes[i]
            if (box.bottom < top || box.top > bottom) continue
            fill.color = box.color
            canvas.drawRect(box.left, box.top, box.right, box.bottom, fill)
        }
        if (batteryBottom > top && batteryTop < bottom) {
            linePaint.color = ink
            linePaint.strokeWidth = dp(2)
            canvas.drawPath(batteryLine, linePaint)
        }
        for (i in texts.indices) {
            val text = texts[i]
            if (text.baseline + text.paint.descent() < top || text.baseline + text.paint.ascent() > bottom) continue
            val down = text.target != null && text.target === pressed
            if (down) text.paint.alpha = 120
            canvas.drawText(text.text, text.x, text.baseline, text.paint)
            if (down) text.paint.alpha = 255
        }
    }

    private companion object {
        const val ID_DATE = 1
        const val ID_CHOOSE = 2
        const val SECTION_IDS = 100
        const val TOP_APPS = 5
        const val NOTE_LINES = 4
        const val GAP_MS = 90 * 60_000L
        const val RECENT_MS = 3 * 60_000L
        const val GAUGE_WIDTH = 40
        const val LOW = 0.25f
        val LEVELS = listOf("Empty", "Low", "Medium", "High", "Full")
    }
}
