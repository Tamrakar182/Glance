package com.manjul.glance.feature.dashboard

/** Parts of the dashboard. The configured list holds the visible ones, in order. */
enum class Section(val label: String) {
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    NOTES("Notes"),
    SCREEN_TIME("Screen time"),
    BATTERY("Battery"),
    WEATHER("Weather"),
    GITHUB("GitHub");

    companion object {
        /** Weather and GitHub use the Internet, so they start hidden. */
        val DEFAULTS = listOf(TODAY, TOMORROW, NOTES, SCREEN_TIME, BATTERY)
    }
}
