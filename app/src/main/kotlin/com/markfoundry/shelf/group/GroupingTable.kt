package com.markfoundry.shelf.group

/** A table.txt line was wrong. [errors] are "line N: what" strings. */
class TableException(val errors: List<String>) : IllegalArgumentException(errors.joinToString("; "))

/**
 * The bundled grouping table: exact packages (p), package prefixes (x) and keyword lists (k).
 * Parse with [GroupingTable.parse]; the format is documented at the top of assets/grouping/table.txt.
 */
class GroupingTable(
    val version: Int,
    val exact: Map<String, Category>,
    prefixes: Map<String, Category>,
    val keywords: Map<Category, List<String>>,
) {
    /** Longest first, so the first hit is the longest match. */
    val prefixes: List<Pair<String, Category>> = prefixes.entries.map { it.key to it.value }.sortedByDescending { it.first.length }

    private val wholeWords: Map<Category, Set<String>> =
        keywords.mapValues { (_, ws) -> ws.filterNot { it.endsWith("*") }.toSet() }
    private val prefixWords: Map<Category, List<String>> =
        keywords.mapValues { (_, ws) -> ws.filter { it.endsWith("*") }.map { it.dropLast(1) } }

    fun prefixMatch(pkg: String): Pair<String, Category>? = prefixes.firstOrNull { pkg.startsWith(it.first) }

    /** The keyword of [category] that [token] matches, or null. */
    fun keywordHit(category: Category, token: String): String? {
        if (token in (wholeWords[category] ?: emptySet())) return token
        val p = prefixWords[category]?.firstOrNull { token.startsWith(it) } ?: return null
        return "$p*"
    }

    companion object {
        val EMPTY = GroupingTable(0, emptyMap(), emptyMap(), emptyMap())

        fun parse(text: String): GroupingTable {
            val errors = ArrayList<String>()
            var version: Int? = null
            var versionLines = 0
            val exact = LinkedHashMap<String, Category>()
            val prefixes = LinkedHashMap<String, Category>()
            val keywords = LinkedHashMap<Category, MutableList<String>>()
            text.lineSequence().forEachIndexed { i, raw ->
                val n = i + 1
                val line = raw.substringBefore('#').trim()
                if (line.isEmpty()) return@forEachIndexed
                val f = line.split(Regex("[ \t]+"))
                when (f[0]) {
                    "version" -> {
                        versionLines++
                        val v = f.getOrNull(1)?.toIntOrNull()
                        when {
                            f.size != 2 || v == null -> errors += "line $n: version needs one number"
                            versionLines > 1 -> errors += "line $n: second version line"
                            else -> version = v
                        }
                    }
                    "p", "x" -> {
                        if (f.size != 3) {
                            errors += "line $n: ${f[0]} needs a package and a category"
                            return@forEachIndexed
                        }
                        val cat = Category.fromId(f[2])
                        val map = if (f[0] == "p") exact else prefixes
                        when {
                            cat == null -> errors += "line $n: unknown category '${f[2]}'"
                            f[1] in map -> errors += "line $n: duplicate ${f[0]} key '${f[1]}'"
                            else -> map[f[1]] = cat
                        }
                    }
                    "k" -> {
                        val cat = f.getOrNull(1)?.let { Category.fromId(it) }
                        when {
                            f.size < 3 -> errors += "line $n: k needs a category and at least one word"
                            cat == null -> errors += "line $n: unknown category '${f[1]}'"
                            // A bare "*" (or "**") would match every word of every app.
                            f.drop(2).any { it.trimEnd('*').isEmpty() } -> errors += "line $n: a keyword needs letters before '*'"
                            else -> keywords.getOrPut(cat) { ArrayList() }.addAll(f.drop(2).map { it.lowercase() })
                        }
                    }
                    else -> errors += "line $n: unknown kind '${f[0]}'"
                }
            }
            if (versionLines == 0) errors += "no version line"
            if (errors.isNotEmpty()) throw TableException(errors)
            return GroupingTable(version!!, exact, prefixes, keywords)
        }
    }
}
