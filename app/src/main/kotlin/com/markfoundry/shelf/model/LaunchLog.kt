package com.markfoundry.shelf.model

/** One launch made through Shelf. */
data class Launch(val time: Long, val key: AppKey)

/**
 * launches.txt: first line "v1", then "epochMs<TAB>appkey" lines, appended in time order.
 * Past [MAX_LINES] lines it is rewritten with the newest [KEEP_LINES].
 */
object LaunchLog {
    const val HEADER = "v1"
    const val MAX_LINES = 4000
    const val KEEP_LINES = 3000

    /** Bad lines are skipped; a wrong header throws so the caller can set the file aside. */
    fun decode(text: String): List<Launch> {
        val lines = text.lines()
        val first = lines.firstOrNull { it.isNotBlank() } ?: return emptyList()
        require(first.trim() == HEADER) { "launches: unknown version '$first'" }
        val out = ArrayList<Launch>()
        var headerSeen = false
        for (line in lines) {
            if (line.isBlank()) continue
            if (!headerSeen) {
                headerSeen = true
                continue
            }
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val t = line.substring(0, tab).toLongOrNull() ?: continue
            val k = AppKey.parse(line.substring(tab + 1).trim()) ?: continue
            out += Launch(t, k)
        }
        return out
    }

    fun line(l: Launch): String = "${l.time}\t${l.key.flat()}"

    fun encode(launches: List<Launch>): String = buildString {
        append(HEADER).append('\n')
        for (l in launches) append(line(l)).append('\n')
    }

    fun needsCompaction(lineCount: Int) = lineCount > MAX_LINES

    /** Keeps the newest [KEEP_LINES] by time; equal times keep file order. */
    fun compact(launches: List<Launch>): List<Launch> =
        if (launches.size <= KEEP_LINES) launches else launches.sortedBy { it.time }.takeLast(KEEP_LINES)
}
