package np.com.manjultamrakar.glance.core.theme

import np.com.manjultamrakar.glance.core.storage.GlanceConfig
import np.com.manjultamrakar.glance.core.storage.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PaletteTest {
    @Test fun contrastMatchesTheWcagExtremes() {
        assertEquals(21.0, Palette.contrast(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), 0.01)
        assertEquals(1.0, Palette.contrast(0xFF336699.toInt(), 0xFF336699.toInt()), 0.01)
    }

    @Test fun readingTextMeetsAaInEveryTheme() = everyPalette(highContrast = false) {
        assertTrue(Palette.contrast(it.primary, it.background) >= 7)
        assertTrue(Palette.contrast(it.secondary, it.background) >= 4.5)
        assertTrue(Palette.contrast(it.error, it.background) >= 4.5)
    }

    @Test fun highContrastMeetsAaa() = everyPalette(highContrast = true) {
        assertTrue(Palette.contrast(it.secondary, it.background) >= 7)
        assertTrue(Palette.contrast(it.muted, it.background) >= 4.5)
    }

    @Test fun ownTextColourAppliesOnlyToMainText() {
        val palette = Palette.of(GlanceConfig(textColor = 0xFFFFCC88.toInt()))
        assertEquals(0xFFFFCC88.toInt(), palette.primary)
        assertEquals(Palette.of(GlanceConfig()).secondary, palette.secondary)
    }

    private fun everyPalette(highContrast: Boolean, check: (Palette) -> Unit) {
        for (theme in ThemeMode.entries) check(Palette.of(GlanceConfig(theme = theme, highContrast = highContrast)))
    }
}
