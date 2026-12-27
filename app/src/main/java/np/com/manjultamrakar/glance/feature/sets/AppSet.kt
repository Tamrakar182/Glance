package np.com.manjultamrakar.glance.feature.sets

import np.com.manjultamrakar.glance.integration.launcher.AppKey

data class AppSet(
    val id: Int,
    val label: String,
    val apps: List<AppKey> = emptyList(),
    val asksExpense: Boolean = false,
    val icon: String = "",
) {
    val key: AppKey get() = AppKey(PACKAGE, "$id", 0)

    companion object {
        const val MAX_APPS = 8
        const val MAX_SETS = 8
        const val MAX_NAME = 24

        private const val PACKAGE = "set"

        fun idOf(key: AppKey): Int? = if (key.packageName == PACKAGE) key.className.toIntOrNull() else null
    }
}
