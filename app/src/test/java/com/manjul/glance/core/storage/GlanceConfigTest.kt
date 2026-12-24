package com.manjul.glance.core.storage

import com.manjul.glance.feature.actionwheel.WheelAction
import com.manjul.glance.feature.dashboard.Section
import com.manjul.glance.feature.pocket.Preset
import com.manjul.glance.integration.launcher.AppKey
import com.manjul.glance.integration.weather.City
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GlanceConfigTest {
    private val key = AppKey("com.a", "com.a.Main\$Alias", 10)

    @Test fun roundTrips() {
        val config = GlanceConfig(
            favourites = listOf(key), aliases = mapOf(key to "Näme \"q\""),
            theme = ThemeMode.LIGHT, accent = 0xFF112233.toInt(), systemFont = true, homeAlign = Align.RIGHT,
            drawerAlign = Align.CENTER, homeTextSp = 40, homeWeight = 300, homeSpacingDp = 20,
            homePosition = VerticalPosition.TOP, wallpaper = false, wallpaperDim = 70, fastScroller = true,
            doubleTap = DoubleTapAction.NONE, longPressMs = 600, drawerTextSp = 20, showClock = false, showDate = false,
            showBattery = true, showStatusBar = false, autoLaunchSingleResult = true, haptics = false, calendarEnabled = true,
            showNextEvent = false, hiddenCalendars = setOf(3, 9), currency = "USD", categories = listOf("A", "B"),
            accounts = emptyList(), presets = listOf(Preset("Tea", null, "30.5"), Preset("Bus", "Transport")),
            screenTimeInGlance = true, cashewInstant = true, trustedCashewSigner = "ab",
            wheel = WheelAction.DEFAULTS.reversed(), wheelRadiusDp = 140, focusMinutes = 50, notesApp = key,
            sections = listOf(Section.BATTERY, Section.TODAY), collapsedSections = setOf(Section.TODAY),
            city = City("Kathmandu", "Nepal", "27.70", "85.32"), githubUser = "octocat",
            swipeDown = DoubleTapAction.DRAWER, swapPages = true, motionSpeed = 50, diagnostics = false, highContrast = true,
            textColor = 0xFFABCDEF.toInt(),
        )
        assertEquals(config, GlanceConfig.fromJson(config.toJson()))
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
