package com.manjul.glance.core.storage

import com.manjul.glance.feature.actionwheel.WheelAction
import com.manjul.glance.feature.dashboard.Section
import com.manjul.glance.feature.pocket.Amount
import com.manjul.glance.feature.pocket.Preset
import com.manjul.glance.feature.sets.AppSet
import com.manjul.glance.feature.sets.SetIcon
import com.manjul.glance.integration.github.GitHub
import com.manjul.glance.integration.launcher.AppKey
import com.manjul.glance.integration.weather.City
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

enum class Align { LEFT, CENTER, RIGHT }
enum class ThemeMode { DARK, LIGHT }
enum class VerticalPosition { TOP, MIDDLE, BOTTOM }
/** What a double tap or a swipe down on Home does. */
enum class DoubleTapAction { SEARCH, DRAWER, SETTINGS, NONE }

/** Everything the user has chosen. Immutable; replaced as a whole and stored as versioned JSON. */
data class GlanceConfig(
    /** Apps, and sets by their [AppSet.key]. */
    val favourites: List<AppKey> = emptyList(),
    val sets: List<AppSet> = emptyList(),
    val aliases: Map<AppKey, String> = emptyMap(),
    val theme: ThemeMode = ThemeMode.DARK,
    val accent: Int = DEFAULT_ACCENT,
    val systemFont: Boolean = false,
    val homeAlign: Align = Align.LEFT,
    val drawerAlign: Align = Align.LEFT,
    val homeTextSp: Int = 30,
    val homeWeight: Int = 500,
    val homeSpacingDp: Int = 14,
    val homePosition: VerticalPosition = VerticalPosition.BOTTOM,
    val wallpaper: Boolean = true,
    val wallpaperDim: Int = 40,
    val fastScroller: Boolean = false,
    val doubleTap: DoubleTapAction = DoubleTapAction.SEARCH,
    val longPressMs: Int = 400,
    val drawerTextSp: Int = 26,
    val showClock: Boolean = true,
    val showDate: Boolean = true,
    val showBattery: Boolean = false,
    val showStatusBar: Boolean = true,
    val autoLaunchSingleResult: Boolean = false,
    val haptics: Boolean = true,
    val calendarEnabled: Boolean = false,
    val showNextEvent: Boolean = true,
    val hiddenCalendars: Set<Long> = emptySet(),
    val currency: String = "NPR",
    val categories: List<String> = DEFAULT_CATEGORIES,
    val accounts: List<String> = DEFAULT_ACCOUNTS,
    val presets: List<Preset> = DEFAULT_PRESETS,
    val cashewInstant: Boolean = false,
    val trustedCashewSigner: String? = null,
    /** Up to [WheelAction.MAX], clockwise from the top. The wheel shares its circle between however many there are. */
    val wheel: List<WheelAction> = WheelAction.DEFAULTS,
    val wheelRadiusDp: Int = 120,
    val focusMinutes: Int = 25,
    /** Null means Google Keep. */
    val notesApp: AppKey? = null,
    val sections: List<Section> = Section.DEFAULTS,
    /** False reads the Digital Wellbeing widget, which needs no permission. True needs usage access. */
    val screenTimeInGlance: Boolean = false,
    val collapsedSections: Set<Section> = emptySet(),
    val city: City? = null,
    val githubUser: String = "",
    val swipeDown: DoubleTapAction = DoubleTapAction.SEARCH,
    /** Puts Pocket on the left and the dashboard on the right. */
    val swapPages: Boolean = false,
    /** Percent of the designed animation speed; 0 turns motion off. */
    val motionSpeed: Int = 100,
    val highContrast: Boolean = false,
    /** Null means the colour of the theme. */
    val textColor: Int? = null,
    /** Keeps measurements and crash records on this phone. They are never sent anywhere. */
    val diagnostics: Boolean = true,
) {
    fun set(id: Int): AppSet? = sets.firstOrNull { it.id == id }

    fun labelOf(action: WheelAction): String = (action as? WheelAction.OpenSet)?.let { set(it.id)?.label } ?: action.label

    fun withNewSet(label: String): GlanceConfig =
        if (sets.size >= AppSet.MAX_SETS) this
        else copy(sets = sets + AppSet((sets.maxOfOrNull { it.id } ?: 0) + 1, label.take(AppSet.MAX_NAME)))

    fun changeSet(id: Int, change: (AppSet) -> AppSet): GlanceConfig = copy(sets = sets.map { if (it.id == id) change(it) else it })

    /** Replaces the action at [slot], or adds one when there is none there yet. */
    fun withWheelAction(slot: Int, action: WheelAction): GlanceConfig = copy(
        wheel = if (slot in wheel.indices) wheel.mapIndexed { i, old -> if (i == slot) action else old }
        else (wheel + action).take(WheelAction.MAX),
    )

    /** Two actions of the wheel trade places, or two apps of the set [setId]. All the others stay where they are. */
    fun withSwapped(setId: Int?, a: Int, b: Int): GlanceConfig =
        if (setId == null) copy(wheel = wheel.swapped(a, b)) else changeSet(setId) { it.copy(apps = it.apps.swapped(a, b)) }

    private fun <T> List<T>.swapped(a: Int, b: Int): List<T> =
        if (a !in indices || b !in indices) this else toMutableList().also { it[a] = this[b]; it[b] = this[a] }

    /** Also clears every place that referred to it. The wheel closes the gap. */
    fun withoutSet(id: Int): GlanceConfig = copy(sets = sets.filter { it.id != id }).withoutBrokenSets()

    private fun withoutBrokenSets(): GlanceConfig {
        val known = sets.mapTo(HashSet()) { it.id }
        return copy(
            favourites = favourites.filter { key -> AppSet.idOf(key).let { it == null || it in known } },
            wheel = wheel.filter { it !is WheelAction.OpenSet || it.id in known },
        )
    }

    fun toJson(): String = JSONObject().apply {
        put("version", VERSION)
        put("favourites", JSONArray(favourites.map { it.encode() }))
        put("sets", JSONArray(sets.map { set ->
            JSONObject().put("id", set.id).put("name", set.label).put("asksExpense", set.asksExpense).put("icon", set.icon)
                .put("apps", JSONArray(set.apps.map { it.encode() }))
        }))
        put("aliases", JSONObject().also { for ((key, name) in aliases) it.put(key.encode(), name) })
        put("theme", theme.name)
        put("accent", accent)
        put("systemFont", systemFont)
        put("homeAlign", homeAlign.name)
        put("drawerAlign", drawerAlign.name)
        put("homeTextSp", homeTextSp)
        put("homeWeight", homeWeight)
        put("homeSpacingDp", homeSpacingDp)
        put("homePosition", homePosition.name)
        put("showWallpaper", wallpaper)
        put("wallpaperDim", wallpaperDim)
        put("fastScroller", fastScroller)
        put("doubleTap", doubleTap.name)
        put("longPressMs", longPressMs)
        put("drawerTextSp", drawerTextSp)
        put("showClock", showClock)
        put("showDate", showDate)
        put("showBattery", showBattery)
        put("showStatusBar", showStatusBar)
        put("autoLaunchSingleResult", autoLaunchSingleResult)
        put("haptics", haptics)
        put("calendarEnabled", calendarEnabled)
        put("showNextEvent", showNextEvent)
        put("hiddenCalendars", JSONArray(hiddenCalendars))
        put("currency", currency)
        put("categories", JSONArray(categories))
        put("accounts", JSONArray(accounts))
        put("presets", JSONArray(presets.map {
            JSONObject().put("name", it.name).put("category", it.category).put("amount", it.amount)
        }))
        put("cashewInstant", cashewInstant)
        put("trustedCashewSigner", trustedCashewSigner)
        put("wheel", JSONArray(wheel.map { it.encode() }))
        put("wheelRadiusDp", wheelRadiusDp)
        put("focusMinutes", focusMinutes)
        put("notesApp", notesApp?.encode())
        put("sections", JSONArray(sections.map { it.name }))
        put("screenTimeInGlance", screenTimeInGlance)
        put("collapsedSections", JSONArray(collapsedSections.map { it.name }))
        put("city", city?.let {
            JSONObject().put("name", it.name).put("region", it.region).put("lat", it.latitude).put("lon", it.longitude)
        })
        put("githubUser", githubUser)
        put("swipeDown", swipeDown.name)
        put("swapPages", swapPages)
        put("motionSpeed", motionSpeed)
        put("highContrast", highContrast)
        put("textColor", textColor)
        put("diagnostics", diagnostics)
    }.toString()

    companion object {
        const val VERSION = 1
        const val MAX_FAVOURITES = 10
        const val DEFAULT_ACCENT = 0xFFDFFF00.toInt()
        const val MAX_NAMES = 24
        private val COORDINATE = Regex("""-?\d{1,3}\.\d{1,4}""")
        val WHEEL_RADIUS_RANGE = 96..152
        val FOCUS_RANGE = 5..120
        val DEFAULT_CATEGORIES = listOf(
            "Food", "Transport", "Shopping", "Groceries", "Entertainment", "Bills", "Health", "Subscriptions", "Other",
        )
        val DEFAULT_ACCOUNTS = listOf("Cash", "Bank", "eSewa", "Khalti")
        val DEFAULT_PRESETS = listOf(
            Preset("Yango", "Transport"), Preset("Chiya", "Food"), Preset("Lunch", "Food"),
            Preset("Mobile recharge", "Bills"), Preset("Coffee", "Food"),
        )
        val HOME_TEXT_RANGE = 20..44
        val DRAWER_TEXT_RANGE = 18..40
        val WEIGHT_RANGE = 200..800
        val SPACING_RANGE = 0..40
        val DIM_RANGE = 0..90
        val LONG_PRESS_RANGE = 250..800
        val MOTION_RANGE = 0..200
        private const val OPAQUE_WHITE = -1

        /**
         * Reads stored or imported configuration. Bad individual fields fall back to defaults;
         * null means the text is not usable at all (not JSON, or written by a newer version).
         */
        fun fromJson(text: String): GlanceConfig? {
            val json = try {
                JSONObject(text)
            } catch (_: JSONException) {
                return null
            }
            if (json.optInt("version", 0) !in 1..VERSION) return null
            val base = GlanceConfig()
            return GlanceConfig(
                favourites = json.optJSONArray("favourites").strings()
                    .mapNotNull(AppKey::parse).distinct().take(MAX_FAVOURITES),
                sets = json.optJSONArray("sets")?.let(::sets).orEmpty(),
                aliases = json.optJSONObject("aliases").aliases(),
                theme = json.enum("theme", base.theme),
                accent = json.optInt("accent", base.accent) or 0xFF000000.toInt(),
                systemFont = json.optBoolean("systemFont", base.systemFont),
                homeAlign = json.enum("homeAlign", base.homeAlign),
                drawerAlign = json.enum("drawerAlign", base.drawerAlign),
                homeTextSp = json.optInt("homeTextSp", base.homeTextSp).coerceIn(HOME_TEXT_RANGE),
                homeWeight = json.optInt("homeWeight", base.homeWeight).coerceIn(WEIGHT_RANGE),
                homeSpacingDp = json.optInt("homeSpacingDp", base.homeSpacingDp).coerceIn(SPACING_RANGE),
                homePosition = json.enum("homePosition", base.homePosition),
                // Until 0.2.0 this was "wallpaper", saved as false for everyone who never chose; that value is ignored.
                wallpaper = json.optBoolean("showWallpaper", base.wallpaper),
                wallpaperDim = json.optInt("wallpaperDim", base.wallpaperDim).coerceIn(DIM_RANGE),
                fastScroller = json.optBoolean("fastScroller", base.fastScroller),
                doubleTap = json.enum("doubleTap", base.doubleTap),
                longPressMs = json.optInt("longPressMs", base.longPressMs).coerceIn(LONG_PRESS_RANGE),
                drawerTextSp = json.optInt("drawerTextSp", base.drawerTextSp).coerceIn(DRAWER_TEXT_RANGE),
                showClock = json.optBoolean("showClock", base.showClock),
                showDate = json.optBoolean("showDate", base.showDate),
                showBattery = json.optBoolean("showBattery", base.showBattery),
                showStatusBar = json.optBoolean("showStatusBar", base.showStatusBar),
                autoLaunchSingleResult = json.optBoolean("autoLaunchSingleResult", base.autoLaunchSingleResult),
                haptics = json.optBoolean("haptics", base.haptics),
                calendarEnabled = json.optBoolean("calendarEnabled", base.calendarEnabled),
                showNextEvent = json.optBoolean("showNextEvent", base.showNextEvent),
                hiddenCalendars = json.optJSONArray("hiddenCalendars").strings().mapNotNull(String::toLongOrNull).toSet(),
                currency = json.optString("currency").trim().take(5).ifEmpty { base.currency },
                categories = json.names("categories", base.categories),
                accounts = json.names("accounts", base.accounts),
                presets = json.optJSONArray("presets")?.let(::presets) ?: base.presets,
                cashewInstant = json.optBoolean("cashewInstant", base.cashewInstant),
                trustedCashewSigner = json.optString("trustedCashewSigner").ifEmpty { null },
                // Up to 0.4.0 this was always eight long, with "empty:" for the gaps. Those are dropped here.
                wheel = json.optJSONArray("wheel")?.strings()?.mapNotNull(WheelAction::parse)?.take(WheelAction.MAX) ?: base.wheel,
                wheelRadiusDp = json.optInt("wheelRadiusDp", base.wheelRadiusDp).coerceIn(WHEEL_RADIUS_RANGE),
                focusMinutes = json.optInt("focusMinutes", base.focusMinutes).coerceIn(FOCUS_RANGE),
                notesApp = AppKey.parse(json.optString("notesApp")),
                screenTimeInGlance = json.optBoolean("screenTimeInGlance", base.screenTimeInGlance),
                sections = json.optJSONArray("sections")?.let(::sections) ?: base.sections,
                collapsedSections = json.optJSONArray("collapsedSections")?.let(::sections).orEmpty().toSet(),
                city = json.optJSONObject("city")?.let(::city),
                githubUser = json.optString("githubUser").takeIf(GitHub::isUser).orEmpty(),
                swipeDown = json.enum("swipeDown", base.swipeDown),
                swapPages = json.optBoolean("swapPages", base.swapPages),
                motionSpeed = json.optInt("motionSpeed", base.motionSpeed).coerceIn(MOTION_RANGE),
                diagnostics = json.optBoolean("diagnostics", base.diagnostics),
                highContrast = json.optBoolean("highContrast", base.highContrast),
                textColor = if (json.has("textColor")) json.optInt("textColor", OPAQUE_WHITE) or 0xFF000000.toInt() else null,
            ).withoutBrokenSets()
        }

        /** A missing list means defaults; an empty one is a choice. */
        private fun JSONObject.names(key: String, default: List<String>): List<String> {
            val list = optJSONArray(key) ?: return default
            return list.strings().map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX_NAMES)
        }

        private fun presets(list: JSONArray): List<Preset> = (0 until list.length()).mapNotNull { i ->
            val item = list.optJSONObject(i) ?: return@mapNotNull null
            val name = item.optString("name").trim().ifEmpty { return@mapNotNull null }
            val amount = item.optString("amount").takeIf { Amount.parse(it) != null }.orEmpty()
            Preset(name, item.optString("category").ifEmpty { null }, amount)
        }.distinctBy { it.name }.take(MAX_NAMES)

        private fun sets(list: JSONArray): List<AppSet> = (0 until list.length()).mapNotNull { i ->
            val item = list.optJSONObject(i) ?: return@mapNotNull null
            val id = item.optInt("id").takeIf { it > 0 } ?: return@mapNotNull null
            val name = item.optString("name").trim().take(AppSet.MAX_NAME).ifEmpty { return@mapNotNull null }
            val apps = item.optJSONArray("apps").strings().mapNotNull(AppKey::parse)
                .filter { AppSet.idOf(it) == null }.distinct().take(AppSet.MAX_APPS)
            val icon = item.optString("icon").let { SetIcon.of(it)?.name ?: SetIcon.symbol(it) }
            AppSet(id, name, apps, item.optBoolean("asksExpense"), icon)
        }.distinctBy { it.id }.take(AppSet.MAX_SETS)

        private fun city(json: JSONObject): City? {
            // These go straight into a web address, so only plain numbers are accepted.
            val latitude = json.optString("lat").takeIf(COORDINATE::matches) ?: return null
            val longitude = json.optString("lon").takeIf(COORDINATE::matches) ?: return null
            return City(json.optString("name"), json.optString("region"), latitude, longitude)
        }

        private fun sections(list: JSONArray): List<Section> =
            list.strings().mapNotNull { name -> Section.entries.firstOrNull { it.name == name } }.distinct()

        private fun JSONArray?.strings(): List<String> =
            if (this == null) emptyList() else (0 until length()).map { optString(it) }

        private fun JSONObject?.aliases(): Map<AppKey, String> {
            if (this == null) return emptyMap()
            val out = LinkedHashMap<AppKey, String>()
            for (name in keys()) {
                val key = AppKey.parse(name) ?: continue
                optString(name).takeIf { it.isNotBlank() }?.let { out[key] = it }
            }
            return out
        }

        private inline fun <reified T : Enum<T>> JSONObject.enum(name: String, default: T): T {
            val stored = optString(name)
            return enumValues<T>().firstOrNull { it.name == stored } ?: default
        }
    }
}
