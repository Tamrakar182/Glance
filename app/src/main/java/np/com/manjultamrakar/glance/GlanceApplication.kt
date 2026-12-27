package np.com.manjultamrakar.glance

import android.app.Application
import android.os.StrictMode
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import np.com.manjultamrakar.glance.core.diagnostics.Diagnostics
import np.com.manjultamrakar.glance.core.storage.ConfigStore
import np.com.manjultamrakar.glance.core.typography.Type
import np.com.manjultamrakar.glance.feature.notes.NotesStore
import np.com.manjultamrakar.glance.feature.pocket.DraftStore
import np.com.manjultamrakar.glance.integration.battery.BatteryHistory
import np.com.manjultamrakar.glance.integration.battery.BluetoothBatteries
import np.com.manjultamrakar.glance.integration.battery.RemoteDevices
import np.com.manjultamrakar.glance.integration.calendar.CalendarRepository
import np.com.manjultamrakar.glance.integration.launcher.AppRepository
import np.com.manjultamrakar.glance.integration.network.OnlineSections
import np.com.manjultamrakar.glance.integration.screentime.ScreenTimeRepository
import np.com.manjultamrakar.glance.integration.screentime.Wellbeing

interface DataListener {
    fun onDraftChanged()
    fun onAgendaChanged()
    fun onDashboardDataChanged()
}

class GlanceApplication : Application() {
    var dataListener: DataListener? = null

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
    val bluetooth by lazy { BluetoothBatteries(this, io).also { it.onChange = ::dashboardChanged } }
    val devices by lazy { RemoteDevices(this, io).also { it.onChange = ::dashboardChanged } }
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
