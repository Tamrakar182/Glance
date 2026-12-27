package com.manjul.glance.feature.actionwheel

import com.manjul.glance.integration.launcher.AppKey

enum class BuiltIn(val label: String) {
    QUICK_NOTE("Quick note"),
    CREATE_EVENT("New event"),
    ADD_EXPENSE("Expense"),
    CALCULATOR("Calculator"),
    FLASHLIGHT("Flashlight"),
    FOCUS_TIMER("Focus timer"),
    NOTES_APP("Notes"),
    CAMERA("Camera"),
    SEARCH("Search"),
    ALARMS("Alarms"),
    DASHBOARD("Dashboard"),
    SETTINGS("Settings"),
}

/** What one direction of the wheel does. Encoded as text so it can be stored and exported. */
sealed interface WheelAction {
    val label: String
    /** The app whose icon stands for this, if any. */
    val appKey: AppKey? get() = null
    fun encode(): String

    data class System(val action: BuiltIn) : WheelAction {
        override val label get() = action.label
        override fun encode() = "system:${action.name}"
    }

    data class App(val key: AppKey, override val label: String) : WheelAction {
        override val appKey get() = key
        override fun encode() = "app:${key.encode()}|$label"
    }

    data class Shortcut(val key: AppKey, val id: String, override val label: String) : WheelAction {
        override val appKey get() = key
        override fun encode() = "shortcut:${key.encode()}|${id.length}|$id$label"
    }

    /** Refers to a set in the configuration, which also knows its current name. */
    data class OpenSet(val id: Int) : WheelAction {
        override val label get() = "Set of apps"
        override fun encode() = "set:$id"
    }

    companion object {
        /** More than this and directions get too narrow to hit without looking. */
        const val MAX = 8

        val DEFAULTS: List<WheelAction> = listOf(
            BuiltIn.QUICK_NOTE, BuiltIn.CREATE_EVENT, BuiltIn.ADD_EXPENSE, BuiltIn.CALCULATOR,
            BuiltIn.FLASHLIGHT, BuiltIn.FOCUS_TIMER, BuiltIn.NOTES_APP, BuiltIn.CAMERA,
        ).map(::System)

        fun parse(text: String): WheelAction? {
            val body = text.substringAfter(':', "")
            return when (text.substringBefore(':')) {
                "system" -> BuiltIn.entries.firstOrNull { it.name == body }?.let(::System)
                "app" -> AppKey.parse(body.substringBefore('|'))?.let { App(it, body.substringAfter('|', "")) }
                "shortcut" -> {
                    val key = AppKey.parse(body.substringBefore('|')) ?: return null
                    val rest = body.substringAfter('|', "")
                    // Shortcut ids are chosen by apps and may contain anything, hence the length prefix.
                    val length = rest.substringBefore('|').toIntOrNull() ?: return null
                    val tail = rest.substringAfter('|', "")
                    if (length !in 1..tail.length) null else Shortcut(key, tail.substring(0, length), tail.substring(length))
                }
                "set" -> body.toIntOrNull()?.let(::OpenSet)
                else -> null
            }
        }
    }
}
