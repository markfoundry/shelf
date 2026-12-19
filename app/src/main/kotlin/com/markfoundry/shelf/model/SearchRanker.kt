package com.markfoundry.shelf.model

import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** A to Z sections and live search over the app list. */
object SearchRanker {
    /** Match strength, lower is better. */
    private const val STARTS = 0
    private const val WORD_STARTS = 1
    private const val CONTAINS = 2
    private const val PACKAGE = 3

    /**
     * Label starts with the query, then a word in the label starts with it, then the label contains it, then the
     * package contains it. Ties by score, then label. An empty query returns nothing.
     */
    fun rank(apps: List<AppEntry>, query: String, scores: Map<AppKey, Double>, collator: Collator = collator()): List<AppEntry> {
        val q = fold(query.trim())
        if (q.isEmpty()) return emptyList()
        val hits = ArrayList<Pair<Int, AppEntry>>()
        for (a in apps) {
            val label = fold(a.label)
            val level = when {
                label.startsWith(q) -> STARTS
                label.split(Regex("[^\\p{L}\\p{M}\\p{N}]+")).any { it.startsWith(q) } -> WORD_STARTS
                label.contains(q) -> CONTAINS
                a.key.packageName.lowercase(Locale.ROOT).contains(q) -> PACKAGE
                else -> continue
            }
            hits += level to a
        }
        return hits.sortedWith(
            compareBy<Pair<Int, AppEntry>> { it.first }
                .thenByDescending { scores[it.second.key] ?: 0.0 }
                .thenComparator { x, y -> collator.compare(x.second.label, y.second.label) }
                .thenBy { it.second.key.packageName }
                .thenBy { it.second.key.userSerial },
        ).map { it.second }
    }

    /**
     * The A to Z order: labels under "#" (digits, other scripts) last, as the index strip shows them, then label by
     * collator, then package, then profile.
     */
    fun azOrder(apps: List<AppEntry>, collator: Collator = collator()): List<AppEntry> =
        apps.sortedWith { x, y ->
            hashLast(x.label, y.label).takeIf { it != 0 }
                ?: collator.compare(x.label, y.label).takeIf { it != 0 }
                ?: x.key.packageName.compareTo(y.key.packageName).takeIf { it != 0 }
                ?: x.key.userSerial.compareTo(y.key.userSerial)
        }

    /**
     * Labels under "#" (punctuation, emoji, digits, other scripts) after A to Z, the same on every screen: A to Z,
     * the Categories list, and folders where the scores tie.
     */
    fun hashLast(x: String, y: String): Int = (section(x) == "#").compareTo(section(y) == "#")

    /** Section letter for the A to Z list: A to Z after removing accents, "#" for everything else. */
    fun section(label: String): String {
        // The first few chars are enough for the first letter (a base char and its accents).
        val c = fold(label.trimStart().take(4)).firstOrNull() ?: return "#"
        return if (c in 'a'..'z') c.uppercaseChar().toString() else "#"
    }

    fun collator(locale: Locale = Locale.getDefault()): Collator = Collator.getInstance(locale).apply { strength = Collator.PRIMARY }

    /** Lower case without accents, so "e" finds "Ecole" with an accent. */
    fun fold(s: String): String =
        Normalizer.normalize(s, Normalizer.Form.NFD).replace(MARKS, "").lowercase(Locale.ROOT)

    private val MARKS = Regex("\\p{Mn}+")
}
