package np.com.manjultamrakar.glance

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.Toast
import np.com.manjultamrakar.glance.core.animation.FrameLoop
import np.com.manjultamrakar.glance.core.components.Sheet
import np.com.manjultamrakar.glance.core.components.SheetItem
import np.com.manjultamrakar.glance.core.diagnostics.DayTotals
import np.com.manjultamrakar.glance.core.diagnostics.DiagnosticLog
import np.com.manjultamrakar.glance.core.diagnostics.DiagnosticReport
import np.com.manjultamrakar.glance.core.diagnostics.Diagnostics
import np.com.manjultamrakar.glance.core.rendering.Target
import np.com.manjultamrakar.glance.core.debug.Inspector
import np.com.manjultamrakar.glance.core.storage.DoubleTapAction
import np.com.manjultamrakar.glance.core.storage.GlanceConfig
import np.com.manjultamrakar.glance.core.storage.ThemeMode
import np.com.manjultamrakar.glance.core.theme.Palette
import np.com.manjultamrakar.glance.feature.actionwheel.BuiltIn
import np.com.manjultamrakar.glance.feature.actionwheel.Glyphs
import np.com.manjultamrakar.glance.feature.actionwheel.WheelAction
import np.com.manjultamrakar.glance.feature.actionwheel.WheelMath
import np.com.manjultamrakar.glance.feature.actionwheel.WheelView
import np.com.manjultamrakar.glance.feature.dashboard.DashboardState
import np.com.manjultamrakar.glance.feature.dashboard.DashboardView
import np.com.manjultamrakar.glance.feature.dashboard.DeviceBattery
import np.com.manjultamrakar.glance.feature.dashboard.DeviceGroup
import np.com.manjultamrakar.glance.feature.dashboard.Section
import np.com.manjultamrakar.glance.feature.drawer.AppEntry
import np.com.manjultamrakar.glance.feature.drawer.DrawerView
import np.com.manjultamrakar.glance.feature.home.HomeView
import np.com.manjultamrakar.glance.feature.notes.Note
import np.com.manjultamrakar.glance.feature.notes.Notes
import np.com.manjultamrakar.glance.feature.pocket.Accounts
import np.com.manjultamrakar.glance.feature.pocket.Amount
import np.com.manjultamrakar.glance.feature.pocket.Draft
import np.com.manjultamrakar.glance.feature.pocket.PocketView
import np.com.manjultamrakar.glance.feature.pocket.Preset
import np.com.manjultamrakar.glance.feature.sets.AppSet
import np.com.manjultamrakar.glance.feature.sets.SetIcon
import np.com.manjultamrakar.glance.feature.settings.Credit
import np.com.manjultamrakar.glance.feature.settings.Credits
import np.com.manjultamrakar.glance.feature.settings.Setting
import np.com.manjultamrakar.glance.feature.settings.SettingsView
import np.com.manjultamrakar.glance.integration.battery.BatteryLink
import np.com.manjultamrakar.glance.integration.battery.BatteryState
import np.com.manjultamrakar.glance.integration.battery.PairResult
import np.com.manjultamrakar.glance.integration.battery.RemoteAddress
import np.com.manjultamrakar.glance.integration.battery.RemoteBattery
import np.com.manjultamrakar.glance.integration.calendar.CalendarEvent
import np.com.manjultamrakar.glance.integration.cashew.Cashew
import np.com.manjultamrakar.glance.integration.github.GitHub
import np.com.manjultamrakar.glance.integration.launcher.AppKey
import np.com.manjultamrakar.glance.integration.launcher.AppRepository
import np.com.manjultamrakar.glance.integration.system.Flashlight
import np.com.manjultamrakar.glance.navigation.Workspace
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.time.ZoneId

class MainActivity : Activity(), HomeView.Actions, DrawerView.Actions, DashboardView.Actions,
    PocketView.Actions, WheelView.Actions, DataListener {
    private val app get() = application as GlanceApplication
    private lateinit var home: HomeView
    private lateinit var dashboard: DashboardView
    private lateinit var pocket: PocketView
    private lateinit var drawer: DrawerView
    private val cashew by lazy { Cashew(this) }
    private lateinit var settings: SettingsView
    private lateinit var sheet: Sheet
    private lateinit var workspace: Workspace
    private lateinit var palette: Palette
    private val onConfig: (GlanceConfig) -> Unit = { render() }
    private val onApps: () -> Unit = { render() }
    private var started = false
    private var batteryRegistered = false
    private var calendarUsed = false
    private var battery: BatteryState? = null
    private var inspector: View? = null
    private var frameWatcher: Diagnostics.FrameWatcher? = null
    private var homeSeen = false

    private class Page(val title: String, val parent: Page?, val settings: () -> List<Setting>)

    private var page: Page? = null
    private var pendingReport = ""
    private var setToast: Toast? = null

    private val clockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = onMinute()
    }
    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = showBattery(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Diagnostics.activityCreated()
        window.setFormat(PixelFormat.TRANSLUCENT)
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        home = HomeView(this, app.type, this)
        dashboard = DashboardView(this, app.type, this)
        pocket = PocketView(this, app.type, this)
        app.dataListener = this
        drawer = DrawerView(this, app.type, this)
        settings = SettingsView(this, app.type) { workspace.goBack() }
        sheet = Sheet(this, app.type)
        val wheel = WheelView(this, app.type, app.apps.icons, this)
        workspace = Workspace(this, home, dashboard, pocket, drawer, settings, wheel, sheet)
        palette = Palette.of(app.config.current)
        workspace.onCustomize = { showSettings() }
        workspace.onSettingsBack = ::leavePage
        workspace.onSettingsClosed = { page = null }
        frameWatcher = Diagnostics.FrameWatcher(this) { workspace.showing }
        workspace.onDashboardShown = ::refreshDashboard
        workspace.onSwipeDown = { runGesture(app.config.current.swipeDown) }
        if (BuildConfig.DEBUG) workspace.addView(Inspector.attach(this).also { inspector = it })
        setContentView(workspace)
        drawEdgeToEdge()
        listenForBack()
        app.config.addListener(onConfig)
        app.apps.addListener(onApps)
        app.type.onReady(::render)
    }

    override fun onDestroy() {
        frameWatcher?.watch(false)
        app.config.removeListener(onConfig)
        app.apps.removeListener(onApps)
        if (app.dataListener === this) app.dataListener = null
        if (BuildConfig.DEBUG) inspector?.let(Inspector::detach)
        super.onDestroy()
    }

    override fun onStart() {
        super.onStart()
        started = true
        Diagnostics.time("main.start") { home.batch(::begin) }
    }

    private fun begin() {
        registerReceiver(clockReceiver, IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        })
        updateBatteryReceiver()
        updateCalendar()
        onMinute()
    }

    override fun onRestart() {
        super.onRestart()
        Diagnostics.returning()
        home.viewTreeObserver.registerFrameCommitCallback(Diagnostics::returned)
        workspace.returned()
    }

    private fun onMinute() {
        if (app.config.current.calendarEnabled) app.calendar.onTimeChanged()
        renderAgenda()
        renderOffer()
        if (isDashboardOpen) refreshDashboard()
        home.updateTime()
    }

    private fun updateCalendar() {
        val config = app.config.current
        if (started && config.calendarEnabled) {
            app.calendar.start(config.hiddenCalendars)
            calendarUsed = true
        } else if (calendarUsed) {
            app.calendar.stop()
            if (!config.calendarEnabled) {
                app.calendar.clear()
                calendarUsed = false
            }
        }
    }

    private val isDashboardOpen get() = dashboard.visibility == View.VISIBLE

    private fun refreshDashboard() {
        val sections = app.config.current.sections
        if (Section.SCREEN_TIME in sections && !usesWellbeing()) app.screenTime.refresh()
        if (Section.SCREEN_TIME in sections && usesWellbeing()) app.wellbeing.refresh()
        val config = app.config.current
        if (Section.BATTERY in sections) {
            if (config.bluetoothBatteries) app.bluetooth.refresh()
            app.devices.refresh()
        }
        if (Section.WEATHER in sections) config.city?.let {
            app.online.weather.refresh(it.key)
        }
        if (Section.GITHUB in sections && config.githubUser.isNotEmpty()) app.online.github.refresh(config.githubUser)
        renderDashboard()
    }

    private fun renderDashboard() {
        val config = app.config.current
        if (!isDashboardOpen) return
        val sections = config.sections
        val wellbeing = Section.SCREEN_TIME in sections && usesWellbeing()
        val usage = Section.SCREEN_TIME in sections && !wellbeing
        dashboard.show(
            DashboardState(
                config = config,
                agenda = if (config.calendarEnabled) app.calendar.agenda else null,
                calendarPermitted = config.calendarEnabled && app.calendar.isPermitted,
                notes = if (Section.NOTES in sections) app.notes.notes else emptyList(),
                usesWellbeing = wellbeing,
                wellbeingConnected = wellbeing && app.wellbeing.isConnected,
                wellbeing = if (wellbeing) app.wellbeing.reading else null,
                usagePermitted = usage && app.screenTime.isPermitted,
                week = if (usage) app.screenTime.week else null,
                battery = battery,
                batterySamples = if (Section.BATTERY in sections) app.battery.samples else emptyList(),
                deviceGroups = if (Section.BATTERY in sections) deviceGroups(config) else emptyList(),
                appName = { name ->
                    app.apps.index?.entries?.firstOrNull { it.key.packageName == name }?.label ?: name.substringAfterLast('.')
                },
                weather = if (Section.WEATHER in sections && config.city != null) app.online.weather else null,
                github = if (Section.GITHUB in sections && config.githubUser.isNotEmpty()) app.online.github else null,
            ),
            palette,
        )
    }

    private fun deviceGroups(config: GlanceConfig): List<DeviceGroup> {
        val nearby = if (config.bluetoothBatteries && app.bluetooth.isPermitted) app.bluetooth.devices else emptyList()
        val phone = DeviceGroup("Bluetooth", null, nearby.map { DeviceBattery(it.name, it.percent, false) }, null)
        return listOf(phone).filter { it.connected.isNotEmpty() } + app.devices.devices.map { device ->
            DeviceGroup(device.label, device.own?.let(::deviceBattery), device.connected.map(::deviceBattery), device.readAt)
        }
    }

    private fun deviceBattery(battery: RemoteBattery) = DeviceBattery(battery.name, battery.percent, battery.charging, battery.level)

    override fun onDraftChanged() = renderPocket()
    override fun onAgendaChanged() = renderAgenda()
    override fun onDashboardDataChanged() = renderDashboard()

    private fun renderAgenda() {
        val config = app.config.current
        val on = config.calendarEnabled
        val agenda = if (on) app.calendar.agenda else null
        renderDashboard()
        home.setNextEvent(
            if (config.showNextEvent) agenda?.upcoming(System.currentTimeMillis(), ZoneId.systemDefault()) else null,
        )
    }

    override fun onResume() {
        super.onResume()
        Diagnostics.time("main.resume", ::onShown)
    }

    private fun onShown() {
        home.setDefaultLauncher(getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME))
        if (app.type.isReady && workspace.isSettingsOpen) showSettings()
        frameWatcher?.refreshRateChanged()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME) || intent.hasCategory(Intent.CATEGORY_LAUNCHER)) {
            workspace.goHome(animate = hasWindowFocus())
        }
    }

    private fun listenForBack() {
        if (Build.VERSION.SDK_INT >= 33) {
            val callback = if (Build.VERSION.SDK_INT >= 34) object : OnBackAnimationCallback {
                override fun onBackProgressed(event: BackEvent) = workspace.previewBack(event.progress)
                override fun onBackCancelled() = workspace.previewBack(0f)
                override fun onBackInvoked() {
                    workspace.goBack()
                }
            } else OnBackInvokedCallback { workspace.goBack() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
        }
    }

    @Deprecated("Replaced by OnBackInvokedDispatcher from API 33")
    @SuppressLint("GestureBackNavigation")
    override fun onBackPressed() {
        workspace.goBack()
    }

    override fun onStop() {
        started = false
        Diagnostics.activityStopped()
        updateCalendar()
        sheet.close(animate = false)
        workspace.closeDrawer(animate = false)
        unregisterReceiver(clockReceiver)
        updateBatteryReceiver()
        Diagnostics.save(this)
        if (usesWellbeing()) app.wellbeing.stop()
        super.onStop()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        app.apps.onLocales(newConfig.locales)
        home.relayout()
    }

    private fun render() = Diagnostics.time("main.render") { home.batch(::renderAll) }

    private fun renderAll() {
        if (!app.type.isReady) return
        val config = app.config.current
        app.type.systemFont = config.systemFont
        FrameLoop.speed = config.motionSpeed / 100f
        if (app.config.isLoaded) {
            Diagnostics.configure(config.diagnostics)
            frameWatcher?.watch(config.diagnostics)
        }
        workspace.swapPages(config.swapPages)
        palette = Palette.of(config)
        applyBackground(config)
        applySystemBars(config, palette)
        updateBatteryReceiver()
        updateCalendar()
        renderAgenda()
        if (isDashboardOpen) refreshDashboard()
        renderPocket()
        val index = app.apps.index.takeIf { app.config.isLoaded }
        if (BuildConfig.DEBUG) Inspector.indexSize = index?.entries?.size ?: 0
        home.show(config, palette, index)
        if (index != null && !homeSeen) {
            homeSeen = true
            home.viewTreeObserver.registerFrameCommitCallback {
                Diagnostics.homeDrawn()
                Diagnostics.save(this)
                workspace.post(::loadIcons)
            }
        } else if (homeSeen) {
            loadIcons()
        }
        drawer.show(config, palette, index, app.apps.recent)
        showSettings()
    }

    private fun loadIcons() {
        val config = app.config.current
        app.apps.icons.load(config.wheel.mapNotNull(WheelAction::appKey) + config.sets.flatMap { it.apps })
    }

    private fun showSettings() {
        val config = app.config.current
        page?.let {
            settings.show(it.title, it.settings(), palette, config.haptics)
            return
        }
        val items = if (workspace.isCustomizing) customizeSettings(config) else settingsList()
        settings.show(if (workspace.isCustomizing) SettingsView.CUSTOMIZE else SettingsView.ROOT, items, palette, config.haptics)
    }

    private fun applyBackground(config: GlanceConfig) {
        val alpha = if (config.wallpaper) config.wallpaperDim * 255 / 100 else 255
        workspace.setBackdrop((palette.background and 0x00FFFFFF) or (alpha shl 24))
        if (config.wallpaper) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
    }

    private fun updateBatteryReceiver() {
        val config = app.config.current
        val wanted = started && (config.showBattery || Section.BATTERY in config.sections)
        if (!config.showBattery) home.setBattery(null)
        if (wanted == batteryRegistered) return
        batteryRegistered = wanted
        if (wanted) {
            registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.let(::showBattery)
        } else {
            unregisterReceiver(batteryReceiver)
        }
    }

    private fun showBattery(intent: Intent) {
        val state = BatteryState.from(intent) ?: return
        battery = state
        val config = app.config.current
        if (config.showBattery) home.setBattery(state.percent)
        if (Section.BATTERY in config.sections) app.battery.record(state.percent)
        renderDashboard()
    }

    @Suppress("DEPRECATION")
    private fun drawEdgeToEdge() {
        if (Build.VERSION.SDK_INT >= 35) return
        if (Build.VERSION.SDK_INT >= 30) window.setDecorFitsSystemWindows(false)
        window.isNavigationBarContrastEnforced = false
        window.isStatusBarContrastEnforced = false
    }

    @Suppress("DEPRECATION")
    private fun applySystemBars(config: GlanceConfig, palette: Palette) {
        if (Build.VERSION.SDK_INT >= 30) {
            val controller = window.insetsController ?: return
            val light = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            controller.setSystemBarsAppearance(if (palette.isDark) 0 else light, light)
            controller.systemBarsBehavior = android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (config.showStatusBar) controller.show(WindowInsets.Type.statusBars())
            else controller.hide(WindowInsets.Type.statusBars())
        } else {
            var flags = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            if (!palette.isDark) {
                flags = flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            }
            if (!config.showStatusBar) {
                flags = flags or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            }
            window.decorView.systemUiVisibility = flags
        }
    }

    override fun openAlarms() = open(Intent(AlarmClock.ACTION_SHOW_ALARMS), "No clock app found")

    override fun openCalendar() {
        val today = CalendarContract.CONTENT_URI.buildUpon().appendPath("time")
            .appendPath(System.currentTimeMillis().toString()).build()
        openInCalendar(Intent(Intent.ACTION_VIEW, today))
    }

    override fun createEvent() = openInCalendar(Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI))

    override fun openEvent(event: CalendarEvent) = openInCalendar(
        Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, event.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, event.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, event.end),
    )

    private fun openInCalendar(intent: Intent) {
        try {
            startActivity(Intent(intent).setPackage(GOOGLE_CALENDAR).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            open(intent, "No calendar app found")
        }
    }

    override fun openDashboard() = workspace.openDashboard()

    private fun renderPocket() {
        if (!app.type.isReady) return
        val config = app.config.current
        val draft = app.draft.draft
        pocket.show(config, palette, draft)
        val amount = "${config.currency} ${draft.amount.display(config.currency)}"
        renderOffer()
        home.setPendingExpense(
            when {
                draft.amount.isZero -> null
                draft.handedOver -> "$amount  ·  saved in Cashew?"
                else -> "$amount  ·  not added yet"
            },
        )
    }

    private fun renderOffer() {
        if (!app.draft.draft.isEmpty) app.draft.dropOffer()
        home.setExpenseOffer(app.draft.hasOffer(System.currentTimeMillis()))
    }

    override fun openPocket() = workspace.openPocket()

    override fun acceptExpenseOffer() {
        val paidWith = app.draft.offeredApp?.let { app.apps.index?.get(it) }
        dismissExpenseOffer()
        val accounts = app.config.current.accounts
        val account = paidWith?.let { Accounts.matching(it.label, accounts) ?: Accounts.matching(it.systemLabel, accounts) }
        if (account != null) app.draft.update { it.copy(account = account) }
        openPocket()
    }

    override fun dismissExpenseOffer() {
        app.draft.dropOffer()
        home.setExpenseOffer(false)
    }

    override fun editDraft(change: (Draft) -> Draft) = app.draft.update(change)

    override fun editTitle() = sheet.showInput(
        palette, "Description", app.draft.draft.title,
        save = { text -> app.draft.update { it.copy(title = text.take(MAX_TITLE)) } }, extra = emptyList(),
    )

    override fun submitExpense() {
        val draft = app.draft.draft
        if (draft.handedOver) return
        if (draft.amount.isZero) {
            toast("Enter an amount first")
            return
        }
        when (cashew.status(app.config.current.trustedCashewSigner)) {
            Cashew.Status.READY -> handOver()
            Cashew.Status.MISSING -> toast("Cashew isn't installed. Your expense is kept here.")
            Cashew.Status.UNKNOWN_SIGNER -> sheet.showMenu(
                palette, "This Cashew isn't signed by its known developers", listOf(
                    SheetItem("Trust this copy") {
                        edit { it.copy(trustedCashewSigner = cashew.signer()) }
                        handOver()
                    },
                    SheetItem("Cancel") {},
                ),
            )
        }
    }

    private fun handOver() {
        val draft = app.draft.draft
        if (draft.handedOver) return
        app.draft.update { it.copy(handedOver = true) }
        if (!cashew.handOver(this, draft, app.config.current.cashewInstant)) {
            app.draft.update { it.copy(handedOver = false) }
            toast("Cashew couldn't be opened. Your expense is kept here.")
        }
    }

    override fun openCashew() {
        if (cashew.open(this)) return
        toast(if (cashew.signer() == null) "Cashew isn't installed" else "Cashew couldn't be opened")
    }

    override fun expenseSaved() = app.draft.update { Draft(account = it.account) }

    override fun expenseNotSaved() = app.draft.update { it.copy(handedOver = false) }

    override fun chooseMore() {
        val config = app.config.current
        sheet.showMenu(palette, "Expense details", listOf(
            SheetItem("Preset") {
                sheet.showMenu(palette, "Preset", config.presets.map { SheetItem(it.name) { app.draft.update(it::applyTo) } })
            },
            SheetItem("Account: ${app.draft.draft.account ?: "Cashew's default"}") {
                sheet.showMenu(palette, "Account", config.accounts.map { name ->
                    SheetItem(name) { app.draft.update { it.copy(account = name) } }
                } + SheetItem("Cashew's default") { app.draft.update { it.copy(account = null) } })
            },
            SheetItem("Category: ${app.draft.draft.category ?: "none"}") {
                sheet.showMenu(palette, "Category", config.categories.map { name ->
                    SheetItem(name) { app.draft.update { it.copy(category = name) } }
                })
            },
        ))
    }

    private fun editNames(
        title: String, names: List<String>, store: (GlanceConfig, List<String>) -> GlanceConfig,
    ): Unit = sheet.showMenu(palette, "$title, exactly as named in Cashew", names.map { name ->
        SheetItem(name) {
            sheet.showInput(palette, "Rename $name", name, save = { text ->
                edit { store(it, names.map { old -> if (old == name && text.isNotEmpty()) text else old }.distinct()) }
            }, extra = listOf(SheetItem("Remove", destructive = true) {
                sheet.close(animate = true)
                edit { store(it, names - name) }
            }))
        }
    } + SheetItem("Add new") {
        sheet.showInput(palette, "New name", "", save = { text ->
            if (text.isNotEmpty()) edit { store(it, (names + text).distinct().take(GlanceConfig.MAX_NAMES)) }
        }, extra = emptyList())
    })

    private fun editPresets(): Unit = sheet.showMenu(palette, "Presets", app.config.current.presets.map { preset ->
        SheetItem(listOfNotNull(preset.name, preset.category, preset.amount.ifEmpty { null }).joinToString("  ·  ")) {
            editPreset(preset)
        }
    } + SheetItem("Add new") {
        sheet.showInput(palette, "New preset", "", save = { name ->
            if (name.isNotEmpty() && app.config.current.presets.none { it.name == name }) {
                val preset = Preset(name, null)
                edit { it.copy(presets = (it.presets + preset).take(GlanceConfig.MAX_NAMES)) }
                editPreset(preset)
            }
        }, extra = emptyList())
    })

    private fun editPreset(preset: Preset) {
        fun change(next: Preset) = edit { c -> c.copy(presets = c.presets.map { if (it.name == preset.name) next else it }) }
        sheet.showMenu(palette, preset.name, listOf(
            SheetItem("Category: ${preset.category ?: "none"}") {
                sheet.showMenu(palette, "Category for ${preset.name}", app.config.current.categories.map { name ->
                    SheetItem(name) { change(preset.copy(category = name)) }
                })
            },
            SheetItem("Amount: ${preset.amount.ifEmpty { "ask each time" }}") {
                sheet.showInput(palette, "Amount, or empty to ask each time", preset.amount, save = { text ->
                    if (Amount.parse(text) == null) toast("Use a plain number, like 30 or 30.50")
                    else change(preset.copy(amount = text))
                }, extra = emptyList())
            },
            SheetItem("Remove", destructive = true) { edit { c -> c.copy(presets = c.presets.filter { it.name != preset.name }) } },
        ))
    }

    private fun chooseSubmission(): Unit = sheet.showMenu(
        palette, "Instant add skips Cashew's form. A name that doesn't match may be filed wrongly.", listOf(
            SheetItem("Open Cashew's form") { edit { it.copy(cashewInstant = false) } },
            SheetItem("Add instantly") { edit { it.copy(cashewInstant = true) } },
        ),
    )

    override fun openApps() = workspace.openDrawer(search = false)

    override fun openSettings() = workspace.openSettings()

    override fun enableCalendar() {
        edit { it.copy(calendarEnabled = true) }
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), REQUEST_CALENDAR)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        if (grantResults.isEmpty()) return
        val granted = grantResults[0] == PackageManager.PERMISSION_GRANTED
        when (requestCode) {
            REQUEST_CALENDAR -> if (granted) render() else {
                edit { it.copy(calendarEnabled = false) }
                explainRefusal(permissions[0], "Calendar access is off for Glance")
            }
            REQUEST_BLUETOOTH -> if (granted) edit { it.copy(bluetoothBatteries = true) }
            else explainRefusal(permissions[0], "Access to nearby devices is off for Glance")
            REQUEST_LOCAL_NETWORK -> if (granted) findDevices()
            else explainRefusal(permissions[0], "Access to nearby devices is off for Glance")
        }
    }

    private fun explainRefusal(permission: String, title: String) {
        if (shouldShowRequestPermissionRationale(permission)) return
        sheet.showMenu(palette, title, listOf(
            SheetItem("Open permission settings") { openOwnAppInfo() },
            SheetItem("Not now") {},
        ))
    }

    override fun manageBatteryDevices() {
        val shown = app.config.current.bluetoothBatteries && app.bluetooth.isPermitted
        sheet.showMenu(palette, "Battery devices", listOf(
            SheetItem(if (shown) "Hide Bluetooth devices" else "Show Bluetooth devices") {
                if (shown) edit { it.copy(bluetoothBatteries = false) } else showBluetoothBatteries()
            },
        ) + app.devices.devices.map { device ->
            SheetItem("Remove ${device.label}", destructive = true) { confirmDeviceRemoval(device.id, device.label) }
        } + SheetItem("Add a device") { addDevice() })
    }

    private fun confirmDeviceRemoval(id: Int, label: String) = sheet.showMenu(palette, "Remove $label?", listOf(
        SheetItem("Remove", destructive = true) { app.devices.remove(id) },
        SheetItem("Cancel") {},
    ))

    private fun showBluetoothBatteries() {
        if (app.bluetooth.isPermitted) edit { it.copy(bluetoothBatteries = true) }
        else requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), REQUEST_BLUETOOTH)
    }

    private fun addDevice() {
        if (app.devices.isPermitted) findDevices()
        else requestPermissions(arrayOf(Manifest.permission.ACCESS_LOCAL_NETWORK), REQUEST_LOCAL_NETWORK)
    }

    private fun findDevices() {
        toast("Looking for devices on this network")
        app.devices.search { names ->
            if (!started) return@search
            sheet.showMenu(palette, if (names.isEmpty()) "No device found" else "Which one?", names.map { name ->
                SheetItem(name) { askForCode(name, null) }
            } + SheetItem("Enter an address") { askForAddress() } + SheetItem("Cancel") {})
        }
    }

    private fun askForAddress() = sheet.showInput(palette, "Address of the device", "", save = { text ->
        val address = RemoteAddress.parse(text)
        if (address != null) askForCode(null, address) else if (text.isNotEmpty()) toast("That isn't an address")
    }, extra = emptyList(), saveLabel = "Next")

    private fun askForCode(service: String?, address: RemoteAddress?) =
        sheet.showInput(palette, "Code of the device", "", save = { text ->
            val code = BatteryLink.cleanCode(text)
            if (code != null) app.devices.pair(service, address, code) { toast(messageFor(it)) }
            else if (text.isNotEmpty()) toast("The code has ${BatteryLink.CODE_LENGTH} letters and digits")
        }, extra = emptyList(), saveLabel = "Add")

    private fun messageFor(result: PairResult) = when (result) {
        PairResult.PAIRED -> "Added"
        PairResult.UNREACHABLE -> "The device didn't answer"
        PairResult.REFUSED -> "The code wasn't accepted"
        PairResult.NO_BATTERY -> "That device has no battery"
        PairResult.NOT_STORED -> "The code couldn't be stored safely, so it wasn't kept"
    }

    private fun usesWellbeing() = !app.config.current.screenTimeInGlance && app.wellbeing.intent() != null

    override fun openWellbeing() {
        val intent = app.wellbeing.intent() ?: return toast("Digital Wellbeing isn't available")
        open(intent, "Digital Wellbeing couldn't be opened")
    }

    override fun chooseScreenTimeSource() {
        if (app.wellbeing.intent() == null) return enableScreenTime()
        sheet.showMenu(palette, "Screen time. Measuring needs usage access", listOf(
            SheetItem("From Digital Wellbeing") { connectWellbeing() },
            SheetItem("Measured by Glance") {
                app.wellbeing.disconnect()
                edit { it.copy(screenTimeInGlance = true) }
                if (app.screenTime.isPermitted) refreshDashboard() else enableScreenTime()
            },
        ))
    }

    private fun connectWellbeing() {
        edit { it.copy(screenTimeInGlance = false) }
        if (!app.wellbeing.hasWidget) return openWellbeing()
        val question = app.wellbeing.connect() ?: return refreshDashboard()
        try {
            startActivityForResult(question, REQUEST_WIDGET)
        } catch (_: ActivityNotFoundException) {
            app.wellbeing.finishConnecting()
            toast("This phone can't add the Digital Wellbeing widget")
        }
    }

    private fun enableScreenTime() = sheet.showMenu(
        palette, "Android asks you to allow usage access for Glance", listOf(
            SheetItem("Open usage access") {
                try {
                    startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", packageName, null)))
                } catch (_: ActivityNotFoundException) {
                    open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS), "Usage access isn't available on this phone")
                }
            },
            SheetItem("Not now") {},
        ),
    )

    override fun chooseCity() = sheet.showInput(
        palette, "City for the weather", app.config.current.city?.name.orEmpty(), save = { name ->
            if (name.isNotEmpty()) app.online.searchCities(name) { cities ->
                when {
                    cities == null -> toast("City search needs an Internet connection")
                    cities.isEmpty() -> toast("No city called $name")
                    else -> sheet.showMenu(palette, "Which one?", cities.map { city ->
                        SheetItem("${city.name}, ${city.region}") { edit { it.copy(city = city) } }
                    })
                }
            }
        }, extra = emptyList(), saveLabel = "Search",
    )

    override fun setUpGitHub() = sheet.showMenu(palette, "GitHub", listOf(
        SheetItem("User: ${app.config.current.githubUser.ifEmpty { "none" }}") {
            sheet.showInput(palette, "GitHub user name", app.config.current.githubUser, save = { name ->
                if (name.isEmpty() || GitHub.isUser(name)) edit { it.copy(githubUser = name) } else toast("That isn't a GitHub user name")
            }, extra = emptyList())
        },
        SheetItem("Token for the contribution map") {
            sheet.showInput(palette, "Token without any permissions, kept encrypted here", "", save = { token ->
                app.online.saveToken(token.ifEmpty { null }) { saved ->
                    val user = app.config.current.githubUser
                    if (!saved) toast("The token couldn't be stored safely, so it wasn't kept")
                    else if (user.isNotEmpty()) app.online.github.refresh(user, force = true)
                }
            }, extra = emptyList(), saveLabel = "Save, or remove if empty")
        },
        SheetItem("Close") {},
    ))

    override fun openWeatherSource() = openWeb("https://open-meteo.com/")

    override fun openGitHub() = openWeb("https://github.com/${app.config.current.githubUser}")

    override fun toggleSection(section: Section) = edit {
        it.copy(collapsedSections = if (section in it.collapsedSections) it.collapsedSections - section else it.collapsedSections + section)
    }

    override fun showSectionMenu(section: Section) {
        val sections = app.config.current.sections
        val at = sections.indexOf(section)
        fun move(step: Int) = edit { c ->
            val list = c.sections.toMutableList()
            val from = list.indexOf(section)
            if (from >= 0 && from + step in list.indices) list.add(from + step, list.removeAt(from))
            c.copy(sections = list)
        }
        sheet.showMenu(palette, section.label, listOfNotNull(
            if (at > 0) SheetItem("Move up") { move(-1) } else null,
            if (at < sections.lastIndex) SheetItem("Move down") { move(1) } else null,
            if (section == Section.SCREEN_TIME) SheetItem("Change source") { chooseScreenTimeSource() } else null,
            if (section == Section.BATTERY) SheetItem("Battery devices") { manageBatteryDevices() } else null,
            SheetItem("Hide") { edit { it.copy(sections = it.sections - section) } },
        ))
    }

    override fun chooseSections(): Unit = sheet.showMenu(palette, "Dashboard sections", Section.entries.map { section ->
        val shown = section in app.config.current.sections
        SheetItem("${if (shown) "Hide" else "Show"} ${section.label.lowercase()}") {
            edit { it.copy(sections = if (shown) it.sections - section else it.sections + section) }
            chooseSections()
        }
    })

    private fun openOwnAppInfo() = open(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)),
        "App info isn't available",
    )

    private fun chooseCalendars(): Unit = app.calendar.loadCalendars { calendars ->
        if (calendars.isEmpty()) {
            toast("No synced calendars on this phone")
            return@loadCalendars
        }
        val hidden = app.config.current.hiddenCalendars
        sheet.showMenu(palette, "Calendars", calendars.map { calendar ->
            val shown = calendar.id !in hidden
            SheetItem("${if (shown) "Hide" else "Show"} ${calendar.name}") {
                edit { it.copy(hiddenCalendars = if (shown) it.hiddenCalendars + calendar.id else it.hiddenCalendars - calendar.id) }
                chooseCalendars()
            }
        })
    }

    override fun launchFavourite(key: AppKey, target: Target) = launch(key, target.bounds)

    override fun launchApp(entry: AppEntry, target: Target?) = launch(entry.key, target?.bounds)

    private fun launch(key: AppKey, source: Rect?) {
        AppSet.idOf(key)?.let { return openSet(it) }
        if (key == AppRepository.SETTINGS) {
            drawer.closeKeyboard()
            return workspace.openSettings()
        }
        if (!app.apps.launch(key, source)) return toast("This app isn't available right now")
        if (app.config.current.sets.any { it.asksExpense && key in it.apps }) app.draft.offer(System.currentTimeMillis(), key)
    }

    override fun editFavourite(key: AppKey) {
        val config = app.config.current
        val position = config.favourites.indexOf(key)
        if (position < 0) return
        val items = ArrayList<SheetItem>()
        items += SheetItem("Rename") { rename(key) }
        if (position > 0) items += SheetItem("Move up") { moveFavourite(key, -1) }
        if (position < config.favourites.lastIndex) items += SheetItem("Move down") { moveFavourite(key, 1) }
        items += SheetItem("Replace") { replaceFavourite(key) }
        val set = AppSet.idOf(key)
        items += if (set != null) SheetItem("Edit set") { editSet(set) } else SheetItem("App info") { showInfo(key) }
        items += SheetItem("Remove from Home", destructive = true) { removeFavourite(key) }
        sheet.showMenu(palette, nameOf(key), items)
    }

    override fun showAppMenu(entry: AppEntry) {
        val key = entry.key
        AppSet.idOf(key)?.let { return editSet(it) }
        if (key == AppRepository.SETTINGS) return launch(key, null)
        drawer.closeKeyboard()
        val items = ArrayList<SheetItem>()
        for (shortcut in app.apps.shortcuts(key)) {
            items += SheetItem(shortcut.label) {
                if (!app.apps.launchShortcut(shortcut)) toast("This shortcut isn't available right now")
            }
        }
        items += if (key in app.config.current.favourites) SheetItem("Remove from Home") { removeFavourite(key) }
        else SheetItem("Add to Home") { addFavourite(key, entry.label) }
        items += SheetItem("Rename") { rename(key) }
        items += SheetItem("App info") { showInfo(key) }
        if (app.apps.canUninstall(key)) {
            items += SheetItem("Uninstall", destructive = true) {
                if (!app.apps.requestUninstall(key)) toast("This app can't be uninstalled")
            }
        }
        sheet.showMenu(palette, entry.label, items)
    }

    override fun nameOf(key: AppKey) = app.apps.index?.get(key)?.label ?: app.config.current.aliases[key] ?: key.packageName

    private fun showInfo(key: AppKey) {
        if (!app.apps.showInfo(key, null)) toast("App info isn't available")
    }

    private fun addFavourite(key: AppKey, name: String) {
        if (app.config.current.favourites.size >= GlanceConfig.MAX_FAVOURITES) {
            return toast("Home holds ${GlanceConfig.MAX_FAVOURITES} apps. Remove one first.")
        }
        edit { it.copy(favourites = it.favourites + key) }
        toast("$name added to Home")
    }

    private fun rename(key: AppKey) {
        AppSet.idOf(key)?.let { return renameSet(it) }
        val original = app.apps.index?.get(key)?.systemLabel
        val reset = SheetItem("Use original name") {
            sheet.close(animate = true)
            app.config.update { it.copy(aliases = it.aliases - key) }
        }
        sheet.showInput(palette, "Rename", nameOf(key), save = { name ->
            app.config.update {
                it.copy(aliases = if (name.isEmpty() || name == original) it.aliases - key else it.aliases + (key to name))
            }
        }, extra = if (key in app.config.current.aliases) listOf(reset) else emptyList())
    }

    private fun moveFavourite(key: AppKey, step: Int) = app.config.update { old ->
        val list = old.favourites.toMutableList()
        val from = list.indexOf(key)
        val to = from + step
        if (from >= 0 && to in list.indices) list.add(to, list.removeAt(from))
        old.copy(favourites = list)
    }

    private fun removeFavourite(key: AppKey) = app.config.update { it.copy(favourites = it.favourites - key) }

    private fun replaceFavourite(key: AppKey) {
        drawer.pick("Replace ${nameOf(key)} with") { chosen ->
            app.config.update { old ->
                old.copy(favourites = old.favourites.map {
                    when (it) {
                        key -> chosen.key
                        chosen.key -> key
                        else -> it
                    }
                })
            }
            workspace.closeDrawer(animate = true)
        }
        workspace.openDrawer(search = false)
    }

    override fun chooseDefaultLauncher() {
        val roles = getSystemService(RoleManager::class.java)
        if (roles.isRoleAvailable(RoleManager.ROLE_HOME) && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
            @Suppress("DEPRECATION")
            startActivityForResult(roles.createRequestRoleIntent(RoleManager.ROLE_HOME), 0)
        } else {
            open(Intent(Settings.ACTION_HOME_SETTINGS), "Launcher settings aren't available")
        }
    }

    override fun onHomeDoubleTap() = runGesture(app.config.current.doubleTap)

    private fun runGesture(action: DoubleTapAction) = when (action) {
        DoubleTapAction.SEARCH -> workspace.openDrawer(search = true)
        DoubleTapAction.DRAWER -> workspace.openDrawer(search = false)
        DoubleTapAction.SETTINGS -> workspace.openSettings()
        DoubleTapAction.NONE -> Unit
    }

    override fun onHomeLongPress(x: Float, y: Float) = workspace.openWheel(app.config.current, palette, x, y, held = true)

    override fun openWheel() =
        workspace.openWheel(app.config.current, palette, workspace.width / 2f, workspace.height / 2f, held = false)

    override fun onSwapped(setId: Int?, a: Int, b: Int) = edit { it.withSwapped(setId, a, b) }

    override fun onWheelClosed() = workspace.onWheelClosed()

    override fun runWheelAction(action: WheelAction) {
        when (action) {
            is WheelAction.App -> launch(action.key, null)
            is WheelAction.Shortcut -> {
                if (!app.apps.launchShortcut(action.key, action.id)) toast("This shortcut isn't available right now")
            }
            is WheelAction.OpenSet -> openSet(action.id)
            is WheelAction.System -> runBuiltIn(action.action)
        }
    }

    private fun openSet(id: Int) {
        val set = app.config.current.set(id) ?: return
        drawer.closeKeyboard()
        if (set.apps.isEmpty()) {
            sheet.showMenu(palette, "${set.label} has no apps yet", listOf(
                SheetItem("Add apps") { addToSet(id) },
                SheetItem("Cancel") {},
            ))
        } else {
            workspace.openSet(app.config.current, palette, set)
        }
    }

    private fun openCalculator() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_CALCULATOR)
        if (packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) == null) {
            packageManager.queryIntentActivities(intent, 0).firstOrNull()?.activityInfo?.let { intent.setClassName(it.packageName, it.name) }
        }
        open(intent, "No calculator found")
    }

    private fun runBuiltIn(action: BuiltIn) {
        when (action) {
            BuiltIn.QUICK_NOTE -> quickNote()
            BuiltIn.CREATE_EVENT -> createEvent()
            BuiltIn.ADD_EXPENSE -> openPocket()
            BuiltIn.CALCULATOR -> openCalculator()
            BuiltIn.FLASHLIGHT -> Flashlight(this).toggle { toast("The flashlight isn't available") }
            BuiltIn.FOCUS_TIMER -> open(
                Intent(AlarmClock.ACTION_SET_TIMER)
                    .putExtra(AlarmClock.EXTRA_LENGTH, app.config.current.focusMinutes * 60)
                    .putExtra(AlarmClock.EXTRA_MESSAGE, "Focus")
                    .putExtra(AlarmClock.EXTRA_SKIP_UI, false),
                "No timer app found",
            )
            BuiltIn.NOTES_APP -> openNotesApp()
            BuiltIn.CAMERA -> open(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), "No camera app found")
            BuiltIn.SEARCH -> workspace.openDrawer(search = true)
            BuiltIn.ALARMS -> openAlarms()
            BuiltIn.DASHBOARD -> openDashboard()
            BuiltIn.SETTINGS -> openSettings()
        }
    }

    private fun notesPackage(): String = app.config.current.notesApp?.packageName ?: GOOGLE_KEEP

    private fun notesEntry(): AppEntry? = app.apps.index?.entries?.firstOrNull {
        val chosen = app.config.current.notesApp
        if (chosen != null) it.key == chosen else it.key.packageName == GOOGLE_KEEP
    }

    private fun openNotesApp() {
        val entry = notesEntry()
        if (entry != null) launch(entry.key, null)
        else sheet.showMenu(palette, "Google Keep isn't installed", listOf(
            SheetItem("Choose a notes app") { chooseNotesApp() },
            SheetItem("Cancel") {},
        ))
    }

    private fun chooseNotesApp() = pickApp("Notes app") { entry -> edit { it.copy(notesApp = entry.key) } }

    override fun quickNote() {
        sheet.showInput(
            palette, "Quick note", "", save = { if (it.isNotEmpty()) pinNote(it) }, extra = listOf(
                SheetItem("Send to ${notesEntry()?.label ?: "an app"}") {
                    val text = sheet.inputText
                    sheet.close(animate = true)
                    if (text.isNotEmpty()) shareNote(text)
                },
            ),
            saveLabel = "Pin to dashboard",
        )
    }

    private fun pinNote(text: String) {
        toast(if (app.notes.add(text)) "Pinned to your dashboard" else "The dashboard holds ${Notes.MAX} notes. Delete one first.")
    }

    override fun showNote(note: Note) = sheet.showMenu(palette, note.text, listOf(
        SheetItem("Edit") {
            sheet.showInput(palette, "Edit note", note.text, save = { if (it.isNotEmpty()) app.notes.edit(note.id, it) }, extra = emptyList())
        },
        SheetItem("Send to ${notesEntry()?.label ?: "an app"}") { shareNote(note.text) },
        SheetItem("Copy") {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Note", note.text))
            if (Build.VERSION.SDK_INT < 33) toast("Copied")
        },
        SheetItem("Delete", destructive = true) { app.notes.delete(note.id) },
    ))

    private fun shareNote(text: String) {
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        if (notesEntry() != null) {
            try {
                startActivity(Intent(share).setPackage(notesPackage()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
            }
        }
        open(Intent.createChooser(share, "Send note to"), "No app accepts notes")
    }

    private fun pickApp(prompt: String, onPick: (AppEntry) -> Unit) {
        val fromSettings = workspace.isSettingsOpen
        val openPage = page
        if (fromSettings) workspace.closeSettings()
        drawer.pick(prompt) { entry ->
            onPick(entry)
            workspace.closeDrawer(animate = true)
            if (fromSettings) {
                workspace.openSettings()
                showPage(openPage)
            }
        }
        workspace.openDrawer(search = false)
    }

    override fun editWheel(index: Int) {
        val config = app.config.current
        val set = (config.wheel.getOrNull(index) as? WheelAction.OpenSet)?.let { config.set(it.id) }
        if (set != null) editSet(set.id, SheetItem("Change or remove from wheel") { chooseWheelAction(index) })
        else chooseWheelAction(index)
    }

    private fun chooseWheelAction(slot: Int) {
        fun set(action: WheelAction) = edit { it.withWheelAction(slot, action) }
        val config = app.config.current
        val old = config.wheel.getOrNull(slot)
        val title = old?.let(config::labelOf) ?: "New action"
        sheet.showMenu(palette, title, listOfNotNull(
            SheetItem("Set of apps") {
                val create = { newSet { id -> set(WheelAction.OpenSet(id)) } }
                if (config.sets.isEmpty()) create()
                else sheet.showMenu(palette, "Which set?", config.sets.map { SheetItem(it.label) { set(WheelAction.OpenSet(it.id)) } } +
                    SheetItem("New set") { create() })
            },
            SheetItem("Built-in action") {
                sheet.showMenu(palette, title, BuiltIn.entries.map {
                    SheetItem(it.label, glyph = Glyphs.of(it)) { set(WheelAction.System(it)) }
                })
            },
            SheetItem("App") { pickApp("App for the wheel") { set(WheelAction.App(it.key, it.label)) } },
            SheetItem("App shortcut") {
                pickApp("Whose shortcut?") { entry ->
                    val shortcuts = app.apps.shortcuts(entry.key)
                    if (shortcuts.isEmpty()) toast("${entry.label} offers no shortcuts to Glance")
                    else sheet.showMenu(palette, entry.label, shortcuts.map { shortcut ->
                        SheetItem(shortcut.label) { set(WheelAction.Shortcut(entry.key, shortcut.id, shortcut.label)) }
                    })
                }
            },
            if (old != null && config.wheel.size > 1) SheetItem("Move clockwise") {
                edit { it.withSwapped(null, slot, (slot + 1) % it.wheel.size) }
            } else null,
            if (old != null && config.wheel.size > 2) SheetItem("Move anticlockwise") {
                edit { it.withSwapped(null, slot, (slot + it.wheel.size - 1) % it.wheel.size) }
            } else null,
            if (old != null && config.wheel.size < WheelAction.MAX) SheetItem("Add another action") { chooseWheelAction(config.wheel.size) } else null,
            if (old != null) SheetItem("Remove from wheel", destructive = true) {
                edit { c -> c.copy(wheel = c.wheel.filterIndexed { i, _ -> i != slot }) }
            } else null,
        ))
    }

    private fun newSet(onCreated: (Int) -> Unit) {
        if (app.config.current.sets.size >= AppSet.MAX_SETS) return toast("Glance holds ${AppSet.MAX_SETS} sets. Delete one first.")
        sheet.showInput(palette, "Name, such as Payments", "", save = { name ->
            if (name.isNotEmpty()) {
                edit { it.withNewSet(name) }
                val id = app.config.current.sets.lastOrNull()?.id ?: return@showInput
                onCreated(id)
                addToSet(id)
            }
        }, extra = emptyList(), saveLabel = "Choose apps")
    }

    private fun changeSet(id: Int, change: (AppSet) -> AppSet) = edit { it.changeSet(id, change) }

    private fun addToSet(id: Int) {
        if (workspace.isSettingsOpen) workspace.closeSettings()
        askForSetApps(id)
        drawer.clearQuery()
        workspace.openDrawer(search = false)
    }

    private fun askForSetApps(id: Int) {
        val set = app.config.current.set(id) ?: return
        val prompt = if (set.apps.isEmpty()) "Tap apps for ${set.label}" else "${set.label}: ${set.apps.size} chosen"
        drawer.pick(prompt) { entry ->
            val chosen = entry.key in set.apps
            if (!chosen && set.apps.size >= AppSet.MAX_APPS) {
                toast("A set holds ${AppSet.MAX_APPS} apps. Remove one first.")
                return@pick
            }
            changeSet(id) { it.copy(apps = if (chosen) it.apps - entry.key else it.apps + entry.key) }
            setToast?.cancel()
            setToast = Toast.makeText(this, "${entry.label} ${if (chosen) "removed" else "added"}", Toast.LENGTH_SHORT).also { it.show() }
            drawer.clearQuery()
            askForSetApps(id)
        }
    }

    private fun editSet(id: Int, extra: SheetItem? = null) {
        val config = app.config.current
        val set = config.set(id) ?: return
        drawer.closeKeyboard()
        sheet.showMenu(palette, set.label, listOfNotNull(
            SheetItem("Apps: ${set.apps.size}") { if (set.apps.isEmpty()) addToSet(id) else editSetApps(id) },
            if (set.apps.size > 1) SheetItem("Arrange apps") {
                app.config.current.let { now -> now.set(id)?.let { workspace.arrangeWheel(now, palette, it) } }
            } else null,
            if (set.key in config.favourites) SheetItem("Remove from Home") { removeFavourite(set.key) }
            else SheetItem("Add to Home") { addFavourite(set.key, set.label) },
            SheetItem("Offer to add an expense after: ${if (set.asksExpense) "On" else "Off"}") {
                changeSet(id) { it.copy(asksExpense = !it.asksExpense) }
                editSet(id, extra)
            },
            SheetItem("Icon: ${SetIcon.of(set.icon)?.label ?: set.icon.ifEmpty { "First letter" }}") { chooseSetIcon(id) },
            SheetItem("Rename") { renameSet(id) },
            extra,
            SheetItem("Delete set", destructive = true) { edit { it.withoutSet(id) } },
        ))
    }

    private fun chooseSetIcon(id: Int) {
        val set = app.config.current.set(id) ?: return
        sheet.showMenu(palette, "Icon for ${set.label}", SetIcon.entries.map { icon ->
            SheetItem(icon.label, glyph = Glyphs.of(icon)) { changeSet(id) { it.copy(icon = icon.name) } }
        } + SheetItem("Emoji") {
            val old = set.icon.takeIf { SetIcon.of(it) == null }.orEmpty()
            sheet.showInput(palette, "One emoji for ${set.label}", old, save = { text ->
                val symbol = SetIcon.symbol(text)
                if (symbol.isNotEmpty()) changeSet(id) { it.copy(icon = symbol) }
            }, extra = emptyList())
        } + SheetItem("First letter") { changeSet(id) { it.copy(icon = "") } })
    }

    private fun renameSet(id: Int) {
        val set = app.config.current.set(id) ?: return
        sheet.showInput(palette, "Rename", set.label, save = { name ->
            if (name.isNotEmpty()) changeSet(id) { it.copy(label = name.take(AppSet.MAX_NAME)) }
        }, extra = emptyList())
    }

    private fun editSetApps(id: Int) {
        val set = app.config.current.set(id) ?: return
        sheet.showMenu(palette, "Apps in ${set.label}", set.apps.map { key -> SheetItem(nameOf(key)) { editSetApp(set, key) } } +
            SheetItem("Add apps") { addToSet(id) })
    }

    override fun editSetApp(set: AppSet, key: AppKey) {
        val at = set.apps.indexOf(key)
        fun move(step: Int) = changeSet(set.id) { old ->
            val list = old.apps.toMutableList()
            val from = list.indexOf(key)
            if (from >= 0 && from + step in list.indices) list.add(from + step, list.removeAt(from))
            old.copy(apps = list)
        }
        sheet.showMenu(palette, "${nameOf(key)} in ${set.label}", listOfNotNull(
            if (at > 0) SheetItem("Move up") { move(-1) } else null,
            if (at < set.apps.lastIndex) SheetItem("Move down") { move(1) } else null,
            SheetItem("Remove from set", destructive = true) { changeSet(set.id) { it.copy(apps = it.apps - key) } },
        ))
    }

    private fun settingsList(): List<Setting> = listOf(
        settingsPage("Appearance", ::appearanceSettings),
        settingsPage("Home", ::homeSettings),
        settingsPage("App drawer", ::drawerSettings),
        settingsPage("Gestures", ::gestureSettings),
        settingsPage("Action wheel", ::wheelSettings),
        settingsPage("Sets of apps", ::setSettings),
        settingsPage("Dashboard", ::dashboardSettings),
        settingsPage("Calendar", ::calendarSettings),
        settingsPage("Pocket", ::pocketSettings),
        settingsPage("System", ::systemSettings),
        settingsPage("About") { aboutSettings() },
    )

    private fun settingsPage(title: String, content: (GlanceConfig) -> List<Setting>) = Setting.Choice(title, "") {
        showPage(Page(title, null) { content(app.config.current) })
    }

    private fun appearanceSettings(config: GlanceConfig): List<Setting> = listOf(
        Setting.Choice("Theme", if (config.theme == ThemeMode.DARK) "Dark" else "Light") {
            edit { it.copy(theme = if (it.theme == ThemeMode.DARK) ThemeMode.LIGHT else ThemeMode.DARK, textColor = null) }
        },
        Setting.Choice("Background", if (config.wallpaper) "Wallpaper" else "Solid") { edit { it.copy(wallpaper = !it.wallpaper) } },
        Setting.Choice("Accent", accentName(config.accent)) { chooseAccent() },
        Setting.Choice("Text colour", config.textColor?.let { "#%06X".format(it and 0xFFFFFF) } ?: "Theme") { chooseTextColor() },
        toggle("High contrast", config.highContrast) { it.copy(highContrast = !it.highContrast) },
        Setting.Choice("Typeface", if (config.systemFont) "System" else "Hanken Grotesk") {
            edit { it.copy(systemFont = !it.systemFont) }
        },
        toggle("Status bar", config.showStatusBar) { it.copy(showStatusBar = !it.showStatusBar) },
    )

    private fun homeSettings(config: GlanceConfig): List<Setting> = listOf(
        Setting.Choice("Customize with preview", "") {
            workspace.closeSettings()
            workspace.openCustomize()
        },
        toggle("Clock", config.showClock) { it.copy(showClock = !it.showClock) },
        toggle("Date", config.showDate) { it.copy(showDate = !it.showDate) },
        toggle("Battery", config.showBattery) { it.copy(showBattery = !it.showBattery) },
    )

    private fun drawerSettings(config: GlanceConfig): List<Setting> = listOf(
        Setting.Stepper("Text size", "${config.drawerTextSp}") { step ->
            edit { it.copy(drawerTextSp = (it.drawerTextSp + step * 2).coerceIn(GlanceConfig.DRAWER_TEXT_RANGE)) }
        },
        Setting.Choice("Alignment", config.drawerAlign.title()) {
            edit { it.copy(drawerAlign = it.drawerAlign.next()) }
        },
        toggle("Open a single result", config.autoLaunchSingleResult) {
            it.copy(autoLaunchSingleResult = !it.autoLaunchSingleResult)
        },
        toggle("Letter strip", config.fastScroller) { it.copy(fastScroller = !it.fastScroller) },
    )

    private fun gestureSettings(config: GlanceConfig): List<Setting> = listOf(
        Setting.Choice("Double tap", config.doubleTap.title()) { edit { it.copy(doubleTap = it.doubleTap.next()) } },
        Setting.Choice("Swipe down", config.swipeDown.title()) { edit { it.copy(swipeDown = it.swipeDown.next()) } },
        Setting.Choice("Swipe right opens", if (config.swapPages) "Pocket" else "Dashboard") {
            edit { it.copy(swapPages = !it.swapPages) }
        },
        Setting.Choice("Swipe left opens", if (config.swapPages) "Dashboard" else "Pocket") {
            edit { it.copy(swapPages = !it.swapPages) }
        },
        Setting.Stepper("Animation speed", if (config.motionSpeed == 0) "Off" else "${config.motionSpeed}%") { step ->
            edit { it.copy(motionSpeed = (it.motionSpeed + step * 25).coerceIn(GlanceConfig.MOTION_RANGE)) }
        },
        Setting.Stepper("Hold time (ms)", "${config.longPressMs}") { step ->
            edit { it.copy(longPressMs = (it.longPressMs + step * 50).coerceIn(GlanceConfig.LONG_PRESS_RANGE)) }
        },
        toggle("Haptics", config.haptics) { it.copy(haptics = !it.haptics) },
    )

    private fun wheelSettings(config: GlanceConfig): List<Setting> = listOf(
        Setting.Stepper("Size", "${config.wheelRadiusDp}") { step ->
            edit { it.copy(wheelRadiusDp = (it.wheelRadiusDp + step * 8).coerceIn(GlanceConfig.WHEEL_RADIUS_RANGE)) }
        },
        *(if (config.wheel.size > 1) arrayOf(Setting.Choice("Arrange", "") {
            workspace.arrangeWheel(app.config.current, palette, null)
        }) else emptyArray()),
        *config.wheel.mapIndexed { i, action ->
            Setting.Choice(WHEEL_DIRECTIONS[WheelMath.compass(i, config.wheel.size)], config.labelOf(action)) { editWheel(i) }
        }.toTypedArray(),
        *(if (config.wheel.size < WheelAction.MAX) arrayOf(Setting.Choice("Add action", "") { editWheel(config.wheel.size) }) else emptyArray()),
        Setting.Stepper("Focus minutes", "${config.focusMinutes}") { step ->
            edit { it.copy(focusMinutes = (it.focusMinutes + step * 5).coerceIn(GlanceConfig.FOCUS_RANGE)) }
        },
    )

    private fun setSettings(config: GlanceConfig): List<Setting> = listOf(
        *config.sets.map { set -> Setting.Choice(set.label, "${set.apps.size}") { editSet(set.id) } }.toTypedArray(),
        Setting.Choice("New set", "") { newSet {} },
    )

    private fun dashboardSettings(config: GlanceConfig): List<Setting> = listOf(
        Setting.Choice("Sections", "${config.sections.size}") { chooseSections() },
        Setting.Choice("Screen time", if (usesWellbeing()) "Digital Wellbeing" else "Measured by Glance") { chooseScreenTimeSource() },
        Setting.Choice("Battery devices", "") { manageBatteryDevices() },
        Setting.Choice("Notes app", notesEntry()?.label ?: "Not installed") { chooseNotesApp() },
    )

    private fun calendarSettings(config: GlanceConfig): List<Setting> = listOf(
        Setting.Choice("Calendar events", if (config.calendarEnabled) "On" else "Off") {
            if (config.calendarEnabled) edit { it.copy(calendarEnabled = false) } else enableCalendar()
        },
        toggle("Next event on Home", config.showNextEvent) { it.copy(showNextEvent = !it.showNextEvent) },
        Setting.Choice("Choose calendars", "") {
            if (config.calendarEnabled) chooseCalendars() else enableCalendar()
        },
    )

    private fun pocketSettings(config: GlanceConfig): List<Setting> = listOf(
        Setting.Choice("Submitting", if (config.cashewInstant) "Instant" else "Cashew form") { chooseSubmission() },
        Setting.Choice("Currency", config.currency) {
            sheet.showInput(palette, "Currency code", config.currency, save = { text ->
                if (text.isNotEmpty()) edit { it.copy(currency = text.uppercase().take(5)) }
            }, extra = emptyList())
        },
        Setting.Choice("Categories", "${config.categories.size}") {
            editNames("Categories", app.config.current.categories) { c, names -> c.copy(categories = names) }
        },
        Setting.Choice("Accounts", "${config.accounts.size}") {
            editNames("Accounts", app.config.current.accounts) { c, names -> c.copy(accounts = names) }
        },
        Setting.Choice("Presets", "${config.presets.size}") { editPresets() },
    )

    private fun systemSettings(config: GlanceConfig): List<Setting> = listOf(
        Setting.Choice("Default launcher", "") { chooseDefaultLauncher() },
        Setting.Heading("Permissions"),
        Setting.Choice("Calendar", allowed(checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED)) {
            openOwnAppInfo()
        },
        Setting.Choice("Usage access", allowed(app.screenTime.isPermitted)) { enableScreenTime() },
        Setting.Heading("Diagnostics"),
        toggle("Record on this phone", config.diagnostics) { it.copy(diagnostics = !it.diagnostics) },
        Setting.Choice("Speed, crashes and errors", "") { openDiagnostics() },
        Setting.Heading("Backup"),
        Setting.Choice("Export settings", "") { exportSettings() },
        Setting.Choice("Import settings", "") { importSettings() },
        Setting.Choice("Reset settings", "") { confirmReset() },
    )

    private fun aboutSettings(): List<Setting> = listOf(
        Setting.Choice("Source code", "GitHub") { openWeb(Credits.SOURCE) },
        Setting.Choice("Licences", "") { openLicences() },
        Setting.Choice("Version", BuildConfig.VERSION_NAME, if (BuildConfig.DEBUG) ::showDeveloperMenu else null) {
            openOwnAppInfo()
        },
    )

    private fun openDiagnostics() = Diagnostics.read(this) { log, report ->
        if (!workspace.isSettingsOpen || workspace.isCustomizing) return@read
        pendingReport = report
        showPage(Page("Diagnostics", page) { diagnosticsSettings(log) })
    }

    private fun showPage(next: Page?) {
        page = next
        settings.scrollToTop()
        showSettings()
    }

    private fun leavePage(): Boolean {
        val current = page ?: return false
        showPage(current.parent)
        return true
    }

    private fun openLicences() {
        lateinit var list: Page
        list = Page("Licences", page) {
            buildList {
                for (credit in Credits.all) {
                    add(Setting.Heading(credit.name))
                    add(Setting.Paragraph(credit.notice))
                    credit.file?.let { file -> add(Setting.Choice(credit.licence, "Read") { openLicence(credit, file, list) }) }
                        ?: add(Setting.Choice(credit.licence, "Open") { openWeb(credit.licenceUrl) })
                    add(Setting.Choice("Website", "Open") { openWeb(credit.url) })
                }
            }
        }
        showPage(list)
    }

    private fun openLicence(credit: Credit, file: String, list: Page) = app.io.execute {
        val paragraphs = try {
            Credits.paragraphs(assets.open(file).use { it.readBytes().toString(Charsets.UTF_8) })
        } catch (e: IOException) {
            Diagnostics.problem("licence.read", e)
            null
        }
        runOnUiThread {
            if (page !== list) return@runOnUiThread
            if (paragraphs == null) toast("The licence couldn't be read")
            else showPage(Page("Licence", list) { listOf(Setting.Heading(credit.name)) + paragraphs.map(Setting::Paragraph) })
        }
    }

    private fun openWeb(url: String) = open(Intent(Intent.ACTION_VIEW, Uri.parse(url)), "No browser found")

    private fun diagnosticsSettings(log: DiagnosticLog): List<Setting> = buildList {
        val totals = log.builds().firstOrNull()?.let(log::totals) ?: DayTotals()
        add(Setting.Heading("Last ${DiagnosticLog.KEEP_DAYS} days"))
        for ((kind, found) in log.incidents.groupBy { it.kind }) add(Setting.Info(kind.replaceFirstChar(Char::uppercase), "${found.size}"))
        if (log.incidents.isEmpty()) add(Setting.Info("Crashes and freezes", "None"))
        totals.work[DiagnosticReport.COLD_START]?.let {
            add(Setting.Info("Start", "%.0f ms, worst %.0f".format(it.percentile(50), it.worst)))
        }
        totals.work[DiagnosticReport.RETURN]?.let {
            add(Setting.Info("Return to Home", "%.0f ms, worst %.0f".format(it.percentile(50), it.worst)))
        }
        val measured = totals.frames.filterValues { it.timing.count >= MIN_FRAMES }
        if (measured.isNotEmpty()) add(Setting.Heading("Slow frames"))
        for ((name, frames) in measured.entries.sortedByDescending { DiagnosticReport.slowShare(it.value) }) {
            val share = "%.1f%% of %d".format(DiagnosticReport.slowShare(frames), frames.timing.count)
            add(Setting.Info(name.replaceFirstChar(Char::uppercase), share))
        }
        if (totals.work.isNotEmpty()) add(Setting.Heading("Slowest work, 9 of 10 within"))
        for ((name, timing) in totals.work.entries.filter { !it.key.startsWith("start.") }.sortedByDescending { it.value.percentile(90) }.take(6)) {
            add(Setting.Info(name, "%.0f ms".format(timing.percentile(90))))
        }
        if (totals.problems.isNotEmpty()) add(Setting.Heading("Handled errors"))
        for ((name, count) in totals.problems.entries.sortedByDescending { it.value }.take(10)) add(Setting.Info(name, "$count"))
        add(Setting.Heading("Full report"))
        add(Setting.Choice("Save as a file", "") {
            openForResult(
                Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("text/plain")
                    .putExtra(Intent.EXTRA_TITLE, "glance-diagnostics.txt"), REQUEST_REPORT,
            )
        })
        add(Setting.Choice("Share", "") {
            val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, pendingReport.take(MAX_SHARED_REPORT))
            open(Intent.createChooser(share, "Share report"), "No app accepts text")
        })
        add(Setting.Choice("Clear", "") {
            sheet.showMenu(palette, "Delete all measurements and crash records?", listOf(
                SheetItem("Delete", destructive = true) { Diagnostics.clear(::openDiagnostics) },
                SheetItem("Cancel") {},
            ))
        })
    }

    private fun allowed(granted: Boolean) = if (granted) "Allowed" else "Not allowed"

    private fun showDeveloperMenu(): Unit = sheet.showMenu(palette, "Developer", Inspector.toggles.map { toggle ->
        SheetItem("${if (toggle.on) "Hide" else "Show"} ${toggle.label}") {
            toggle.on = !toggle.on
            Inspector.changed()
            for (surface in listOf(home, dashboard, pocket, drawer, settings)) surface.invalidate()
        }
    } + listOf(
        SheetItem("Add 500 test apps until an app changes") { app.apps.padForTesting(500) },
        SheetItem("Clear caches") { app.apps.clearCache() },
        SheetItem("Freeze for 15 seconds") { Thread.sleep(15_000) },
        SheetItem("Crash now") { throw IllegalStateException("Test crash") },
    ))

    private fun customizeSettings(config: GlanceConfig): List<Setting> = buildList {
        add(Setting.Stepper("Text size", "${config.homeTextSp}") { step ->
            edit { it.copy(homeTextSp = (it.homeTextSp + step * 2).coerceIn(GlanceConfig.HOME_TEXT_RANGE)) }
        })
        add(Setting.Stepper("Weight", "${config.homeWeight}") { step ->
            edit { it.copy(homeWeight = (it.homeWeight + step * 100).coerceIn(GlanceConfig.WEIGHT_RANGE)) }
        })
        add(Setting.Stepper("Spacing", "${config.homeSpacingDp}") { step ->
            edit { it.copy(homeSpacingDp = (it.homeSpacingDp + step * 4).coerceIn(GlanceConfig.SPACING_RANGE)) }
        })
        add(Setting.Choice("Alignment", config.homeAlign.title()) { edit { it.copy(homeAlign = it.homeAlign.next()) } })
        add(Setting.Choice("Position", config.homePosition.title()) {
            edit { it.copy(homePosition = it.homePosition.next()) }
        })
        add(Setting.Choice("Background", if (config.wallpaper) "Wallpaper" else "Solid") {
            edit { it.copy(wallpaper = !it.wallpaper) }
        })
        if (config.wallpaper) {
            add(Setting.Stepper("Dimming %", "${config.wallpaperDim}") { step ->
                edit { it.copy(wallpaperDim = (it.wallpaperDim + step * 10).coerceIn(GlanceConfig.DIM_RANGE)) }
            })
            add(Setting.Choice("Change wallpaper", "") {
                open(Intent(Intent.ACTION_SET_WALLPAPER), "No wallpaper app found")
            })
        }
        add(Setting.Choice("All settings", "") {
            workspace.closeSettings()
            workspace.openSettings()
        })
    }

    private fun edit(change: (GlanceConfig) -> GlanceConfig) = app.config.update(change)

    private fun toggle(label: String, on: Boolean, change: (GlanceConfig) -> GlanceConfig) =
        Setting.Choice(label, if (on) "On" else "Off") { edit(change) }

    private fun Enum<*>.title() = name.lowercase().replaceFirstChar(Char::uppercase)
    private inline fun <reified T : Enum<T>> T.next(): T = enumValues<T>().let { it[(ordinal + 1) % it.size] }

    private fun accentName(color: Int) =
        ACCENTS.firstOrNull { it.second == color }?.first ?: "#%06X".format(color and 0xFFFFFF)

    private fun chooseAccent() = sheet.showMenu(palette, "Accent", ACCENTS.map { (name, color) ->
        SheetItem(name) { edit { it.copy(accent = color) } }
    } + SheetItem("Custom") {
        sheet.showInput(palette, "Accent as RRGGBB", "%06X".format(app.config.current.accent and 0xFFFFFF), { text ->
            val color = text.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)
            if (color == null) toast("Use six digits, like DFFF00") else edit { it.copy(accent = color or OPAQUE) }
        }, emptyList())
    })

    private fun chooseTextColor() = sheet.showMenu(palette, "Text colour", listOf(
        SheetItem("Theme") { edit { it.copy(textColor = null) } },
        SheetItem("Custom") {
            sheet.showInput(palette, "Text colour as RRGGBB", "%06X".format(palette.primary and 0xFFFFFF), { text ->
                val color = text.removePrefix("#").takeIf { it.length == 6 }?.toIntOrNull(16)?.or(OPAQUE)
                if (color == null) toast("Use six digits, like F2F2F2")
                else if (Palette.contrast(color, palette.background) < MIN_CONTRAST) toast("That would be too hard to read here")
                else edit { it.copy(textColor = color) }
            }, emptyList())
        },
    ))

    private fun exportSettings() = openForResult(
        Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, "glance-settings.json"), REQUEST_EXPORT,
    )

    private fun importSettings() = openForResult(
        Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), REQUEST_IMPORT,
    )

    @Suppress("DEPRECATION")
    private fun openForResult(intent: Intent, request: Int) = try {
        startActivityForResult(intent, request)
    } catch (_: ActivityNotFoundException) {
        toast("No file picker found")
    }

    @Deprecated("Deprecated in the framework without a non-AndroidX replacement")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQUEST_WIDGET) {
            app.wellbeing.finishConnecting()
            refreshDashboard()
            return
        }
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        if (requestCode == REQUEST_REPORT) writeFile(uri, pendingReport, "Report saved")
        else if (requestCode == REQUEST_EXPORT) writeFile(uri, app.config.current.toJson(), "Settings exported") else if (requestCode == REQUEST_IMPORT) readImport(uri)
    }

    private fun writeFile(uri: Uri, text: String, done: String) {
        app.io.execute {
            val saved = try {
                contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } != null
            } catch (e: Exception) {
                Log.w("Glance", "Export failed", e)
                Diagnostics.problem("file.write", e)
                false
            }
            runOnUiThread { toast(if (saved) done else "Couldn't write that file") }
        }
    }

    private fun readImport(uri: Uri) = app.io.execute {
        val imported = try {
            contentResolver.openInputStream(uri)?.use { it.readNBytesCompat(MAX_IMPORT_BYTES) }
                ?.let { GlanceConfig.fromJson(String(it)) }
        } catch (e: Exception) {
            Log.w("Glance", "Import failed", e)
            Diagnostics.problem("settings.import", e)
            null
        }
        runOnUiThread {
            if (imported == null) {
                toast("That file isn't a Glance settings file")
            } else {
                sheet.showMenu(palette, "Replace all current settings, including Home apps?", listOf(
                    SheetItem("Replace", destructive = true) {
                        app.config.update { imported }
                        toast("Settings imported")
                    },
                    SheetItem("Cancel") {},
                ))
            }
        }
    }

    private fun InputStream.readNBytesCompat(limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (out.size() < limit) {
            val count = read(buffer, 0, minOf(buffer.size, limit - out.size()))
            if (count < 0) break
            out.write(buffer, 0, count)
        }
        return out.toByteArray()
    }

    private fun confirmReset() = sheet.showMenu(
        palette, "Reset appearance and behaviour? Home apps and names are kept.",
        listOf(
            SheetItem("Reset settings", destructive = true) {
                app.config.update { GlanceConfig(favourites = it.favourites, aliases = it.aliases) }
            },
            SheetItem("Cancel") {},
        ),
    )

    private fun open(intent: Intent, failure: String) {
        try {
            startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {
            toast(failure)
        } catch (_: SecurityException) {
            toast(failure)
        }
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private companion object {
        const val REQUEST_EXPORT = 1

        const val MIN_CONTRAST = 4.5
        const val REQUEST_IMPORT = 2
        const val REQUEST_CALENDAR = 3
        const val REQUEST_REPORT = 4
        const val REQUEST_WIDGET = 5
        const val REQUEST_BLUETOOTH = 6
        const val REQUEST_LOCAL_NETWORK = 7
        const val MIN_FRAMES = 30

        const val MAX_SHARED_REPORT = 100_000
        const val GOOGLE_KEEP = "com.google.android.keep"
        val WHEEL_DIRECTIONS = listOf("Up", "Up right", "Right", "Down right", "Down", "Down left", "Left", "Up left")
        const val GOOGLE_CALENDAR = "com.google.android.calendar"
        const val MAX_TITLE = 120
        const val MAX_IMPORT_BYTES = 1 shl 20
        const val OPAQUE = 0xFF000000.toInt()
        val ACCENTS = listOf(
            "Lime" to GlanceConfig.DEFAULT_ACCENT,
            "Red" to 0xFFFF5A4F.toInt(),
            "Amber" to 0xFFFFB300.toInt(),
            "Sky" to 0xFF7CC4FF.toInt(),
            "White" to 0xFFF2F2F2.toInt(),
        )
    }
}
