package com.manjul.glance.feature.pocket

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executor

/** The one unsettled expense. Every change is saved, so process death never loses what was typed. */
@SuppressLint("ApplySharedPref")
class DraftStore(context: Context, private val io: Executor) {
    private val prefs by lazy { context.getSharedPreferences("pocket", Context.MODE_PRIVATE) }
    var onChange: () -> Unit = {}
    var isLoaded = false
        private set
    var draft = Draft()
        private set

    init {
        val main = Handler(Looper.getMainLooper())
        io.execute {
            val stored = prefs.getString(KEY, null)?.let(Draft::fromJson)
            main.post {
                isLoaded = true
                if (stored != null) draft = stored
                onChange()
            }
        }
    }

    /** Ignored until the stored draft has arrived, so it can never be overwritten unseen. */
    fun update(change: (Draft) -> Draft) {
        if (!isLoaded) return
        val next = change(draft)
        if (next == draft) return
        draft = next
        io.execute { prefs.edit().putString(KEY, next.toJson()).commit() }
        onChange()
    }

    private companion object {
        const val KEY = "draft"
    }
}
