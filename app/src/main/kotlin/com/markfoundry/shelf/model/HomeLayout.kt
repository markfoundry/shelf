package com.markfoundry.shelf.model

/** Where an icon sits on home: a dock slot or a slot on a page. Indices are positions in the ordered list. */
sealed interface Slot {
    val index: Int

    data class Dock(override val index: Int) : Slot
    data class Page(val page: Int, override val index: Int) : Slot
}

/**
 * The home screen as ordered lists: a dock of up to [DOCK_MAX] apps and pages of up to cols x rows apps.
 * Flow layout like iOS: a page has no gaps, icons pack in reading order. Immutable; every op returns a new layout.
 */
data class HomeLayout(
    val dock: List<AppKey> = emptyList(),
    val pages: List<List<AppKey>> = listOf(emptyList()),
    val cols: Int = COLS,
    val rows: Int = ROWS,
) {
    val perPage: Int get() = cols * rows
    val dockFull: Boolean get() = dock.size >= DOCK_MAX

    val keys: Set<AppKey> get() = (dock + pages.flatten()).toSet()

    operator fun contains(key: AppKey): Boolean = key in dock || pages.any { key in it }

    fun locate(key: AppKey): Slot? {
        dock.indexOf(key).takeIf { it >= 0 }?.let { return Slot.Dock(it) }
        for ((p, list) in pages.withIndex()) list.indexOf(key).takeIf { it >= 0 }?.let { return Slot.Page(p, it) }
        return null
    }

    /** Takes [key] out. Pages are kept, even when they end up empty (see [cleanup]). */
    fun remove(key: AppKey): HomeLayout =
        if (key !in this) this else copy(dock = dock - key, pages = pages.map { it - key })

    /**
     * Puts [key] at [slot] (it must not be on home yet). The index is clamped to the list. A page index past the
     * last page adds a page at the end. A full page pushes its last icon to the next page, and so on.
     * Returns null when the dock is full.
     */
    fun insert(key: AppKey, slot: Slot): HomeLayout? {
        require(key !in this) { "already on home: $key" }
        return when (slot) {
            is Slot.Dock -> {
                if (dockFull) return null
                val d = dock.toMutableList()
                d.add(slot.index.coerceIn(0, d.size), key)
                copy(dock = d)
            }
            is Slot.Page -> {
                val ps = pages.map { it.toMutableList() }.toMutableList()
                val p = slot.page.coerceIn(0, ps.size)
                if (p == ps.size) ps += mutableListOf<AppKey>()
                ps[p].add(slot.index.coerceIn(0, ps[p].size), key)
                copy(pages = cascade(ps, perPage))
            }
        }
    }

    /**
     * Drag and drop: takes [key] out, then inserts it at [to]. [to] counts positions in the list without [key],
     * the same way the drag preview does. A drop on a full dock changes nothing. Empty pages are cleaned up.
     */
    fun move(key: AppKey, to: Slot): HomeLayout {
        val without = remove(key)
        val placed = without.insert(key, to) ?: return this
        return placed.cleanup()
    }

    /**
     * The views skip entries whose app is not loaded (a paused profile). A drop at [shown] counts only the shown
     * icons; this turns it into a slot of the full list: before the shown icon that sits there, or at the end.
     */
    fun fullSlot(key: AppKey, shown: Slot, isShown: (AppKey) -> Boolean): Slot {
        val list = when (shown) {
            is Slot.Dock -> dock
            is Slot.Page -> pages.getOrNull(shown.page) ?: return shown
        } - key
        val visible = list.filter(isShown)
        val index = shown.index.coerceAtLeast(0)
        val full = if (index < visible.size) list.indexOf(visible[index]) else list.size
        return when (shown) {
            is Slot.Dock -> Slot.Dock(full)
            is Slot.Page -> Slot.Page(shown.page, full)
        }
    }

    /** "Add to Home": the end of the last page, or a new page when it is full. No change if already on home. */
    fun append(key: AppKey): HomeLayout {
        if (key in this) return this
        val last = pages.lastIndex
        return if (last >= 0 && pages[last].size < perPage) insert(key, Slot.Page(last, pages[last].size))!!
        else insert(key, Slot.Page(pages.size, 0))!!
    }

    /** Drops every key of [packageName] in the profile [userSerial] (an uninstall), then cleans up. */
    fun removePackage(packageName: String, userSerial: Long): HomeLayout =
        retain { !(it.packageName == packageName && it.userSerial == userSerial) }

    /** Keeps only the keys [keep] accepts, then cleans up. */
    fun retain(keep: (AppKey) -> Boolean): HomeLayout {
        val d = dock.filter(keep)
        val ps = pages.map { it.filter(keep) }
        if (d.size == dock.size && ps.sumOf { it.size } == pages.sumOf { it.size }) return this
        return copy(dock = d, pages = ps).cleanup()
    }

    /** Removes empty pages, except page 1. There is always at least one page. */
    fun cleanup(): HomeLayout {
        val first = pages.firstOrNull() ?: emptyList()
        val rest = pages.drop(1).filter { it.isNotEmpty() }
        val ps = listOf(first) + rest
        return if (ps == pages) this else copy(pages = ps)
    }

    /**
     * Makes any layout valid: drops duplicates (first one wins), moves dock extras to the end of the last page,
     * cascades full pages, cleans up. Used after decoding a file.
     */
    fun normalized(): HomeLayout {
        val seen = HashSet<AppKey>()
        val d = dock.filter { seen.add(it) }
        val ps = pages.map { p -> p.filter { seen.add(it) }.toMutableList() }.toMutableList()
        if (ps.isEmpty()) ps += mutableListOf<AppKey>()
        val keepDock = d.take(DOCK_MAX)
        ps.last().addAll(d.drop(DOCK_MAX))
        return copy(dock = keepDock, pages = cascade(ps, perPage)).cleanup()
    }

    companion object {
        const val COLS = 4
        const val ROWS = 6
        const val DOCK_MAX = 4

        /** A full page pushes its last icons to the front of the next page, creating pages as needed. */
        private fun cascade(ps: MutableList<MutableList<AppKey>>, perPage: Int): List<List<AppKey>> {
            var i = 0
            while (i < ps.size) {
                val page = ps[i]
                if (page.size > perPage) {
                    if (i + 1 == ps.size) ps += mutableListOf<AppKey>()
                    val spill = page.subList(perPage, page.size)
                    ps[i + 1].addAll(0, spill)
                    spill.clear()
                }
                i++
            }
            return ps.map { it.toList() }
        }
    }
}
