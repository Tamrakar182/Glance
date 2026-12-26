package com.manjul.glance

import android.app.Application
import android.os.StrictMode
import com.manjul.glance.core.diagnostics.Diagnostics
import com.manjul.glance.core.storage.ConfigStore
import com.manjul.glance.core.typography.Type
import com.manjul.glance.feature.notes.NotesStore
import com.manjul.glance.feature.pocket.DraftStore
import com.manjul.glance.integration.battery.BatteryHistory
import com.manjul.glance.integration.calendar.CalendarRepository
import com.manjul.glance.integration.launcher.AppRepository
import com.manjul.glance.integration.network.OnlineSections
import com.manjul.glance.integration.screentime.ScreenTimeRepository
import com.manjul.glance.integration.screentime.Wellbeing
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** Told on the main thread when stored or fetched data changes. */
interface DataListener {
    fun onDraftChanged()
    fun onAgendaChanged()
    fun onDashboardDataChanged()
}

class GlanceApplication : Application() {
    /** The screen in front. Stores outlive it, so it must clear this when destroyed. */
    var dataListener: DataListener? = null

    /** The single background thread for disk and PackageManager work; ordering keeps writes consistent. */
    val io: Executor = Diagnostics.measured(Executors.newSingleThreadExecutor { Thread(it, "glance-io") })
    lateinit var type: Type
        private set
    lateinit var config: ConfigStore
        private set
    lateinit var apps: AppRepository
        private set
    val draft by lazy { DraftStore(this, io).also { it.onChange = { dataListener?.onDraftChanged() } } }
    val notes by lazy { NotesStore(this, io).also { it.onChange = ::dashboardChanged } }
    val screenTime by lazy { ScreenTimeRepository(this, io).also { it.onChange = ::dashboardChanged } }
    val wellbeing by lazy { Wellbeing(this).also { it.onChange = ::dashboardChanged } }
    val battery by lazy { BatteryHistory(this, io).also { it.onChange = ::dashboardChanged } }
    val online by lazy {
        OnlineSections(this).also {
            it.weather.onChange = ::dashboardChanged
            it.github.onChange = ::dashboardChanged
        }
    }
    val calendar by lazy { CalendarRepository(this, io).also { it.onChange = { dataListener?.onAgendaChanged() } } }

    private fun dashboardChanged() {
        dataListener?.onDashboardDataChanged()
    }

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            StrictMode.setThreadPolicy(StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
            StrictMode.setVmPolicy(StrictMode.VmPolicy.Builder().detectAll().penaltyLog().build())
        }
        Diagnostics.start(this, io)
        type = Type(this, io)
        config = ConfigStore(this, io)
        apps = AppRepository(this, config, io)
    }
}
