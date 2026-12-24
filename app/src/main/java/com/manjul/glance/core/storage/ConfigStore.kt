package com.manjul.glance.core.storage

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.manjul.glance.core.diagnostics.Diagnostics
import java.util.concurrent.Executor

/** Owns the current [GlanceConfig]. Saves use commit() because they already run in order on [io]. Main thread only, apart from disk work handed to [io]. */
@SuppressLint("ApplySharedPref")
class ConfigStore(context: Context, private val io: Executor) {
    private val main = Handler(Looper.getMainLooper())
    private val listeners = ArrayList<(GlanceConfig) -> Unit>()
    private val pending = ArrayList<(GlanceConfig) -> GlanceConfig>()
    private val prefs by lazy { context.getSharedPreferences("config", Context.MODE_PRIVATE) }

    var current = GlanceConfig()
        private set
    var isLoaded = false
        private set

    init {
        io.execute {
            val stored = Diagnostics.time("config.load") { prefs.getString(KEY, null) }
            val loaded = stored?.let(GlanceConfig::fromJson)
            if (stored != null && loaded == null) {
                // Keep the unreadable text so it is never lost to the next save.
                Log.w("Glance", "Stored configuration is unreadable; using defaults")
                Diagnostics.problem("config.unreadable")
                prefs.edit().putString(KEY_REJECTED, stored).commit()
            }
            main.post { onLoaded(loaded ?: GlanceConfig()) }
        }
    }

    fun addListener(listener: (GlanceConfig) -> Unit) {
        listeners += listener
        if (isLoaded) listener(current)
    }

    fun removeListener(listener: (GlanceConfig) -> Unit) {
        listeners -= listener
    }

    /** Edits made before the stored configuration arrives are replayed on top of it. */
    fun update(change: (GlanceConfig) -> GlanceConfig) {
        if (!isLoaded) {
            pending += change
            return
        }
        val next = change(current)
        if (next == current) return
        current = next
        save(next)
        notifyListeners()
    }

    private fun onLoaded(loaded: GlanceConfig) {
        val edited = pending.fold(loaded) { config, change -> change(config) }
        pending.clear()
        current = edited
        isLoaded = true
        if (edited != loaded) save(edited)
        notifyListeners()
    }

    private fun save(config: GlanceConfig) = io.execute { prefs.edit().putString(KEY, config.toJson()).commit() }

    private fun notifyListeners() {
        for (listener in listeners.toList()) listener(current)
    }

    private companion object {
        const val KEY = "config"
        const val KEY_REJECTED = "config_rejected"
    }
}
