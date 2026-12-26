package com.manjul.glance.feature.drawer

import com.manjul.glance.integration.launcher.AppKey
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** One searchable application. All text work happens once, when the index is built. */
class AppEntry(val key: AppKey, val systemLabel: String, alias: String?) {
    val label: String = alias?.takeIf { it.isNotBlank() } ?: systemLabel
    internal val name = SearchText.of(label)
    internal val originalName = if (label == systemLabel) null else SearchText.of(systemLabel)

    /** Heading used by the drawer: an uppercase letter, or '#' for anything else. */
    val section: String = name.text.firstCodePoint()
        ?.takeIf(Character::isLetter)
        ?.let { String(Character.toChars(Character.toUpperCase(it))) } ?: "#"
}

private fun String.firstCodePoint(): Int? = if (isEmpty()) null else codePointAt(0)

/** Label folded for matching: case and accents removed, separators dropped, word starts remembered. */
internal class SearchText private constructor(val text: String, val wordStarts: BooleanArray) {
    val initials: String = buildString { for (i in text.indices) if (wordStarts[i]) append(text[i]) }

    companion object {
        fun of(raw: String): SearchText {
            val source = Normalizer.normalize(raw, Normalizer.Form.NFD)
            val out = StringBuilder(source.length)
            val starts = ArrayList<Boolean>(source.length)
            var boundary = true
            var previousLower = false
            for (char in source) {
                // Only Latin-style accents are dropped; vowel signs in scripts such as Devanagari carry meaning.
                if (char in '\u0300'..'\u036F') continue
                if (!isSearchable(char)) {
                    boundary = true
                    previousLower = false
                    continue
                }
                val start = boundary || (previousLower && char.isUpperCase())
                for (lower in char.toString().lowercase(Locale.ROOT)) {
                    if (lower in '\u0300'..'\u036F') continue
                    out.append(lower)
                    starts.add(start && (starts.size == out.length - 1))
                }
                previousLower = char.isLowerCase()
                boundary = false
            }
            return SearchText(out.toString(), starts.toBooleanArray())
        }

        private fun isSearchable(char: Char): Boolean = char.isLetterOrDigit() || char.isSurrogate() ||
            when (Character.getType(char).toByte()) {
                Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK -> true
                else -> false
            }
    }
}

/** Immutable, alphabetically sorted snapshot of launchable applications. [extras], such as sets, are found by search and key, but never listed. */
class AppIndex(entries: Collection<AppEntry>, private val extras: List<AppEntry> = emptyList()) {
    val entries: List<AppEntry>
    private val byKey: Map<AppKey, AppEntry> = (entries + extras).associateBy { it.key }

    init {
        val collator = Collator.getInstance()
        this.entries = entries
            .map { it to collator.getCollationKey(it.label) }
            .sortedWith(
                compareBy<Pair<AppEntry, java.text.CollationKey>> { it.first.section == "#" }
                    .thenBy { it.second }
                    .thenBy { it.first.key.encode() },
            )
            .map { it.first }
    }

    operator fun get(key: AppKey): AppEntry? = byKey[key]

    /** [recent] lists recently launched applications, newest first. It only breaks ties within a match tier. */
    fun search(query: String, recent: List<AppKey> = emptyList(), withExtras: Boolean = false): List<AppEntry> {
        val needle = SearchText.of(query).text
        if (needle.isEmpty()) return if (query.isBlank()) entries else emptyList()
        val hits = ArrayList<Hit>()
        // Extras come first, so they win a tie with an app of the same name.
        val searched = if (withExtras) extras + entries else entries
        for ((position, entry) in searched.withIndex()) {
            val own = score(needle, entry.name)
            val original = entry.originalName?.let { score(needle, it) - ORIGINAL_NAME_PENALTY } ?: 0
            val best = maxOf(own, original)
            if (best <= 0) continue
            val rank = recent.indexOf(entry.key)
            val bonus = if (rank in 0 until RECENT_LIMIT) RECENT_LIMIT - rank else 0
            hits += Hit(entry, best + bonus, position)
        }
        hits.sortWith(compareByDescending<Hit> { it.score }.thenBy { it.position })
        return hits.map { it.entry }
    }

    private class Hit(val entry: AppEntry, val score: Int, val position: Int)

    internal companion object {
        const val RECENT_LIMIT = 40
        private const val ORIGINAL_NAME_PENALTY = 45

        fun score(needle: String, name: SearchText): Int {
            val text = name.text
            if (needle.length > text.length) return 0
            if (text == needle) return 1000
            if (text.startsWith(needle)) return 900
            var at = text.indexOf(needle)
            val contained = at >= 0
            while (at >= 0) {
                if (name.wordStarts[at]) return 800
                at = text.indexOf(needle, at + 1)
            }
            if (needle.length > 1 && name.initials.startsWith(needle)) return 700
            if (contained) return 600
            return fuzzy(needle, name)
        }

        /** Ordered subsequence match anchored to a word start; tighter matches score higher. */
        private fun fuzzy(needle: String, name: SearchText): Int {
            if (needle.length < 2) return 0
            var best = 0
            for (start in name.text.indices) {
                if (!name.wordStarts[start] || name.text[start] != needle[0]) continue
                var matched = 1
                var i = start + 1
                while (i < name.text.length && matched < needle.length) {
                    if (name.text[i] == needle[matched]) matched++
                    i++
                }
                if (matched < needle.length) continue
                val gaps = (i - start) - needle.length
                if (gaps <= needle.length * 2) best = maxOf(best, 500 - gaps * 10)
            }
            return best
        }
    }
}
