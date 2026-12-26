package com.manjul.glance.core.diagnostics

import android.annotation.TargetApi
import android.app.Activity
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.AtomicFile
import android.util.Log
import android.view.FrameMetrics
import android.view.Window
import com.manjul.glance.BuildConfig
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executor

/**
 * Records where Glance is slow and what goes wrong, on this phone only. Nothing here can reach the network.
 * Totals collect in memory and are written when Glance leaves the screen, so recording causes no work while idle.
 */
object Diagnostics {
    private lateinit var directory: File
    private lateinit var io: Executor
    private var log = DiagnosticLog()
    private var dirty = false
    @Volatile private var stored = false // The file has been merged into [log]; writing before that would lose it.
    private var processReady = 0L
    @Volatile private var starting = false
    @Volatile private var returningSince = 0L
    private var build = InstalledBuild.UNKNOWN

    /** The latest long pieces of work on the main thread, to explain frames that had to wait for it. */
    private val spanNames = arrayOfNulls<String>(SPANS)
    private val spanStarts = LongArray(SPANS)
    private val spanEnds = LongArray(SPANS)
    private var nextSpan = 0

    @Volatile var enabled = true
        private set

    private val file by lazy { AtomicFile(File(directory, "log.json")) }

    fun start(context: Context, io: Executor) {
        this.io = io
        directory = File(context.applicationInfo.dataDir, "no_backup/diagnostics")
        processReady = SystemClock.elapsedRealtime()
        build = InstalledBuild(BuildConfig.VERSION_NAME, context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime)
        val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // A failure in here must not hide the crash itself.
            try {
                if (enabled) {
                    writeCrash(error)
                    // What led up to a crash is worth keeping too, once the older totals are part of it.
                    if (stored) write(synchronized(this) { log.toJson() })
                }
            } catch (_: Throwable) {
            }
            next?.uncaughtException(thread, error)
        }
    }

    /** Follows the setting. Turning it off keeps what is stored until the user clears it. */
    fun configure(on: Boolean) {
        if (enabled == on) return
        enabled = on
        if (!on) synchronized(this) { if (!stored) log = DiagnosticLog() }
    }

    // Recording. Safe from any thread.

    inline fun <T> time(name: String, block: () -> T): T {
        if (!enabled) return block()
        val start = System.nanoTime()
        try {
            return block()
        } finally {
            work(name, (System.nanoTime() - start) / 1e6f)
        }
    }

    @Synchronized fun work(name: String, ms: Float) {
        if (!enabled) return
        today().work.getOrPut(name, ::Timing).add(ms)
        if (ms < SPAN_MS || !Looper.getMainLooper().isCurrentThread) return
        spanNames[nextSpan] = name
        spanEnds[nextSpan] = System.nanoTime()
        spanStarts[nextSpan] = spanEnds[nextSpan] - (ms * 1e6f).toLong()
        nextSpan = (nextSpan + 1) % SPANS
    }

    /** The measured work that overlaps the wait most. */
    private fun busyBetween(from: Long, to: Long): String {
        var found = "unknown"
        var most = 0L
        for (i in 0 until SPANS) {
            val overlap = minOf(to, spanEnds[i]) - maxOf(from, spanStarts[i])
            if (overlap > most) {
                most = overlap
                found = spanNames[i] ?: continue
            }
        }
        return found
    }

    /** Measures how long tasks wait for the single background thread, which one slow task can hold up. */
    fun measured(executor: Executor) = Executor { task ->
        val queued = System.nanoTime()
        executor.execute {
            work("io.wait", (System.nanoTime() - queued) / 1e6f)
            task.run()
        }
    }

    /** [name] must be a fixed word: no app names, no text from the user. */
    @Synchronized fun problem(name: String, error: Throwable? = null) {
        if (!enabled) return
        today().problems.merge(if (error == null) name else "$name ${error.javaClass.simpleName}", 1, Int::plus)
    }

    private fun today(): DayTotals {
        dirty = true
        return log.day(DayKey(LocalDate.now(), build))
    }

    // Start-up

    /** Only a launch right after the process began is a cold start; Android may also start it ahead of time. */
    fun activityCreated() {
        if (processReady == 0L) return
        starting = SystemClock.elapsedRealtime() - processReady < COLD_WINDOW_MS
        processReady = 0L
    }

    /** Home has drawn its apps for the first time in this process. Called from the render thread. */
    fun homeDrawn() {
        val took = SystemClock.elapsedRealtime() - Process.getStartElapsedRealtime()
        // Longer than this means nobody was waiting: the screen was off, or the process was made ready in advance.
        if (starting && took < LONGEST_START_MS) work(DiagnosticReport.COLD_START, took.toFloat())
        starting = false
    }

    fun returning() {
        returningSince = SystemClock.elapsedRealtime()
    }

    /** The first frame after [returning]. Called from the render thread. */
    fun returned() {
        val since = returningSince
        returningSince = 0L
        if (since == 0L) return
        val took = SystemClock.elapsedRealtime() - since
        if (took < LONGEST_START_MS) work(DiagnosticReport.RETURN, took.toFloat())
    }

    /** Whatever was being timed did not happen in front of the user. */
    fun activityStopped() {
        starting = false
        returningSince = 0L
    }

    // Frames

    class FrameWatcher(private val activity: Activity, private val surface: () -> String) : Window.OnFrameMetricsAvailableListener {
        private var watching = false
        private var budgetNanos = 16_666_667L

        fun watch(on: Boolean) {
            if (on == watching) return
            watching = on
            if (on) activity.window.addOnFrameMetricsAvailableListener(this, Handler(Looper.getMainLooper()))
            else activity.window.removeOnFrameMetricsAvailableListener(this)
        }

        fun refreshRateChanged() {
            val rate = activity.window.decorView.display?.refreshRate ?: return
            if (rate > 0f) budgetNanos = (1e9f / rate).toLong()
        }

        override fun onFrameMetricsAvailable(window: Window, metrics: FrameMetrics, dropped: Int) {
            if (metrics.getMetric(FrameMetrics.FIRST_DRAW_FRAME) == 1L) return
            val total = metrics.getMetric(FrameMetrics.TOTAL_DURATION)
            // From Android 12 the system says how long this frame really had, buffering included.
            val budget = if (Build.VERSION.SDK_INT >= 31) metrics.getMetric(FrameMetrics.DEADLINE).takeIf { it > 0 } ?: budgetNanos else budgetNanos
            var longest = FramePart.WAITING
            var most = -1L
            for (part in PARTS.indices) {
                val nanos = if (part == FramePart.RENDER.ordinal) {
                    metrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION) + metrics.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION)
                } else metrics.getMetric(PARTS[part])
                if (nanos > most) {
                    most = nanos
                    longest = FramePart.entries[part]
                }
            }
            val planned = metrics.getMetric(FrameMetrics.INTENDED_VSYNC_TIMESTAMP)
            val waited = metrics.getMetric(FrameMetrics.UNKNOWN_DELAY_DURATION)
            frame(surface(), total / 1e6f, total > budget, longest, planned, planned + waited)
        }
    }

    @Synchronized private fun frame(surface: String, ms: Float, slow: Boolean, longest: FramePart, planned: Long, begun: Long) {
        if (!enabled) return
        val busy = if (slow && longest == FramePart.WAITING) busyBetween(planned, begun) else null
        today().frames.getOrPut(surface, ::Frames).add(ms, slow, longest, busy)
    }

    /** In the order of [FramePart]; the last is added up from two. */
    private val PARTS = intArrayOf(
        FrameMetrics.UNKNOWN_DELAY_DURATION, FrameMetrics.INPUT_HANDLING_DURATION, FrameMetrics.ANIMATION_DURATION,
        FrameMetrics.LAYOUT_MEASURE_DURATION, FrameMetrics.DRAW_DURATION, FrameMetrics.SYNC_DURATION, FrameMetrics.COMMAND_ISSUE_DURATION,
    )

    // Storage

    /** Writes what is new. Also the first read of the file and of Android's own exit records, kept away from start-up. */
    fun save(context: Context) {
        val app = context.applicationContext
        io.execute {
            try {
                if (!stored) load(app)
                val text = synchronized(this) {
                    if (!dirty) return@execute
                    dirty = false
                    log.prune(LocalDate.now())
                    log.toJson()
                }
                write(text)
            } catch (e: IOException) {
                Log.w("Glance", "Diagnostics could not be saved", e)
            }
        }
    }

    /** Delivers a finished copy of everything on the main thread. */
    fun read(context: Context, deliver: (log: DiagnosticLog, report: String) -> Unit) {
        val app = context.applicationContext
        val main = Handler(Looper.getMainLooper())
        io.execute {
            if (!stored) load(app)
            val copy = synchronized(this) { DiagnosticLog().also { it.add(log) } }
            val report = DiagnosticReport.write(copy, header(), ZoneId.systemDefault())
            main.post { deliver(copy, report) }
        }
    }

    fun clear(done: () -> Unit) {
        val main = Handler(Looper.getMainLooper())
        io.execute {
            crashFiles().forEach(File::delete)
            // Otherwise Android's older exit records would come straight back.
            val text = synchronized(this) {
                log = DiagnosticLog().apply { exitsReadUntil = System.currentTimeMillis() }
                stored = true
                dirty = false
                log.toJson()
            }
            try {
                write(text)
            } catch (e: IOException) {
                Log.w("Glance", "Diagnostics could not be cleared", e)
            }
            main.post(done)
        }
    }

    private fun header() = "Glance ${BuildConfig.VERSION_NAME} (${BuildConfig.BUILD_TYPE}), ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}"

    private fun load(context: Context) {
        val before = try {
            DiagnosticLog.fromJson(String(file.readFully()))
        } catch (_: IOException) {
            null // Not written yet.
        } ?: DiagnosticLog()
        val crashes = crashFiles()
        val found = if (enabled) {
            crashes.mapNotNull(::readCrash) + systemExits(context, before.exitsReadUntil)
        } else emptyList()
        synchronized(this) {
            log.add(before)
            for (incident in found) {
                log.add(incident)
                log.exitsReadUntil = maxOf(log.exitsReadUntil, incident.time)
                dirty = true
            }
            stored = true
        }
        crashes.forEach(File::delete)
    }

    private fun crashFiles(): List<File> = directory.listFiles { file -> file.name.startsWith(CRASH) }.orEmpty().sortedBy { it.name }

    private fun readCrash(file: File): Incident? = try {
        Incident.fromJson(JSONObject(file.readText()))
    } catch (_: JSONException) {
        null
    } catch (_: IOException) {
        null
    }

    private fun writeCrash(error: Throwable) {
        directory.mkdirs()
        if (crashFiles().size >= MAX_CRASH_FILES) return
        val now = System.currentTimeMillis()
        File(directory, "$CRASH$now").writeText(Incident(now, "crash", BuildConfig.VERSION_NAME, Incident.stackOf(error)).toJson().toString())
    }

    /** Freezes, native crashes and kills never reach the exception handler, but Android 11 and later remember them. */
    private fun systemExits(context: Context, after: Long): List<Incident> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        return try {
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 20)
                .filter { it.timestamp > after }
                .mapNotNull { exit ->
                    val kind = when (exit.reason) {
                        ApplicationExitInfo.REASON_ANR -> "not responding"
                        ApplicationExitInfo.REASON_CRASH_NATIVE -> "native crash"
                        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to start"
                        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "stopped for using too much"
                        else -> return@mapNotNull null
                    }
                    Incident(exit.timestamp, kind, "", if (exit.reason == ApplicationExitInfo.REASON_ANR) traceOf(exit) else "")
                }
        } catch (e: RuntimeException) {
            Log.w("Glance", "Exit records are unavailable", e)
            emptyList()
        }
    }

    /** The freeze itself is worth recording even when its trace is missing. */
    @TargetApi(30)
    private fun traceOf(exit: ApplicationExitInfo): String = try {
        exit.traceInputStream?.bufferedReader()?.use { Incident.mainThreadOf(it.readText()) }.orEmpty()
    } catch (e: IOException) {
        Log.w("Glance", "A freeze has no readable trace", e)
        ""
    }

    private fun write(text: String) {
        directory.mkdirs()
        val out = file.startWrite()
        try {
            out.write(text.toByteArray())
            file.finishWrite(out)
        } catch (e: IOException) {
            file.failWrite(out)
            throw e
        }
    }

    private const val CRASH = "crash-"
    private const val MAX_CRASH_FILES = 5
    private const val COLD_WINDOW_MS = 1000L
    private const val LONGEST_START_MS = 15_000L
    private const val SPANS = 16
    private const val SPAN_MS = 2f
}
