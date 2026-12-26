package com.manjul.glance.core.diagnostics

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate

/** How long something took, as a histogram, so months of use stay a few numbers. */
class Timing(private val buckets: IntArray = IntArray(LIMITS.size + 1)) {
    val count: Int get() = buckets.sum()
    var worst = 0f
        private set

    fun add(ms: Float) {
        var i = 0
        while (i < LIMITS.size && ms > LIMITS[i]) i++
        buckets[i]++
        if (ms > worst) worst = ms
    }

    fun add(other: Timing) {
        for (i in buckets.indices) buckets[i] += other.buckets[i]
        worst = maxOf(worst, other.worst)
    }

    /** The upper edge of the bucket holding that share of the samples, never above the worst one seen. */
    fun percentile(percent: Int): Float {
        val wanted = (count * percent + 99) / 100
        var seen = 0
        for (i in LIMITS.indices) {
            seen += buckets[i]
            if (seen >= wanted) return minOf(LIMITS[i], worst)
        }
        return worst
    }

    fun toJson(): JSONObject = JSONObject().put("worst", worst.toDouble()).put("buckets", JSONArray(buckets.toList()))

    companion object {
        private val LIMITS = floatArrayOf(1f, 2f, 4f, 6f, 8.4f, 11.2f, 16.8f, 25f, 33.5f, 50f, 100f, 200f, 400f, 700f, 1000f, 2000f, 5000f)

        fun fromJson(json: JSONObject): Timing {
            val stored = json.getJSONArray("buckets")
            return Timing(IntArray(LIMITS.size + 1) { stored.optInt(it) }).apply { worst = json.getDouble("worst").toFloat() }
        }
    }
}

/** The part of a frame that took longest, which is where to look first. */
enum class FramePart(val label: String) {
    WAITING("main thread busy"), INPUT("input"), ANIMATION("animation"), LAYOUT("layout"), DRAW("drawing"),
    SYNC("upload"), RENDER("render thread and GPU"),
}

class Frames {
    val timing = Timing()
    var slow = 0
        private set
    val causes = IntArray(FramePart.entries.size)

    /** What kept the main thread busy before slow frames, as far as it was measured. */
    val busyWith = sortedMapOf<String, Int>()

    fun add(ms: Float, isSlow: Boolean, longest: FramePart, busy: String? = null) {
        timing.add(ms)
        if (!isSlow) return
        slow++
        causes[longest.ordinal]++
        if (busy != null) busyWith.merge(busy, 1, Int::plus)
    }

    fun add(other: Frames) {
        timing.add(other.timing)
        slow += other.slow
        for (i in causes.indices) causes[i] += other.causes[i]
        for ((name, count) in other.busyWith) busyWith.merge(name, count, Int::plus)
    }

    fun toJson(): JSONObject =
        JSONObject().put("timing", timing.toJson()).put("slow", slow).put("causes", JSONArray(causes.toList()))
            .put("busy", JSONObject().also { for ((name, count) in busyWith) it.put(name, count) })

    companion object {
        fun fromJson(json: JSONObject) = Frames().apply {
            timing.add(Timing.fromJson(json.getJSONObject("timing")))
            slow = json.getInt("slow")
            val stored = json.getJSONArray("causes")
            for (i in causes.indices) causes[i] = stored.optInt(i)
            json.optJSONObject("busy")?.let { for (name in it.keys()) busyWith[name] = it.getInt(name) }
        }
    }
}

/** A crash, a freeze or a kill by the system. [stack] never holds an exception's message, which could quote user data. */
class Incident(val time: Long, val kind: String, val version: String, val stack: String) {
    fun toJson(): JSONObject = JSONObject().put("time", time).put("kind", kind).put("version", version).put("stack", stack)

    companion object {
        const val MAX_STACK = 6000

        fun fromJson(json: JSONObject) =
            Incident(json.getLong("time"), json.getString("kind"), json.getString("version"), json.getString("stack"))

        fun stackOf(error: Throwable): String = buildString {
            var current: Throwable? = error
            var depth = 0
            while (current != null && depth < 5) {
                if (depth > 0) append("Caused by: ")
                append(current.javaClass.name).append('\n')
                for (frame in current.stackTrace.take(30)) append("  at ").append(frame).append('\n')
                current = current.cause
                depth++
            }
        }.take(MAX_STACK)

        /** The main thread's part of the trace Android writes when an app stops responding. */
        fun mainThreadOf(trace: String): String =
            trace.lineSequence().dropWhile { !it.startsWith("\"main\"") }.takeWhile { it.isNotBlank() }.take(50).joinToString("\n")
                .take(MAX_STACK)
    }
}

/** Totals for one day. Names are fixed words from the code, never anything the user typed or installed. */
class DayTotals {
    val work = sortedMapOf<String, Timing>()
    val frames = sortedMapOf<String, Frames>()
    val problems = sortedMapOf<String, Int>()

    fun add(other: DayTotals) {
        for ((name, timing) in other.work) work.getOrPut(name, ::Timing).add(timing)
        for ((name, value) in other.frames) frames.getOrPut(name, ::Frames).add(value)
        for ((name, count) in other.problems) problems.merge(name, count, Int::plus)
    }
}

/** One installed copy of Glance. The time tells apart two builds with the same version name. */
data class InstalledBuild(val version: String, val installed: Long) {
    companion object {
        /** Measured before builds were told apart. */
        val UNKNOWN = InstalledBuild("", 0)
    }
}

/** Measurements of different builds never mix, so the effect of a change can be seen. */
data class DayKey(val date: LocalDate, val build: InstalledBuild = InstalledBuild.UNKNOWN) : Comparable<DayKey> {
    override fun compareTo(other: DayKey) = compareValuesBy(this, other, { it.date }, { it.build.installed }, { it.build.version })

    fun encode() = if (build == InstalledBuild.UNKNOWN) "$date" else "$date|${build.installed}|${build.version}"

    companion object {
        /** Throws DateTimeException for a bad date, as the caller expects. */
        fun parse(text: String): DayKey {
            val parts = text.split('|', limit = 3)
            val date = LocalDate.parse(parts[0])
            return if (parts.size < 3) DayKey(date) else DayKey(date, InstalledBuild(parts[2], parts[1].toLongOrNull() ?: 0))
        }
    }
}

class DiagnosticLog {
    val days = sortedMapOf<DayKey, DayTotals>()
    val incidents = ArrayList<Incident>()

    /** Newest system exit record already copied, so none is counted twice. */
    var exitsReadUntil = 0L

    fun day(key: DayKey): DayTotals = days.getOrPut(key, ::DayTotals)

    fun add(incident: Incident) {
        incidents += incident
        incidents.sortBy { it.time }
        while (incidents.size > MAX_INCIDENTS) incidents.removeAt(0)
    }

    fun add(other: DiagnosticLog) {
        for ((key, totals) in other.days) day(key).add(totals)
        for (incident in other.incidents) add(incident)
        exitsReadUntil = maxOf(exitsReadUntil, other.exitsReadUntil)
    }

    fun prune(today: LocalDate) {
        days.keys.removeAll { it.date < today.minusDays(KEEP_DAYS - 1L) }
        val oldest = System.currentTimeMillis() - KEEP_DAYS * 86_400_000L
        incidents.removeAll { it.time < oldest }
    }

    /** Newest first. */
    fun builds(): List<InstalledBuild> = days.keys.map { it.build }.distinct().sortedByDescending { it.installed }

    fun totals(build: InstalledBuild) = DayTotals().also { all -> for ((key, totals) in days) if (key.build == build) all.add(totals) }

    fun toJson(): String = JSONObject().apply {
        put("version", VERSION)
        put("exits", exitsReadUntil)
        put("incidents", JSONArray(incidents.map { it.toJson() }))
        put("days", JSONObject().also { all ->
            for ((key, totals) in days) all.put(key.encode(), JSONObject().apply {
                put("work", JSONObject().also { for ((name, value) in totals.work) it.put(name, value.toJson()) })
                put("frames", JSONObject().also { for ((name, value) in totals.frames) it.put(name, value.toJson()) })
                put("problems", JSONObject().also { for ((name, value) in totals.problems) it.put(name, value) })
            })
        })
    }.toString()

    companion object {
        private const val VERSION = 1
        const val KEEP_DAYS = 14
        const val MAX_INCIDENTS = 20

        /** Null if damaged or from a newer version; measurements are not worth rescuing. */
        fun fromJson(text: String): DiagnosticLog? = try {
            val json = JSONObject(text)
            if (json.getInt("version") != VERSION) null else DiagnosticLog().apply {
                exitsReadUntil = json.getLong("exits")
                val stored = json.getJSONArray("incidents")
                for (i in 0 until stored.length()) incidents += Incident.fromJson(stored.getJSONObject(i))
                val all = json.getJSONObject("days")
                for (key in all.keys()) {
                    val from = all.getJSONObject(key)
                    val to = day(DayKey.parse(key))
                    from.getJSONObject("work").let { for (name in it.keys()) to.work[name] = Timing.fromJson(it.getJSONObject(name)) }
                    from.getJSONObject("frames").let { for (name in it.keys()) to.frames[name] = Frames.fromJson(it.getJSONObject(name)) }
                    from.getJSONObject("problems").let { for (name in it.keys()) to.problems[name] = it.getInt(name) }
                }
            }
        } catch (_: JSONException) {
            null
        } catch (_: java.time.DateTimeException) {
            null
        }
    }
}
