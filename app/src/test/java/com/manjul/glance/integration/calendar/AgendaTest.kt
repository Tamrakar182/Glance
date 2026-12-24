package com.manjul.glance.integration.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class AgendaTest {
    private val kathmandu = ZoneId.of("Asia/Kathmandu")
    private val newYork = ZoneId.of("America/New_York")
    private val day = LocalDate.of(2026, 12, 24)

    private fun at(date: LocalDate, hour: Int, minute: Int, zone: ZoneId) =
        LocalDateTime.of(date, java.time.LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    private fun timed(title: String, begin: Long, minutes: Long) =
        CalendarEvent(title.hashCode().toLong(), title, begin, begin + minutes * 60_000, false)

    private fun allDay(title: String, from: LocalDate, days: Long) = CalendarEvent(
        1, title, from.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        from.plusDays(days).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), true,
    )

    private fun Agenda.titles(date: LocalDate, zone: ZoneId) = on(date, zone).map { it.title }

    @Test fun allDayEventsStayOnTheirDateInEveryZone() {
        val agenda = Agenda(listOf(allDay("Holiday", day, 1)))
        for (zone in listOf(kathmandu, newYork, ZoneId.of("Pacific/Kiritimati"))) {
            assertEquals(listOf("Holiday"), agenda.titles(day, zone))
            assertTrue(agenda.on(day.plusDays(1), zone).isEmpty())
            assertTrue(agenda.on(day.minusDays(1), zone).isEmpty())
        }
    }

    @Test fun multiDayAndOvernightEventsAppearOnEachDay() {
        val agenda = Agenda(listOf(allDay("Trip", day.minusDays(1), 3), timed("Night bus", at(day, 22, 0, kathmandu), 480)))
        assertEquals(listOf("Trip", "Night bus"), agenda.titles(day, kathmandu))
        assertEquals(listOf("Trip", "Night bus"), agenda.titles(day.plusDays(1), kathmandu))
    }

    @Test fun eventEndingAtMidnightDoesNotLeakIntoTheNextDay() {
        val agenda = Agenda(listOf(timed("Party", at(day, 22, 0, kathmandu), 120)))
        assertTrue(agenda.on(day.plusDays(1), kathmandu).isEmpty())
    }

    @Test fun zeroLengthEventsAreKept() =
        assertEquals(1, Agenda(listOf(timed("Reminder", at(day, 0, 0, kathmandu), 0))).on(day, kathmandu).size)

    @Test fun daylightSavingDaysKeepTheirLateEvents() {
        val fallBack = LocalDate.of(2026, 11, 1) // 25 hours long in New York.
        val agenda = Agenda(listOf(timed("Late", at(fallBack, 23, 30, newYork), 15)))
        assertEquals(1, agenda.on(fallBack, newYork).size)
        assertTrue(agenda.on(fallBack.plusDays(1), newYork).isEmpty())
    }

    @Test fun upcomingPrefersTheNextStartThenTheCurrentEvent() {
        val agenda = Agenda(
            listOf(allDay("Holiday", day, 1), timed("Now", at(day, 9, 0, kathmandu), 60), timed("Next", at(day, 11, 0, kathmandu), 30)),
        )
        assertEquals("Next", agenda.upcoming(at(day, 9, 30, kathmandu), kathmandu)?.title)
        assertNull(agenda.upcoming(at(day, 12, 0, kathmandu), kathmandu))
        val only = Agenda(listOf(timed("Now", at(day, 9, 0, kathmandu), 60)))
        assertEquals("Now", only.upcoming(at(day, 9, 30, kathmandu), kathmandu)?.title)
    }

    @Test fun queryRangeCoversLocalAndUtcDays() {
        for (zone in listOf(kathmandu, newYork)) {
            val range = Agenda.queryRange(day, zone)
            assertTrue(at(day, 0, 0, zone) in range && at(day, 0, 0, ZoneOffset.UTC) in range)
            assertTrue(at(day.plusDays(1), 23, 59, zone) in range && at(day.plusDays(1), 23, 59, ZoneOffset.UTC) in range)
        }
    }

    @Test fun countdownRoundsUp() {
        assertEquals("in 1 min", Agenda.countdown(1_000, 0))
        assertEquals("in 59 min", Agenda.countdown(59 * 60_000L, 0))
        assertEquals("in 1 h", Agenda.countdown(60 * 60_000L, 0))
        assertEquals("in 2 h 5 min", Agenda.countdown(125 * 60_000L, 0))
        assertEquals("now", Agenda.countdown(0, 0))
    }
}
