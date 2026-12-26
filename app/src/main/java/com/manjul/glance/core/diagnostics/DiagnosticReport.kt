package com.manjul.glance.core.diagnostics

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Plain text for a person to read, with the worst things first. */
object DiagnosticReport {
    fun write(log: DiagnosticLog, header: String, zone: ZoneId): String = buildString {
        appendLine("Glance diagnostics").appendLine(header)
        if (log.days.isEmpty()) appendLine("Nothing recorded yet")
        else appendLine("${log.days.firstKey().date} to ${log.days.lastKey().date}")
        appendLine("Times are upper limits: 4.0 means between 2 and 4 ms.")

        appendLine().appendLine("CRASHES AND FREEZES: ${log.incidents.size}")
        for (incident in log.incidents.asReversed()) {
            appendLine("${Instant.ofEpochMilli(incident.time).atZone(zone).toLocalDateTime().withNano(0)}  ${incident.kind}  ${incident.version}")
            if (incident.stack.isNotEmpty()) appendLine(incident.stack.trimEnd()).appendLine()
        }

        for (build in log.builds()) writeBuild(log, build, zone)
    }

    fun nameOf(build: InstalledBuild, zone: ZoneId): String =
        if (build == InstalledBuild.UNKNOWN) "Older builds, measured together"
        else "${build.version}, installed ${Instant.ofEpochMilli(build.installed).atZone(zone).toLocalDateTime().withSecond(0).withNano(0)}"

    private fun StringBuilder.writeBuild(log: DiagnosticLog, build: InstalledBuild, zone: ZoneId) {
        val totals = log.totals(build)
        appendLine().appendLine("==== ${nameOf(build, zone)} ====")
        appendLine().appendLine("HANDLED PROBLEMS")
        if (totals.problems.isEmpty()) appendLine("none")
        for ((name, count) in totals.problems.entries.sortedByDescending { it.value }) appendLine("%6d  %s".format(Locale.ROOT, count, name))

        appendLine().appendLine("FRAMES (ms)")
        appendLine("surface       frames   slow    p50    p90    p99  worst  slow because of")
        for ((name, frames) in totals.frames.entries.sortedByDescending { slowShare(it.value) }) {
            val t = frames.timing
            appendLine(
                "%-12s %7d %5.1f%% %6.1f %6.1f %6.1f %6.0f  %s".format(
                    Locale.ROOT, name, t.count, slowShare(frames), t.percentile(50), t.percentile(90), t.percentile(99), t.worst, causes(frames),
                ),
            )
        }

        appendLine().appendLine("WORK (ms)")
        appendLine("what                  times    p50    p90  worst")
        for ((name, t) in totals.work.entries.sortedByDescending { it.value.percentile(90) }) {
            appendLine("%-20s %6d %6.1f %6.1f %6.0f".format(Locale.ROOT, name, t.count, t.percentile(50), t.percentile(90), t.worst))
        }

        appendLine().appendLine("BY DAY")
        for ((key, totalsOfDay) in log.days) {
            if (key.build != build) continue
            val all = Frames().also { sum -> totalsOfDay.frames.values.forEach(sum::add) }
            val start = totalsOfDay.work[COLD_START]
            appendLine(
                "%s  %d frames, %.1f%% slow, start %s, %d problems".format(
                    Locale.ROOT, key.date, all.timing.count, slowShare(all),
                    if (start == null) "-" else "%.0f ms".format(Locale.ROOT, start.percentile(50)), totalsOfDay.problems.values.sum(),
                ),
            )
        }
    }

    fun slowShare(frames: Frames): Float = if (frames.timing.count == 0) 0f else frames.slow * 100f / frames.timing.count

    fun causes(frames: Frames): String = FramePart.entries.filter { frames.causes[it.ordinal] > 0 }
        .sortedByDescending { frames.causes[it.ordinal] }.take(3).joinToString(", ") {
            val known = if (it == FramePart.WAITING && frames.busyWith.isNotEmpty()) frames.busyWith.entries.sortedByDescending { e -> e.value }
                .take(4).joinToString(", ", " (", ")") { (name, count) -> "$name $count" } else ""
            "${it.label} ${frames.causes[it.ordinal]}$known"
        }

    /** Process start until Home has drawn its apps. */
    const val COLD_START = "start.cold"

    /** Coming back from an app until the first frame. */
    const val RETURN = "start.return"
}
