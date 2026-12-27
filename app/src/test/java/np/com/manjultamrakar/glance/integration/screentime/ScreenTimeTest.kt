package np.com.manjultamrakar.glance.integration.screentime

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ScreenTimeTest {
    private val zone = ZoneId.of("Asia/Kathmandu")
    private val day = LocalDate.of(2026, 12, 24)
    private val midnight = day.atStartOfDay(zone).toInstant().toEpochMilli()
    private fun min(m: Int) = midnight + m * 60_000L
    private fun on(app: String, m: Int, activity: String = "A") = UsageEvent(UsageKind.RESUMED, app, activity, min(m))
    private fun off(app: String, m: Int, activity: String = "A") = UsageEvent(UsageKind.LEFT, app, activity, min(m))
    private fun screenOff(m: Int) = UsageEvent(UsageKind.SCREEN_OFF, "", "", min(m))
    private fun run(vararg events: UsageEvent, now: Int = 600, days: List<LocalDate> = listOf(day)) =
        ScreenTime.compute(events.toList(), days, zone, min(now), setOf("glance"))

    private fun DayUsage.minutes(app: String) = (perApp[app] ?: 0) / 60_000

    @Test fun countsTimeInFront() = assertEquals(10, run(on("a", 5), off("a", 15)).single().minutes("a"))

    @Test fun screenOffEndsASession() = assertEquals(5, run(on("a", 5), screenOff(10), off("a", 60)).single().minutes("a"))

    @Test fun overlappingAppsNeverCountTwice() {
        val usage = run(on("a", 0), on("b", 10), off("a", 11), off("b", 20)).single()
        assertEquals(10, usage.minutes("a"))
        assertEquals(10, usage.minutes("b"))
    }

    @Test fun movingBetweenScreensOfOneAppIsContinuous() =
        assertEquals(20, run(on("a", 0), on("a", 10, "B"), off("a", 11), off("a", 20, "B")).single().minutes("a"))

    @Test fun openAppCountsUntilNow() = assertEquals(30, run(on("a", 10), now = 40).single().minutes("a"))

    @Test fun midnightSplitsBetweenDays() {
        val (before, after) = run(on("a", -30), off("a", 45), days = listOf(day.minusDays(1), day))
        assertEquals(30, before.minutes("a"))
        assertEquals(45, after.minutes("a"))
    }

    @Test fun glanceIsLeftOut() = assertEquals(0, run(on("glance", 0), off("glance", 30)).single().total)

    @Test fun formats() {
        assertEquals("0 min", ScreenTime.format(59_000))
        assertEquals("1 h", ScreenTime.format(3_600_000))
        assertEquals("2 h 5 min", ScreenTime.format(125 * 60_000))
    }
}
