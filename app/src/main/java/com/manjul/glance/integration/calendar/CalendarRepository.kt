package com.manjul.glance.integration.calendar

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.CalendarContract.Attendees
import android.provider.CalendarContract.Calendars
import android.provider.CalendarContract.Events
import android.provider.CalendarContract.Instances
import android.util.Log
import com.manjul.glance.core.diagnostics.Diagnostics
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.Executor

class CalendarInfo(val id: Long, val name: String, val account: String)

/** Today's and tomorrow's events from calendars already synced to this device. Idle unless started. */
class CalendarRepository(private val context: Context, private val io: Executor) {
    private val main = Handler(Looper.getMainLooper())
    private val resolver = context.contentResolver
    private var hidden: Set<Long> = emptySet()
    private var running = false
    private var observing = false
    private var stale = true
    private var loadedAt = 0L
    private var generation = 0
    private val requery = Runnable(::query)
    private val observer = object : ContentObserver(main) {
        /** One sync touches many rows; wait for it to go quiet. */
        override fun onChange(selfChange: Boolean) {
            stale = true
            if (!running) return // Read once Glance is on screen again.
            main.removeCallbacks(requery)
            main.postDelayed(requery, QUIET_MS)
        }
    }

    var onChange: () -> Unit = {}

    /** Null while off, not permitted, or not loaded yet. */
    var agenda: Agenda? = null
        private set
    private var loadedFor: Pair<LocalDate, ZoneId>? = null

    val isPermitted: Boolean
        get() = context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun start(hiddenCalendars: Set<Long>) {
        val changed = hiddenCalendars != hidden
        hidden = hiddenCalendars
        if (!isPermitted) {
            stop()
            clear()
            return
        }
        running = true
        if (!observing) {
            observing = true
            stale = true
            resolver.registerContentObserver(Instances.CONTENT_URI, true, observer)
        }
        // The age is a safety net, should a change ever go unreported.
        if (stale || changed || SystemClock.elapsedRealtime() - loadedAt > MAX_AGE_MS) query()
    }

    /** Off screen, changes are only noted. */
    fun stop() {
        if (!running) return
        running = false
        main.removeCallbacks(requery)
    }

    fun clear() {
        generation++
        if (observing) resolver.unregisterContentObserver(observer)
        observing = false
        loadedFor = null
        if (agenda == null) return
        agenda = null
        onChange()
    }

    /** Called each minute; only a new day or time zone needs another query. */
    fun onTimeChanged() {
        if (running && loadedFor != LocalDate.now() to ZoneId.systemDefault()) query()
    }

    fun loadCalendars(deliver: (List<CalendarInfo>) -> Unit) = io.execute {
        val found = ArrayList<CalendarInfo>()
        read {
            resolver.query(
                Calendars.CONTENT_URI, arrayOf(Calendars._ID, Calendars.CALENDAR_DISPLAY_NAME, Calendars.ACCOUNT_NAME),
                "${Calendars.VISIBLE} = 1", null, "${Calendars.ACCOUNT_NAME}, ${Calendars.CALENDAR_DISPLAY_NAME}",
            )?.use {
                while (it.moveToNext()) found += CalendarInfo(it.getLong(0), it.getString(1).orEmpty(), it.getString(2).orEmpty())
            }
        }
        main.post { deliver(found) }
    }

    private fun query() {
        val request = ++generation
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val skip = hidden
        loadedFor = today to zone
        loadedAt = SystemClock.elapsedRealtime()
        stale = false
        main.removeCallbacks(requery)
        io.execute {
            val events = ArrayList<CalendarEvent>()
            val ok = timedRead {
                val range = Agenda.queryRange(today, zone)
                val uri = Instances.CONTENT_URI.buildUpon().also {
                    ContentUris.appendId(it, range.first)
                    ContentUris.appendId(it, range.last)
                }.build()
                // Instances expands recurring events; cancelled and declined occurrences are left out.
                resolver.query(
                    uri, COLUMNS,
                    "${Calendars.VISIBLE} = 1 AND (${Events.STATUS} IS NULL OR ${Events.STATUS} != ${Events.STATUS_CANCELED})" +
                        " AND ${Events.SELF_ATTENDEE_STATUS} != ${Attendees.ATTENDEE_STATUS_DECLINED}",
                    null, null,
                )?.use {
                    while (it.moveToNext()) {
                        if (it.getLong(5) in skip) continue
                        events += CalendarEvent(
                            id = it.getLong(0),
                            title = it.getString(1)?.trim()?.ifEmpty { null } ?: "(No title)",
                            begin = it.getLong(2),
                            end = it.getLong(3),
                            allDay = it.getInt(4) == 1,
                            location = it.getString(6)?.trim().orEmpty(),
                        )
                    }
                }
            }
            main.post {
                if (request != generation) return@post
                if (!ok) {
                    stale = true
                    return@post
                }
                agenda = Agenda(events)
                onChange()
            }
        }
    }

    private inline fun timedRead(block: () -> Unit) = Diagnostics.time("calendar.load") { read(block) }

    /** Permission can be withdrawn at any moment, and vendor providers can fail; neither may take Home down. */
    private inline fun read(block: () -> Unit): Boolean = try {
        block()
        true
    } catch (e: SecurityException) {
        Log.w("Glance", "Calendar permission was withdrawn", e)
        Diagnostics.problem("calendar.load", e)
        false
    } catch (e: RuntimeException) {
        Log.w("Glance", "Calendar provider failed", e)
        Diagnostics.problem("calendar.load", e)
        false
    }

    private companion object {
        const val QUIET_MS = 500L
        const val MAX_AGE_MS = 30 * 60 * 1000L
        val COLUMNS = arrayOf(
            Instances.EVENT_ID, Instances.TITLE, Instances.BEGIN, Instances.END, Instances.ALL_DAY,
            Instances.CALENDAR_ID, Instances.EVENT_LOCATION,
        )
    }
}
