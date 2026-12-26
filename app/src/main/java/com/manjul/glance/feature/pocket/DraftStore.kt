package com.manjul.glance.feature.pocket

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import com.manjul.glance.integration.launcher.AppKey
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

    /** When an app that may lead to an expense was last opened, or 0. Stored, as Glance may be closed meanwhile. */
    private var offeredAt = 0L
    var offeredApp: AppKey? = null
        private set

    init {
        val main = Handler(Looper.getMainLooper())
        io.execute {
            val stored = prefs.getString(KEY, null)?.let(Draft::fromJson)
            val storedOffer = prefs.getLong(KEY_OFFER, 0L)
            val storedApp = AppKey.parse(prefs.getString(KEY_OFFER_APP, null).orEmpty())
            main.post {
                if (offeredAt == 0L) {
                    offeredAt = storedOffer
                    offeredApp = storedApp
                }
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

    /** Says nothing to [onChange]: Home must not change while the app is still opening. */
    fun offer(now: Long, app: AppKey) = saveOffer(now, app)

    fun dropOffer() {
        if (offeredAt != 0L) saveOffer(0L, null)
    }

    fun hasOffer(now: Long): Boolean = offeredAt != 0L && now - offeredAt in 0..OFFER_MS

    private fun saveOffer(time: Long, app: AppKey?) {
        offeredAt = time
        offeredApp = app
        val stored = app?.encode()
        io.execute { prefs.edit().putLong(KEY_OFFER, time).putString(KEY_OFFER_APP, stored).commit() }
    }

    private companion object {
        const val KEY_OFFER = "offeredAt"
        const val KEY_OFFER_APP = "offeredApp"
        const val OFFER_MS = 60 * 60 * 1000L
        const val KEY = "draft"
    }
}
