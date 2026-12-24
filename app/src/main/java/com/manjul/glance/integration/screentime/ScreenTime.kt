package com.manjul.glance.integration.screentime

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class UsageKind { RESUMED, LEFT, SCREEN_OFF }

class UsageEvent(val kind: UsageKind, val packageName: String, val activity: String, val time: Long)

/** Milliseconds in front per package on one local day. */
class DayUsage(val date: LocalDate, val perApp: Map<String, Long>) {
    val total: Long = perApp.values.sum()
}

/**
 * Screen time is the time an app's activity was the most recently resumed one while the screen was on.
 * Only one app counts at a time, so the total can never exceed real time. Home screens are left out.
 */
object ScreenTime {
    fun compute(events: Iterable<UsageEvent>, days: List<LocalDate>, zone: ZoneId, now: Long, ignored: Set<String>): List<DayUsage> {
        val totals = days.associateWith { HashMap<String, Long>() }
        var app: String? = null
        var activity = ""
        var since = 0L

        fun close(until: Long) {
            val current = app ?: return
            app = null
            if (current in ignored) return
            var from = since
            while (from < until) {
                val date = Instant.ofEpochMilli(from).atZone(zone).toLocalDate()
                val dayEnd = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                val to = minOf(until, dayEnd)
                totals[date]?.merge(current, to - from, Long::plus)
                from = to
            }
        }

        for (event in events) {
            when (event.kind) {
                UsageKind.RESUMED -> {
                    close(event.time)
                    app = event.packageName
                    activity = event.activity
                    since = event.time
                }
                UsageKind.LEFT -> if (app == event.packageName && activity == event.activity) close(event.time)
                UsageKind.SCREEN_OFF -> close(event.time)
            }
        }
        close(now)
        return days.map { DayUsage(it, totals.getValue(it)) }
    }

    fun format(millis: Long): String {
        val minutes = millis / 60_000
        return if (minutes < 60) "$minutes min" else if (minutes % 60 == 0L) "${minutes / 60} h" else "${minutes / 60} h ${minutes % 60} min"
    }
}
