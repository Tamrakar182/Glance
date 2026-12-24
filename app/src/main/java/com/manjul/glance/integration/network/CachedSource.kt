package com.manjul.glance.integration.network

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.manjul.glance.core.diagnostics.Diagnostics
import org.json.JSONException
import java.io.IOException
import java.util.concurrent.Executor

/**
 * One remote document: shown from the cache at once, fetched again when old, and only while somebody is looking.
 * [fetch] runs on the network thread and returns raw text; [parse] throws JSONException if it is unusable.
 */
class CachedSource<T : Any>(
    private val name: String,
    private val prefs: () -> SharedPreferences,
    private val network: Executor,
    private val maxAgeMs: Long,
    private val fetch: (key: String) -> String,
    private val parse: (String) -> T,
) {
    private val main = Handler(Looper.getMainLooper())
    private var key = ""
    private var busy = false
    private var lastAttempt = 0L
    var onChange: () -> Unit = {}
    var value: T? = null
        private set
    var fetchedAt = 0L
        private set

    /** The last attempt failed; [value] may still hold older data. */
    var failed = false
        private set

    /** [newKey] identifies what is wanted, such as a city or a user. Changing it drops the old value. */
    fun refresh(newKey: String, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (newKey != key) {
            key = newKey
            value = null
            fetchedAt = 0
            lastAttempt = 0
            failed = false
            busy = false
        }
        val fresh = value != null && now - fetchedAt in 0 until maxAgeMs
        val waiting = now - lastAttempt in 0 until RETRY_MS
        if (busy || !force && (fresh || waiting)) return
        busy = true
        lastAttempt = now
        network.execute { load(newKey, force) }
    }

    private fun load(wanted: String, force: Boolean) {
        val stored = prefs()
        val storedAt = stored.getLong("$name.time", 0)
        if (value == null && stored.getString("$name.key", null) == wanted) {
            read(stored.getString("$name.text", null))?.let { cached -> main.post { publish(wanted, cached, storedAt, failed = false, done = false) } }
            if (!force && System.currentTimeMillis() - storedAt in 0 until maxAgeMs) {
                main.post { if (wanted == key) busy = false }
                return
            }
        }
        val text = try {
            Diagnostics.time("$name.fetch") { fetch(wanted) }
        } catch (e: IOException) {
            Log.w("Glance", "$name could not be fetched: ${e.javaClass.simpleName} ${(e as? HttpFailure)?.status ?: ""}")
            Diagnostics.problem("$name.fetch" + ((e as? HttpFailure)?.let { " HTTP ${it.status}" } ?: " ${e.javaClass.simpleName}"))
            null
        } catch (_: JSONException) {
            null
        }
        val parsed = read(text)
        val now = System.currentTimeMillis()
        if (parsed != null) {
            stored.edit().putString("$name.key", wanted).putString("$name.text", text).putLong("$name.time", now).apply()
        }
        main.post { publish(wanted, parsed, now, failed = parsed == null, done = true) }
    }

    private fun read(text: String?): T? = try {
        text?.let(parse)
    } catch (e: JSONException) {
        Log.w("Glance", "$name sent something unexpected")
        Diagnostics.problem("$name.parse")
        null
    }

    private fun publish(from: String, next: T?, time: Long, failed: Boolean, done: Boolean) {
        if (from != key) return // The city or user changed while this was on its way.
        if (done) busy = false
        this.failed = failed
        if (next != null) {
            value = next
            fetchedAt = time
        }
        onChange()
    }

    private companion object {
        const val RETRY_MS = 60_000L
    }
}
