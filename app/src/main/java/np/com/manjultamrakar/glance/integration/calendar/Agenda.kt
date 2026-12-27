package np.com.manjultamrakar.glance.integration.calendar

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

data class CalendarEvent(
    val id: Long,
    val title: String,
    val begin: Long,
    val end: Long,
    val allDay: Boolean,
    val location: String = "",
)

class Agenda(events: List<CalendarEvent>) {
    private val events = events.sortedWith(compareBy({ !it.allDay }, { it.begin }, { it.end }, { it.title }))

    fun on(date: LocalDate, zone: ZoneId): List<CalendarEvent> = events.filter { it.touches(date, zone) }

    fun upcoming(now: Long, zone: ZoneId): CalendarEvent? {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val timed = on(today, zone).filter { !it.allDay }
        return timed.firstOrNull { it.begin > now } ?: timed.lastOrNull { it.begin <= now && it.end > now }
    }

    private fun CalendarEvent.touches(date: LocalDate, zone: ZoneId): Boolean {
        val basis = if (allDay) ZoneOffset.UTC else zone
        val dayStart = date.atStartOfDay(basis).toInstant().toEpochMilli()
        val dayEnd = date.plusDays(1).atStartOfDay(basis).toInstant().toEpochMilli()
        return if (begin == end) begin in dayStart until dayEnd else begin < dayEnd && end > dayStart
    }

    companion object {
        fun queryRange(today: LocalDate, zone: ZoneId): LongRange {
            val local = today.atStartOfDay(zone).toInstant().toEpochMilli()
            val utc = today.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            val localEnd = today.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
            val utcEnd = today.plusDays(2).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            return minOf(local, utc)..maxOf(localEnd, utcEnd)
        }

        fun countdown(begin: Long, now: Long): String {
            val minutes = (begin - now + 59_999) / 60_000
            return when {
                begin <= now -> "now"
                minutes < 60 -> "in $minutes min"
                minutes % 60 == 0L -> "in ${minutes / 60} h"
                else -> "in ${minutes / 60} h ${minutes % 60} min"
            }
        }
    }
}
