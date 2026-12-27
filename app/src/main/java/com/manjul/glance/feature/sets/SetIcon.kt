package com.manjul.glance.feature.sets

import java.text.BreakIterator

/** Line icons a set can have, drawn by `Glyphs`. Stored by name, in the same field as an emoji. */
enum class SetIcon(val label: String) {
    CARD("Payments"),
    CAR("Rides"),
    BAG("Shopping"),
    FOOD("Food"),
    CHAT("Chat"),
    VIDEO("Video"),
    MUSIC("Music"),
    WORK("Work"),
    HEART("Health"),
    PIN("Travel");

    companion object {
        fun of(icon: String): SetIcon? = entries.firstOrNull { it.name == icon }

        /** The first whole character as people see it: an emoji can be many code units. Never the name of a line icon. */
        fun symbol(text: String): String {
            val clean = text.trim()
            if (clean.isEmpty()) return ""
            val end = BreakIterator.getCharacterInstance().run { setText(clean); next() }
            return clean.substring(0, end).takeIf { it.length <= MAX_SYMBOL }.orEmpty()
        }

        private const val MAX_SYMBOL = 32
    }
}
