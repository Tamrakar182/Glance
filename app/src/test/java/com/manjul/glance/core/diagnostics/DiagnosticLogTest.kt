package com.manjul.glance.core.diagnostics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DiagnosticLogTest {
    private val today = LocalDate.now()
    private val old = InstalledBuild("1", 1000)
    private val new = InstalledBuild("1", 2000)

    private fun DiagnosticLog.day(date: LocalDate) = day(DayKey(date, old))

    @Test fun percentilesComeFromTheRightBucket() {
        val timing = Timing()
        repeat(90) { timing.add(3f) }
        repeat(10) { timing.add(45f) }
        assertEquals(4f, timing.percentile(50))
        assertEquals(4f, timing.percentile(90))
        assertEquals(45f, timing.percentile(99))
        assertEquals(0f, Timing().percentile(50))
        assertEquals(9000f, Timing().apply { add(9000f) }.percentile(50))
    }

    private fun sample() = DiagnosticLog().apply {
        day(today).work.getOrPut("apps.load", ::Timing).add(120f)
        day(today).problems["calendar SecurityException"] = 2
        day(today).frames.getOrPut("drawer", ::Frames).apply {
            add(5f, false, FramePart.DRAW)
            add(40f, true, FramePart.LAYOUT)
            add(40f, true, FramePart.WAITING, "main.start")
        }
        add(Incident(System.currentTimeMillis(), "crash", "1", "a.B\n  at c"))
        exitsReadUntil = 7
    }

    @Test fun roundTrips() {
        val text = sample().toJson()
        assertEquals(text, DiagnosticLog.fromJson(text)!!.toJson())
        assertNull(DiagnosticLog.fromJson("{}"))
        assertNull(DiagnosticLog.fromJson("nope"))
    }

    @Test fun buildsAreKeptApart() {
        val log = sample()
        log.day(DayKey(today, new)).work.getOrPut("apps.load", ::Timing).add(3f)
        val read = DiagnosticLog.fromJson(log.toJson())!!
        assertEquals(listOf(new, old), read.builds())
        assertEquals(3f, read.totals(new).work.getValue("apps.load").worst)
        assertEquals(120f, read.totals(old).work.getValue("apps.load").worst)
    }

    /** Written by 0.3.0, which knew neither builds nor what kept the main thread busy. */
    @Test fun olderFilesAreStillRead() {
        val log = DiagnosticLog.fromJson(
            """{"version":1,"exits":0,"incidents":[],"days":{"$today":{"work":{},"problems":{},
                "frames":{"home":{"timing":{"worst":9,"buckets":[1]},"slow":0,"causes":[0]}}}}}""",
        )!!
        assertEquals(listOf(InstalledBuild.UNKNOWN), log.builds())
        assertEquals(1, log.totals(InstalledBuild.UNKNOWN).frames.getValue("home").timing.count)
    }

    @Test fun mergingAddsUp() {
        val log = sample().apply { add(sample()) }
        assertEquals(6, log.day(today).frames.getValue("drawer").timing.count)
        assertEquals(4, log.day(today).frames.getValue("drawer").slow)
        assertEquals(4, log.day(today).problems.values.single())
        assertEquals(2, log.incidents.size)
    }

    @Test fun oldDaysAndIncidentsAreDropped() {
        val log = sample()
        log.day(today.minusDays(14))
        log.day(today.minusDays(13))
        log.add(Incident(1000, "crash", "1", ""))
        log.prune(today)
        assertEquals(listOf(today.minusDays(13), today), log.days.keys.map { it.date })
        assertEquals(1, log.incidents.size)
        repeat(50) { log.add(Incident(System.currentTimeMillis(), "crash", "1", "")) }
        assertEquals(DiagnosticLog.MAX_INCIDENTS, log.incidents.size)
    }

    @Test fun exceptionMessagesNeverReachTheReport() {
        val error = IllegalStateException("paid 215.50 for lunch", RuntimeException("note: secret"))
        val log = DiagnosticLog().apply { add(Incident(System.currentTimeMillis(), "crash", "1", Incident.stackOf(error))) }
        val report = DiagnosticReport.write(log, "h", ZoneId.of("UTC"))
        assertTrue("java.lang.IllegalStateException" in report && "Caused by: java.lang.RuntimeException" in report)
        assertFalse("215" in report || "secret" in report)
    }

    @Test fun reportNamesTheBottleneck() {
        val report = DiagnosticReport.write(sample(), "h", ZoneId.of("UTC"))
        assertTrue(report, "layout 1" in report && "66.7%" in report && "main thread busy 1 (main.start 1)" in report && "apps.load" in report)
    }

    @Test fun freezeTraceKeepsOnlyTheMainThread() {
        val trace = "----- pid 1\n\"Signal Catcher\" daemon\n  at x\n\n\"main\" prio=5\n  at a.b\n  at c.d\n\n\"other\" prio=5\n  at z"
        assertEquals("\"main\" prio=5\n  at a.b\n  at c.d", Incident.mainThreadOf(trace))
    }
}
