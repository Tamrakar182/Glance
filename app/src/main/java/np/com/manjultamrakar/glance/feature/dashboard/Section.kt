package np.com.manjultamrakar.glance.feature.dashboard

enum class Section(val label: String) {
    TODAY("Today"),
    TOMORROW("Tomorrow"),
    NOTES("Notes"),
    SCREEN_TIME("Screen time"),
    BATTERY("Battery"),
    WEATHER("Weather"),
    GITHUB("GitHub");

    companion object {
        val DEFAULTS = listOf(TODAY, TOMORROW, NOTES, SCREEN_TIME, BATTERY)
    }
}
