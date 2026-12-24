package com.manjul.glance.core.diagnostics

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** Plain text for a person to read, with the worst things first. */
object DiagnosticReport {
    fun write(log: DiagnosticLog, header: String, zone: ZoneId): String = buildString {
        appendLine("Glance diagnostics").appendLine(header)
        val days = log.days
        if (days.isEmpty()) appendLine("Nothing recorded yet") else appendLine("${days.firstKey()} to ${days.lastKey()}")
        val totals = log.totals()

        appendLine().appendLine("CRASHES AND FREEZES: ${log.incidents.size}")
        for (incident in log.incidents.asReversed()) {
            appendLine("${Instant.ofEpochMilli(incident.time).atZone(zone).toLocalDateTime().withNano(0)}  ${incident.kind}  ${incident.version}")
            if (incident.stack.isNotEmpty()) appendLine(incident.stack.trimEnd()).appendLine()
        }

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
        for ((date, totalsOfDay) in days) {
            val all = Frames().also { sum -> totalsOfDay.frames.values.forEach(sum::add) }
            val start = totalsOfDay.work[COLD_START]
            appendLine(
                "%s  %d frames, %.1f%% slow, start %s, %d problems".format(
                    Locale.ROOT, date, all.timing.count, slowShare(all),
                    if (start == null) "-" else "%.0f ms".format(Locale.ROOT, start.percentile(50)), totalsOfDay.problems.values.sum(),
                ),
            )
        }
    }

    fun slowShare(frames: Frames): Float = if (frames.timing.count == 0) 0f else frames.slow * 100f / frames.timing.count

    fun causes(frames: Frames): String = FramePart.entries.filter { frames.causes[it.ordinal] > 0 }
        .sortedByDescending { frames.causes[it.ordinal] }.take(3).joinToString(", ") { "${it.label} ${frames.causes[it.ordinal]}" }

    const val COLD_START = "start.cold"
}
