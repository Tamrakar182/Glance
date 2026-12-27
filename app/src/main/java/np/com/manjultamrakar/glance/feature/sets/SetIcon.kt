package np.com.manjultamrakar.glance.feature.sets

import java.text.BreakIterator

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

        fun symbol(text: String): String {
            val clean = text.trim()
            if (clean.isEmpty()) return ""
            val end = BreakIterator.getCharacterInstance().run { setText(clean); next() }
            return clean.substring(0, end).takeIf { it.length <= MAX_SYMBOL }.orEmpty()
        }

        private const val MAX_SYMBOL = 32
    }
}
