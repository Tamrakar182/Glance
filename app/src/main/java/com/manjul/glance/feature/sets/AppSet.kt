package com.manjul.glance.feature.sets

import com.manjul.glance.integration.launcher.AppKey

/** Apps for one kind of job, such as paying. Stored once; the wheel, Home and search refer to it. */
data class AppSet(
    val id: Int,
    val label: String,
    val apps: List<AppKey> = emptyList(),
    /** Home offers to add an expense after one of these apps was opened. */
    val asksExpense: Boolean = false,
    /** The name of a [SetIcon], an emoji, or empty for the first letter of the name. */
    val icon: String = "",
) {
    /** Lets a set stand wherever an app can, such as among the favourites. */
    val key: AppKey get() = AppKey(PACKAGE, "$id", 0)

    companion object {
        /** As many as the wheel has directions. */
        const val MAX_APPS = 8
        const val MAX_SETS = 8
        const val MAX_NAME = 24

        /** Android package names always contain a dot, so this can never be an app. */
        private const val PACKAGE = "set"

        /** Null for the key of a real app. */
        fun idOf(key: AppKey): Int? = if (key.packageName == PACKAGE) key.className.toIntOrNull() else null
    }
}
