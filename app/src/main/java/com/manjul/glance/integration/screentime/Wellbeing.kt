package com.manjul.glance.integration.screentime

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import android.widget.TextView
import com.manjul.glance.core.diagnostics.Diagnostics

/** Today's numbers exactly as Digital Wellbeing words them, with its most used apps first. */
class WellbeingReading(val total: String, val spokenTotal: String, val apps: List<Pair<String, String>>)

/**
 * Google's Digital Wellbeing has no interface for other apps, but it has a screen time widget. Glance hosts that
 * widget without showing it and reads its labelled texts. Android asks the user once before it is added.
 * Main thread only.
 */
class Wellbeing(private val context: Context) {
    private val manager = AppWidgetManager.getInstance(context)
    private val main = Handler(Looper.getMainLooper())
    private val host = object : AppWidgetHost(context, HOST_ID) {
        override fun onCreateView(context: Context, id: Int, info: AppWidgetProviderInfo?): AppWidgetHostView = Reader(context)
    }
    /** Kept while Glance is away: building it again takes several frames. */
    private var view: AppWidgetHostView? = null
    private var listening = false
    private var refreshedAt = 0L
    private var widgetId = boundId()

    var onChange: () -> Unit = {}
    var reading: WellbeingReading? = null
        private set
    val isConnected: Boolean get() = widgetId != null

    /** The usage page, else the first page, else null when the phone has neither. */
    fun intent(): Intent? = listOf("APP_USAGE_DASHBOARD", "HOME")
        .map { Intent("$PACKAGE.action.$it").setPackage(PACKAGE) }
        .firstOrNull { context.packageManager.resolveActivity(it, PackageManager.MATCH_DEFAULT_ONLY) != null }

    private fun provider(): AppWidgetProviderInfo? = manager.getInstalledProvidersForPackage(PACKAGE, null)
        .firstOrNull { "screentime" in it.provider.className.lowercase() }

    val hasWidget: Boolean get() = provider() != null

    /** Adds the widget. Returns the system's question to show when the user has to agree first. */
    fun connect(): Intent? {
        val provider = provider() ?: return null
        if (isConnected) return null
        val id = host.allocateAppWidgetId()
        if (manager.bindAppWidgetIdIfAllowed(id, provider.provider, size())) {
            finishConnecting()
            return null
        }
        return Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, size())
    }

    /** After the user answered. Ids that were refused are handed back. */
    fun finishConnecting() {
        val before = widgetId
        widgetId = boundId()
        if (widgetId != before) view = null
        for (id in host.appWidgetIds) if (id != widgetId) host.deleteAppWidgetId(id)
    }

    fun disconnect() {
        stop()
        view = null
        refreshedAt = 0L
        for (id in host.appWidgetIds) host.deleteAppWidgetId(id)
        widgetId = null
        reading = null
    }

    /**
     * Listens while the dashboard is in use, and asks for fresh numbers at most once a minute.
     * Reading the widget can take several frames, so it waits until the page has stopped moving.
     */
    fun refresh() {
        if (widgetId == null) return
        main.removeCallbacks(load)
        if (view == null || !listening) main.postDelayed(load, SETTLE_MS) else load()
    }

    private val load = Runnable { Diagnostics.time("wellbeing.load") { load() } }

    private fun load() {
        val id = widgetId ?: return
        try {
            if (!listening) {
                host.startListening()
                listening = true
            }
            if (view == null) view = host.createView(context, id, manager.getAppWidgetInfo(id) ?: return).also { view ->
                // Never on screen, but the widget picks its layout by size.
                val density = context.resources.displayMetrics.density
                val width = (WIDTH_DP * density).toInt()
                val height = (HEIGHT_DP * density).toInt()
                view.measure(exactly(width), exactly(height))
                view.layout(0, 0, width, height)
            }
        } catch (e: RuntimeException) { // The widget service rethrows whatever went wrong on its side.
            Log.w("Glance", "The Digital Wellbeing widget is unavailable", e)
            Diagnostics.problem("wellbeing.widget", e)
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (refreshedAt != 0L && now - refreshedAt < MIN_AGE_MS) return
        refreshedAt = now
        // The widget does not update on a schedule; this is its own refresh button.
        main.post { view?.let { find<View>(it, "screen_time_refresh_view") }?.performClick() }
    }

    fun stop() {
        main.removeCallbacks(load)
        if (!listening) return
        listening = false
        host.stopListening()
    }

    private fun boundId(): Int? = host.appWidgetIds.firstOrNull { manager.getAppWidgetInfo(it)?.provider?.packageName == PACKAGE }

    private fun read(view: AppWidgetHostView) {
        val total = find<TextView>(view, "total_screen_time")
        val text = total?.text?.toString().orEmpty()
        // Shown while loading, or renamed by an update of Digital Wellbeing: keep what we had.
        if (text.isBlank()) return
        val apps = (1..3).mapNotNull { n ->
            if (find<View>(view, "app${n}_container")?.visibility != View.VISIBLE) return@mapNotNull null
            val name = find<TextView>(view, "app${n}_name")?.text?.toString().orEmpty()
            if (name.isBlank()) null else name to find<TextView>(view, "app${n}_time")?.text?.toString().orEmpty()
        }
        reading = WellbeingReading(text, total?.contentDescription?.toString() ?: text, apps)
        onChange()
    }

    private inline fun <reified T : View> find(view: AppWidgetHostView, name: String): T? {
        val resources = try {
            context.packageManager.getResourcesForApplication(PACKAGE)
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }
        val id = resources.getIdentifier(name, "id", PACKAGE)
        return if (id == 0) null else view.findViewById<View>(id) as? T
    }

    private inner class Reader(context: Context) : AppWidgetHostView(context) {
        override fun updateAppWidget(remoteViews: RemoteViews?) {
            super.updateAppWidget(remoteViews)
            main.post { if (view === this) read(this) }
        }
    }

    private companion object {
        const val PACKAGE = "com.google.android.apps.wellbeing"
        const val HOST_ID = 1
        const val WIDTH_DP = 360
        const val HEIGHT_DP = 220
        const val SETTLE_MS = 500L
        const val MIN_AGE_MS = 60_000L

        fun exactly(size: Int) = View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY)

        fun size() = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, WIDTH_DP)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, WIDTH_DP)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, HEIGHT_DP)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, HEIGHT_DP)
        }
    }
}
