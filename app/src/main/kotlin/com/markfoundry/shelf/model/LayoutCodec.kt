package com.markfoundry.shelf.model

/**
 * layout.txt, tab separated:
 * ```
 * v1
 * grid	4	6
 * d	<appkey>          dock, in order
 * h	<page>	<appkey>  pages, in order
 * ```
 * [decode] throws IllegalArgumentException (only that) on an unknown version or a bad line, so the caller can set
 * the file aside and start fresh.
 */
object LayoutCodec {
    const val HEADER = "v1"

    fun encode(l: HomeLayout): String = buildString {
        append(HEADER).append('\n')
        append("grid\t").append(l.cols).append('\t').append(l.rows).append('\n')
        for (k in l.dock) append("d\t").append(k.flat()).append('\n')
        for ((p, list) in l.pages.withIndex()) for (k in list) append("h\t").append(p).append('\t').append(k.flat()).append('\n')
    }

    /** Null for an empty file. Sparse or unordered page numbers are compacted; duplicate keys keep the first. */
    fun decode(text: String): HomeLayout? {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        require(lines[0] == HEADER) { "layout: unknown version '${lines[0].take(20)}'" }
        val dock = ArrayList<AppKey>()
        val pages = java.util.TreeMap<Int, MutableList<AppKey>>()
        for ((i, line) in lines.withIndex().drop(1)) {
            val f = line.split('\t').map { it.trim() }
            val n = i + 1
            when (f[0]) {
                // Written for readers. Shelf always lays out 4 x 6, so another grid just reflows.
                "grid" -> require(f.size == 3 && f[1].toIntOrNull() != null && f[2].toIntOrNull() != null) { "layout: bad grid line $n" }
                "d" -> {
                    require(f.size == 2) { "layout: bad dock line $n" }
                    dock += key(f[1], n)
                }
                "h" -> {
                    require(f.size == 3) { "layout: bad page line $n" }
                    val p = f[1].toIntOrNull()?.takeIf { it >= 0 } ?: throw IllegalArgumentException("layout: bad page number on line $n")
                    pages.getOrPut(p) { ArrayList() } += key(f[2], n)
                }
                else -> throw IllegalArgumentException("layout: unknown line kind on line $n")
            }
        }
        val list = pages.values.map { it.toList() }.ifEmpty { listOf(emptyList()) }
        return HomeLayout(dock, list).normalized()
    }

    private fun key(s: String, line: Int): AppKey = AppKey.parse(s) ?: throw IllegalArgumentException("layout: bad app key on line $line")
}
