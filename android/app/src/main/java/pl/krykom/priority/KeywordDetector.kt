package pl.krykom.priority

import pl.krykom.proto.Priority
import java.text.Normalizer

/**
 * Detects urgent keywords (PL/EN/UK) in a message. Matching ignores case and diacritics,
 * a stem matches the beginning of a word ("rann" -> ranny, ranna, rannych),
 * a stem with a space matches a phrase anywhere ("nie oddycha").
 */
class KeywordDetector(config: String) {
    private val stems: List<String>
    private val phrases: List<String>

    init {
        val all = config.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .flatMap { line -> line.substringAfter(':').split(',').asSequence() }
            .map { normalize(it.trim()) }
            .filter { it.isNotEmpty() }
            .toList()
        stems = all.filter { ' ' !in it }
        phrases = all.filter { ' ' in it }
    }

    data class Hit(val start: Int, val end: Int)

    /** Character ranges of the original text that matched (for highlighting). */
    fun find(text: String): List<Hit> {
        val norm = normalize(text)
        val hits = mutableListOf<Hit>()
        // Normalisation keeps length 1:1 for our alphabet, so indices map back to the original.
        Regex("[\\p{L}\\p{N}]+").findAll(norm).forEach { m ->
            if (stems.any { m.value.startsWith(it) }) hits += Hit(m.range.first, m.range.last + 1)
        }
        phrases.forEach { p ->
            var i = norm.indexOf(p)
            while (i >= 0) { hits += Hit(i, i + p.length); i = norm.indexOf(p, i + 1) }
        }
        return hits.sortedBy { it.start }
    }

    fun isUrgent(text: String) = find(text).isNotEmpty()

    fun priorityFor(text: String) = if (isUrgent(text)) Priority.URGENT else Priority.NORMAL

    companion object {
        fun normalize(s: String): String {
            val sb = StringBuilder(s.length)
            for (ch in s.lowercase()) {
                val c = when (ch) {
                    'ł' -> 'l'
                    else -> Normalizer.normalize(ch.toString(), Normalizer.Form.NFD).firstOrNull() ?: ch
                }
                sb.append(c)
            }
            return sb.toString()
        }
    }
}
