package at.mtr.sewfar.domain

import java.text.Normalizer
import java.util.Locale

/** Case- and accent-insensitive matching for search fields ("nah" finds "Näh", "strasse" finds "Straße"). */
object SearchText {
    private val marks = Regex("\\p{Mn}+")

    fun fold(text: String): String =
        marks.replace(Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD), "").replace("ß", "ss")

    /** True if every word of [query] occurs in one of [fields]. A blank query matches everything. */
    fun matches(query: String, fields: List<String>): Boolean = everyWord(query, fields) { word, text -> word in text }

    /** The [items] that match, those where every typed word begins a word first (SPEC 4.4), else in the given order. */
    fun <T> search(query: String, items: List<T>, fieldsOf: (T) -> List<String>): List<T> {
        val (first, rest) = items.filter { matches(query, fieldsOf(it)) }.partition { item ->
            everyWord(query, fieldsOf(item)) { word, text -> Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(word)).containsMatchIn(text) }
        }
        return first + rest
    }

    private fun everyWord(query: String, fields: List<String>, found: (word: String, text: String) -> Boolean): Boolean {
        val words = fold(query).split(' ').filter { it.isNotBlank() }
        if (words.isEmpty()) return true
        val text = fields.joinToString("\n") { fold(it) }
        return words.all { found(it, text) }
    }
}
