package np.com.manjultamrakar.glance.core.storage

import np.com.manjultamrakar.glance.feature.actionwheel.WheelAction
import np.com.manjultamrakar.glance.feature.dashboard.Section
import np.com.manjultamrakar.glance.feature.pocket.Preset
import np.com.manjultamrakar.glance.feature.sets.AppSet
import np.com.manjultamrakar.glance.feature.sets.SetIcon
import np.com.manjultamrakar.glance.integration.launcher.AppKey
import np.com.manjultamrakar.glance.integration.weather.City
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlanceConfigTest {
    private val key = AppKey("com.a", "com.a.Main\$Alias", 10)

    @Test fun roundTrips() {
        val config = GlanceConfig(
            favourites = listOf(key, AppSet(2, "").key), sets = listOf(AppSet(2, "Pay | \"q\"", listOf(key), true, "CARD"), AppSet(5, "Rides", icon = "👨‍👩‍👧")),
            aliases = mapOf(key to "Näme \"q\""),
            theme = ThemeMode.LIGHT, accent = 0xFF112233.toInt(), systemFont = true, homeAlign = Align.RIGHT,
            drawerAlign = Align.CENTER, homeTextSp = 40, homeWeight = 300, homeSpacingDp = 20,
            homePosition = VerticalPosition.TOP, wallpaper = false, wallpaperDim = 70, fastScroller = true,
            doubleTap = DoubleTapAction.NONE, longPressMs = 600, drawerTextSp = 20, showClock = false, showDate = false,
            showBattery = true, showStatusBar = false, autoLaunchSingleResult = true, haptics = false, calendarEnabled = true,
            showNextEvent = false, hiddenCalendars = setOf(3, 9), currency = "USD", categories = listOf("A", "B"),
            accounts = emptyList(), presets = listOf(Preset("Tea", null, "30.5"), Preset("Bus", "Transport")),
            screenTimeInGlance = true, bluetoothBatteries = true, cashewInstant = true, trustedCashewSigner = "ab",
            wheel = WheelAction.DEFAULTS.reversed().drop(1) + WheelAction.OpenSet(5), wheelRadiusDp = 140, focusMinutes = 50, notesApp = key,
            sections = listOf(Section.BATTERY, Section.TODAY), collapsedSections = setOf(Section.TODAY),
            city = City("Kathmandu", "Nepal", "27.70", "85.32"), githubUser = "octocat",
            swipeDown = DoubleTapAction.DRAWER, swapPages = true, motionSpeed = 50, diagnostics = false, highContrast = true,
            textColor = 0xFFABCDEF.toInt(),
        )
        assertEquals(config, GlanceConfig.fromJson(config.toJson()))
    }

    @Test fun deletingASetClearsHomeAndTheWheel() {
        val made = GlanceConfig(favourites = listOf(key)).withNewSet("Payments").withNewSet("Rides")
        assertEquals(listOf(1, 2), made.sets.map { it.id })
        val used = made.copy(
            favourites = made.favourites + made.sets.map { it.key },
            wheel = made.wheel.mapIndexed { i, old -> if (i < 2) WheelAction.OpenSet(i + 1) else old },
        )
        val left = used.withoutSet(1)
        assertEquals(listOf(key, AppSet(2, "").key), left.favourites)
        assertEquals(7, left.wheel.size)
        assertEquals("Rides", left.labelOf(left.wheel[0]))
    }

    @Test fun theWheelHoldsAnyNumberUpToEight() {
        val note = WheelAction.DEFAULTS[0]
        fun wheel(list: String) = GlanceConfig.fromJson("""{"version":1,"wheel":$list}""")!!.wheel
        assertEquals(listOf(note), wheel("""["empty:","${note.encode()}","empty:"]"""))
        assertEquals(emptyList<WheelAction>(), wheel("[]"))
        assertEquals(8, wheel(List(12) { "\"${note.encode()}\"" }.toString()).size)
        assertEquals(WheelAction.DEFAULTS, GlanceConfig.fromJson("""{"version":1}""")!!.wheel)
    }

    @Test fun choosingAnActionReplacesOrAdds() {
        val (note, event) = WheelAction.DEFAULTS
        val one = GlanceConfig(wheel = emptyList()).withWheelAction(0, note)
        assertEquals(listOf(note), one.wheel)
        assertEquals(listOf(note, event), one.withWheelAction(1, event).wheel)
        assertEquals(listOf(event), one.withWheelAction(0, event).wheel)
        assertEquals(WheelAction.DEFAULTS, GlanceConfig().withWheelAction(8, note).wheel)
    }

    @Test fun referencesToUnknownSetsAreDropped() {
        val config = GlanceConfig.fromJson(
            """{"version":1,"favourites":["set/9#0"],"wheel":["set:9"],"sets":[{"id":0,"name":"x"},{"id":1,"name":"A","apps":["set/1#0","bad"]}]}""",
        )!!
        assertEquals(emptyList<AppKey>(), config.favourites)
        assertEquals(emptyList<WheelAction>(), config.wheel)
        assertEquals(listOf(AppSet(1, "A")), config.sets)
    }

    @Test fun swappingMovesOnlyTheTwo() {
        val other = AppKey("com.b", "M", 0)
        val config = GlanceConfig(sets = listOf(AppSet(1, "A", listOf(key, other)), AppSet(2, "B", listOf(key, other))))
        val wheel = config.withSwapped(null, 0, 7)
        assertEquals(listOf(7, 1, 2, 3, 4, 5, 6, 0).map(WheelAction.DEFAULTS::get), wheel.wheel)
        assertEquals(config.sets, wheel.sets)
        val sets = config.withSwapped(2, 0, 1)
        assertEquals(listOf(listOf(key, other), listOf(other, key)), sets.sets.map { it.apps })
        for ((a, b) in listOf(0 to 8, -1 to 0)) assertEquals(config, config.withSwapped(null, a, b))
        assertEquals(config, config.withSwapped(9, 0, 1))
    }

    @Test fun aSetIconIsALineIconOrOneSymbol() {
        assertEquals("🚕", SetIcon.symbol(" 🚕 taxi"))
        assertEquals("", SetIcon.symbol("  "))
        for (icon in SetIcon.entries) assertNull(SetIcon.of(SetIcon.symbol(icon.name)))
    }

    @Test fun rejectsGarbageMissingAndNewerVersions() {
        assertNull(GlanceConfig.fromJson("not json"))
        assertNull(GlanceConfig.fromJson("{}"))
        assertNull(GlanceConfig.fromJson("""{"version":99}"""))
    }

    @Test fun repairsInvalidFields() {
        val config = GlanceConfig.fromJson(
            """{"version":1,"favourites":["bad","com.a/M#0","com.a/M#0"],"theme":"PINK","homeTextSp":900}""",
        )!!
        assertEquals(listOf(AppKey("com.a", "M", 0)), config.favourites)
        assertEquals(ThemeMode.DARK, config.theme)
        assertEquals(44, config.homeTextSp)
    }

    @Test fun oldSolidDefaultBecomesTheWallpaper() {
        assertEquals(true, GlanceConfig.fromJson("""{"version":1,"wallpaper":false}""")!!.wallpaper)
        assertEquals(false, GlanceConfig.fromJson("""{"version":1,"showWallpaper":false}""")!!.wallpaper)
    }

    @Test fun importedPlaceAndUserCannotBendAWebAddress() {
        val config = GlanceConfig.fromJson("""{"version":1,"githubUser":"a/../b","city":{"name":"x","lat":"1.0&x=1","lon":"2.0"}}""")!!
        assertEquals("", config.githubUser)
        assertNull(config.city)
    }

    @Test fun appKeyRoundTripsAndRejectsMalformedText() {
        assertEquals(key, AppKey.parse(key.encode()))
        for (bad in listOf("", "a", "a/b", "/b#1", "a/#1", "a/b#x")) assertNull(bad, AppKey.parse(bad))
    }
}
