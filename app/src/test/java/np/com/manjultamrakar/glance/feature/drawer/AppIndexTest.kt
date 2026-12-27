package np.com.manjultamrakar.glance.feature.drawer

import np.com.manjultamrakar.glance.integration.launcher.AppKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppIndexTest {
    private fun app(label: String, alias: String? = null, user: Long = 0) =
        AppEntry(AppKey("pkg." + label.hashCode(), "Main", user), label, alias)

    private fun index(vararg labels: String) = AppIndex(labels.map { app(it) })
    private fun AppIndex.find(query: String, recent: List<AppKey> = emptyList()) = search(query, recent).map { it.label }

    @Test fun sortsIgnoringCaseWithSymbolsLast() =
        assertEquals(listOf("alarm", "Bank", "Zoom", "1Password"), index("Zoom", "1Password", "Bank", "alarm").entries.map { it.label })

    @Test fun blankQueryReturnsEverythingButPunctuationReturnsNothing() {
        assertEquals(2, index("A", "B").search("  ").size)
        assertEquals(0, index("A", "B").search("!!").size)
    }

    @Test fun ranksPrefixThenWordThenSubstring() =
        assertEquals(listOf("Maps", "Google Maps", "Bitmaps"), index("Bitmaps", "Google Maps", "Maps").find("map"))

    @Test fun matchesAcrossSeparatorsAccentsAndCase() {
        assertEquals(listOf("Google Maps"), index("Google Maps").find("googlemaps"))
        assertEquals(listOf("Café"), index("Café").find("CAFE"))
    }

    @Test fun matchesInitialsAndCamelCase() {
        assertEquals(listOf("Google Play Store"), index("Google Play Store", "Phone").find("gps"))
        assertEquals(listOf("YouTube"), index("YouTube").find("tube"))
        assertTrue(AppIndex.score("tube", SearchText.of("YouTube")) == 800)
    }

    @Test fun fuzzyToleratesSkippedLettersButNotNoise() {
        assertEquals(listOf("WhatsApp"), index("WhatsApp", "Calendar").find("wtsp"))
        assertEquals(emptyList<String>(), index("WhatsApp").find("xq"))
    }

    @Test fun recencyBreaksTiesButNeverBeatsABetterMatch() {
        val index = index("Calculator", "Calendar", "Local")
        val calendar = index.entries.first { it.label == "Calendar" }.key
        val local = index.entries.first { it.label == "Local" }.key
        assertEquals(listOf("Calendar", "Calculator", "Local"), index.find("cal", listOf(local, calendar)))
    }

    @Test fun aliasAndOriginalNameBothMatch() {
        val index = AppIndex(listOf(app("Cashew", alias = "Money")))
        assertEquals(listOf("Money"), index.find("mon"))
        assertEquals(listOf("Money"), index.find("cash"))
    }

    @Test fun keepsDevanagariVowelSigns() {
        assertEquals("नेपाली", SearchText.of("नेपाली").text)
        assertEquals(listOf("नेपाली"), index("नेपाली", "नपल").find("नेपा"))
    }

    @Test fun setsAreFoundButNeverListed() {
        val set = app("Payments")
        val index = AppIndex(listOf(app("Payments"), app("PayPal", user = 1)), listOf(set))
        assertEquals(2, index.search("").size)
        assertEquals(2, index.search("pay").size)
        assertEquals(3, index.search("pay", withExtras = true).size)
        assertTrue(index.search("payments", withExtras = true).first() === set)
        assertTrue(index[set.key] === set)
    }

    @Test fun sameAppInTwoProfilesStaysDistinct() {
        val index = AppIndex(listOf(app("Mail", user = 0), app("Mail", user = 10)))
        assertEquals(2, index.search("mail").size)
    }
}
