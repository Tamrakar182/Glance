package com.manjul.glance.feature.notes

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.util.concurrent.Executor

data class Note(val id: Long, val text: String)

object Notes {
    const val MAX = 30

    fun encode(notes: List<Note>): String =
        JSONArray(notes.map { JSONObject().put("id", it.id).put("text", it.text) }).toString()

    /** Null when the text is damaged, so it can be kept aside instead of overwritten. */
    fun decode(text: String): List<Note>? = try {
        val array = JSONArray(text)
        (0 until array.length()).map { array.getJSONObject(it).let { o -> Note(o.getLong("id"), o.getString("text")) } }
    } catch (_: JSONException) {
        null
    }
}

/** A few temporary notes pinned to the dashboard, newest first. They never leave the phone unless shared. */
@SuppressLint("ApplySharedPref")
class NotesStore(context: Context, private val io: Executor) {
    private val prefs by lazy { context.getSharedPreferences("notes", Context.MODE_PRIVATE) }
    private val pending = ArrayList<(List<Note>) -> List<Note>>()
    private var loaded = false
    var onChange: () -> Unit = {}
    var notes: List<Note> = emptyList()
        private set

    init {
        val main = Handler(Looper.getMainLooper())
        io.execute {
            val text = prefs.getString(KEY, null)
            val stored = text?.let(Notes::decode)
            if (text != null && stored == null) prefs.edit().putString(KEY_REJECTED, text).commit()
            main.post {
                notes = stored.orEmpty()
                loaded = true
                for (change in pending) update(change)
                pending.clear()
                onChange()
            }
        }
    }

    /** False when the pad is full; nothing old is dropped to make room. */
    fun add(text: String): Boolean {
        if (notes.size >= Notes.MAX) return false
        update { listOf(Note(System.currentTimeMillis(), text)) + it }
        return true
    }

    fun edit(id: Long, text: String) = update { list -> list.map { if (it.id == id) it.copy(text = text) else it } }

    fun delete(id: Long) = update { list -> list.filter { it.id != id } }

    private fun update(change: (List<Note>) -> List<Note>) {
        if (!loaded) {
            pending += change
            return
        }
        val next = change(notes)
        notes = next
        io.execute { prefs.edit().putString(KEY, Notes.encode(next)).commit() }
        onChange()
    }

    private companion object {
        const val KEY = "notes"
        const val KEY_REJECTED = "notes_rejected"
    }
}
