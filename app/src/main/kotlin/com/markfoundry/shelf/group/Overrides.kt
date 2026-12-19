package com.markfoundry.shelf.group

/**
 * The owner's category choices, keyed by package name (so every profile follows).
 * File form (overrides.txt): first line "v1", then "p<TAB>package<TAB>category" lines, sorted by package.
 */
class Overrides(val byPackage: Map<String, Category> = emptyMap()) {
    operator fun get(pkg: String): Category? = byPackage[pkg]

    fun with(pkg: String, category: Category) = Overrides(byPackage + (pkg to category))

    /** "Reset to automatic". */
    fun without(pkg: String) = Overrides(byPackage - pkg)

    fun encode(): String = buildString {
        append(HEADER).append('\n')
        for ((pkg, cat) in byPackage.toSortedMap()) append("p\t").append(pkg).append('\t').append(cat.id).append('\n')
    }

    override fun equals(other: Any?) = other is Overrides && other.byPackage == byPackage
    override fun hashCode() = byPackage.hashCode()

    companion object {
        const val HEADER = "v1"

        /**
         * Throws IllegalArgumentException on an unknown version, so the caller can set the file aside. A bad line is
         * skipped: one broken line must not cost every other choice the owner made.
         */
        fun decode(text: String): Overrides {
            val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
            if (lines.isEmpty()) return Overrides()
            require(lines[0] == HEADER) { "overrides: unknown version '${lines[0].take(20)}'" }
            val map = LinkedHashMap<String, Category>()
            for (line in lines.drop(1)) {
                val f = line.split(Regex("[ \t]+"))
                val cat = f.getOrNull(2)?.let { Category.fromId(it) }
                if (f.size == 3 && f[0] == "p" && f[1].isNotEmpty() && cat != null) map[f[1]] = cat
            }
            return Overrides(map)
        }
    }
}
