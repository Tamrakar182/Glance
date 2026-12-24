package com.manjul.glance.integration.screentime

import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.util.Log
import com.manjul.glance.core.diagnostics.Diagnostics
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executor

/** The last seven days of screen time, oldest first. Works only when asked; nothing runs in the background. */
class ScreenTimeRepository(private val context: Context, private val io: Executor) {
    private val usage = context.getSystemService(UsageStatsManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var loading = false
    private var loadedAt = 0L

    /** Finished days never change, so only today is read again. Used on [io] only. */
    private val finished = HashMap<Pair<LocalDate, ZoneId>, DayUsage>()

    var onChange: () -> Unit = {}
    var week: List<DayUsage>? = null
        private set

    @Suppress("DEPRECATION") // unsafeCheckOpNoThrow was itself deprecated in favour of a method added in API 36.
    val isPermitted: Boolean
        get() = context.getSystemService(AppOpsManager::class.java).unsafeCheckOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName,
        ) == AppOpsManager.MODE_ALLOWED

    fun refresh() {
        val now = System.currentTimeMillis()
        if (loading || now - loadedAt in 0 until MIN_AGE_MS || !isPermitted) return
        loading = true
        io.execute {
            val result = try {
                Diagnostics.time("screentime.load") { load(now) }
            } catch (e: RuntimeException) { // Some vendors throw from this service while the user is locked.
                Log.w("Glance", "Usage statistics are unavailable", e)
                Diagnostics.problem("screentime.load", e)
                null
            }
            main.post {
                loading = false
                if (result != null) {
                    week = result
                    loadedAt = now
                    onChange()
                }
            }
        }
    }

    private fun load(now: Long): List<DayUsage> {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val days = (6L downTo 0L).map { today.minusDays(it) }
        val missing = days.filter { it != today && it to zone !in finished }
        val first = missing.firstOrNull() ?: today
        // Start a little early to catch an app that was already open at midnight.
        val start = first.atStartOfDay(zone).toInstant().toEpochMilli() - LEAD_IN_MS
        val wanted = days.filter { it >= first }
        val fresh = ScreenTime.compute(read(start, now), wanted, zone, now, homeScreens())
        finished.keys.retainAll { it.second == zone && it.first in days }
        for (day in fresh) if (day.date != today) finished[day.date to zone] = day
        return days.map { date -> fresh.firstOrNull { it.date == date } ?: finished.getValue(date to zone) }
    }

    private fun homeScreens(): Set<String> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val others = context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        // Settings offers a stand-in home screen, but time spent in Settings is real.
        return others.map { it.activityInfo.packageName }.filter { it != "com.android.settings" }.toSet() + context.packageName
    }

    private fun read(start: Long, end: Long): List<UsageEvent> {
        val events = usage.queryEvents(start, end) ?: return emptyList()
        val out = ArrayList<UsageEvent>()
        val event = UsageEvents.Event()
        while (events.getNextEvent(event)) {
            val kind = when (event.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> UsageKind.RESUMED
                UsageEvents.Event.ACTIVITY_PAUSED, UsageEvents.Event.ACTIVITY_STOPPED -> UsageKind.LEFT
                UsageEvents.Event.SCREEN_NON_INTERACTIVE, UsageEvents.Event.DEVICE_SHUTDOWN -> UsageKind.SCREEN_OFF
                else -> continue
            }
            out += UsageEvent(kind, event.packageName.orEmpty(), event.className.orEmpty(), event.timeStamp)
        }
        return out
    }

    private companion object {
        const val MIN_AGE_MS = 60_000L
        const val LEAD_IN_MS = 3 * 3_600_000L
    }
}
