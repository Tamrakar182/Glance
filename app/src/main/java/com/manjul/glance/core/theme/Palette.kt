package com.manjul.glance.core.theme

import com.manjul.glance.core.storage.GlanceConfig
import com.manjul.glance.core.storage.ThemeMode

class Palette(
    val background: Int,
    val surface: Int,
    val elevated: Int,
    val primary: Int,
    val secondary: Int,
    val muted: Int,
    val accent: Int,
    val error: Int,
    val isDark: Boolean,
) {
    companion object {
        fun of(config: GlanceConfig): Palette = when {
            config.highContrast && config.theme == ThemeMode.DARK -> Palette(
                0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF2E2E2E.toInt(), config.textColor ?: 0xFFFFFFFF.toInt(),
                0xFFD0D0D0.toInt(), 0xFFA8A8A8.toInt(), config.accent, 0xFFFF9090.toInt(), isDark = true,
            )
            config.highContrast -> Palette(
                0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFD4D4D4.toInt(), config.textColor ?: 0xFF000000.toInt(),
                0xFF303030.toInt(), 0xFF505050.toInt(), config.accent, 0xFFA00000.toInt(), isDark = false,
            )
            config.theme == ThemeMode.DARK -> Palette(
                0xFF090909.toInt(), 0xFF141414.toInt(), 0xFF1C1C1C.toInt(), config.textColor ?: 0xFFF2F2F2.toInt(),
                0xFF969696.toInt(), 0xFF686868.toInt(), config.accent, 0xFFFF6262.toInt(), isDark = true,
            )
            else -> Palette(
                0xFFF4F4F1.toInt(), 0xFFEAEAE6.toInt(), 0xFFFFFFFF.toInt(), config.textColor ?: 0xFF111111.toInt(),
                0xFF5C5C5C.toInt(), 0xFF7A7A7A.toInt(), config.accent, 0xFFC62828.toInt(), isDark = false,
            )
        }

        /** WCAG contrast ratio, from 1 to 21. */
        fun contrast(a: Int, b: Int): Double {
            val x = luminance(a)
            val y = luminance(b)
            return (maxOf(x, y) + 0.05) / (minOf(x, y) + 0.05)
        }

        private fun luminance(color: Int): Double {
            fun channel(shift: Int): Double {
                val value = (color shr shift and 0xFF) / 255.0
                return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }
    }
}
