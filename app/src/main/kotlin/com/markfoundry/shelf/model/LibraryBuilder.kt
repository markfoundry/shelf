package com.markfoundry.shelf.model

import com.markfoundry.shelf.group.Category
import java.text.Collator
import java.util.TimeZone

/** One Library tile. [apps] is the full ordered list (the panel); [big] and [cluster] are what the tile draws. */
data class Tile(val id: String, val title: String, val kind: Kind, val apps: List<AppEntry>) {
    enum class Kind { SUGGESTIONS, RECENT, WORK, CATEGORY }

    /** Up to 4 apps: all big. 5 or more: 3 big plus a mini cluster of the next 4. Suggestions: always 4 big. */
    val big: List<AppEntry> get() = if (kind == Kind.SUGGESTIONS || apps.size <= 4) apps.take(4) else apps.take(3)
    val cluster: List<AppEntry> get() = if (kind == Kind.SUGGESTIONS || apps.size <= 4) emptyList() else apps.subList(3, minOf(7, apps.size))

    /** Suggestions never opens a panel. */
    val expandable: Boolean get() = kind != Kind.SUGGESTIONS
}

/** What the Library page renders. [az] is every app in A to Z order. */
data class LibraryState(val tiles: List<Tile>, val az: List<AppEntry>) {
    companion object {
        val EMPTY = LibraryState(emptyList(), emptyList())
    }
}

/**
 * Settings that shape the Library. [seed] is the ordered package list from assets/seed.txt (alternatives on one
 * line). [minFolder]: a personal category tile with fewer apps folds into Other (1 = never; the app default is 2,
 * from Settings).
 */
data class LibraryOptions(
    val orderByUse: Boolean = true,
    val mergeFinance: Boolean = false,
    val dock: Set<AppKey> = emptySet(),
    val seed: List<List<String>> = emptyList(),
    val minFolder: Int = 1,
)

/** Tiles and their order. Pure and deterministic: same input, same output. */
object LibraryBuilder {
    const val SUGGESTION_COUNT = 4
    const val RECENT_COUNT = 12
    const val SUGGESTION_THROTTLE_MS = 10 * 60_000L
    const val ORDER_RESET_HOUR = 4
    private const val HOUR_MS = 3_600_000L
    private const val DAY_MS = 86_400_000L

    /**
     * Builds the tiles: Suggestions, Recently Added, Work, then the categories, Other last. Work apps (any non-owner
     * profile) live only in the Work tile, A to Z; Suggestions, Recently Added and the categories are personal.
     * Personal category tiles smaller than [LibraryOptions.minFolder] fold into Other. The A to Z list has everyone.
     * [suggestions] and [categoryOrder] come from the caller's caches (see [suggestions], [categoryOrder],
     * [suggestionsRefresh], [orderDue]) so tiles do not jump while the Library is on screen.
     */
    fun build(
        apps: List<AppEntry>,
        scores: Map<AppKey, Double>,
        options: LibraryOptions,
        suggestions: List<AppKey>,
        categoryOrder: List<Category>,
        collator: Collator = SearchRanker.collator(),
    ): LibraryState {
        val apps = OwnApps.strip(apps)
        val cmp = comparator(scores, collator)
        val byKey = apps.associateBy { it.key }
        val personal = apps.filter { !it.isWork }
        val work = apps.filter { it.isWork }
        val tiles = ArrayList<Tile>()
        val sugg = suggestions.mapNotNull { byKey[it] }.filter { !it.isWork }
        if (sugg.isNotEmpty()) tiles += Tile("suggestions", "Suggestions", Tile.Kind.SUGGESTIONS, sugg)
        val recent = recentlyAdded(personal, cmp)
        if (recent.isNotEmpty()) tiles += Tile("recent", "Recently Added", Tile.Kind.RECENT, recent)
        if (work.isNotEmpty()) tiles += Tile(WORK_ID, WORK_TITLE, Tile.Kind.WORK, SearchRanker.azOrder(work, collator))
        val groups = fold(personal.groupBy { tileCategory(it.category, options.mergeFinance) }, options.minFolder)
        val order = (categoryOrder + Category.entries).distinct().filter { it != Category.OTHER } + Category.OTHER
        for (cat in order) {
            val members = groups[cat] ?: continue
            val title = if (cat == Category.PRODUCTIVITY && options.mergeFinance) Category.MERGED_TITLE else cat.title
            tiles += Tile(cat.id, title, Tile.Kind.CATEGORY, members.sortedWith(cmp))
        }
        return LibraryState(tiles, SearchRanker.azOrder(apps, collator))
    }

    /**
     * Category tiles with fewer than [min] apps move into Other (never Other itself). The apps keep their category.
     * A tile holding an app the owner put there by hand never folds: the choice must show where he put it.
     */
    fun fold(groups: Map<Category, List<AppEntry>>, min: Int): Map<Category, List<AppEntry>> {
        if (min <= 1) return groups
        val out = LinkedHashMap<Category, List<AppEntry>>()
        val folded = ArrayList<AppEntry>()
        for ((c, members) in groups) {
            if (c != Category.OTHER && members.size < min && members.none { it.isOverride }) folded += members else out[c] = members
        }
        if (folded.isNotEmpty()) out[Category.OTHER] = (out[Category.OTHER] ?: emptyList()) + folded
        return out
    }

    /**
     * Score descending, then "#" labels last (as in A to Z), then label by collator, then package, then profile, then
     * class. Used for tiles and panels.
     */
    fun comparator(scores: Map<AppKey, Double>, collator: Collator): Comparator<AppEntry> = Comparator { x, y ->
        (scores[y.key] ?: 0.0).compareTo(scores[x.key] ?: 0.0).takeIf { it != 0 }
            ?: SearchRanker.hashLast(x.label, y.label).takeIf { it != 0 }
            ?: collator.compare(x.label, y.label).takeIf { it != 0 }
            ?: x.key.packageName.compareTo(y.key.packageName).takeIf { it != 0 }
            ?: x.key.userSerial.compareTo(y.key.userSerial).takeIf { it != 0 }
            ?: x.key.className.compareTo(y.key.className)
    }

    /** The 12 newest personal non-system apps, newest first. */
    fun recentlyAdded(apps: List<AppEntry>, cmp: Comparator<AppEntry>): List<AppEntry> =
        apps.filter { !it.isSystem && !it.isWork }
            .sortedWith(compareByDescending<AppEntry> { it.firstInstallTime }.then(cmp))
            .take(RECENT_COUNT)

    /**
     * Top 4 personal apps by score, leaving out dock and paused apps. Fewer than 4 scored apps: fill from the seed
     * order, then alphabetically.
     */
    fun suggestions(apps: List<AppEntry>, scores: Map<AppKey, Double>, options: LibraryOptions, collator: Collator = SearchRanker.collator()): List<AppKey> {
        val pool = OwnApps.strip(apps).filter { it.key !in options.dock && !it.isPaused && !it.isWork }
        val out = LinkedHashSet<AppKey>()
        pool.filter { (scores[it.key] ?: 0.0) > 0.0 }.sortedWith(comparator(scores, collator)).take(SUGGESTION_COUNT).forEach { out += it.key }
        if (out.size < SUGGESTION_COUNT) {
            val byPkg = pool.filter { !it.isWork }.groupBy { it.key.packageName }
            for (alternatives in options.seed) {
                if (out.size >= SUGGESTION_COUNT) break
                val pick = alternatives.firstNotNullOfOrNull { byPkg[it]?.firstOrNull { e -> e.key !in out } } ?: continue
                out += pick.key
            }
        }
        if (out.size < SUGGESTION_COUNT) {
            for (e in SearchRanker.azOrder(pool, collator)) {
                if (out.size >= SUGGESTION_COUNT) break
                out += e.key
            }
        }
        return out.toList()
    }

    /** Suggestions are recomputed at most once per 10 minutes (and never while the Library is on screen). */
    fun suggestionsDue(lastAt: Long, now: Long): Boolean = lastAt <= 0L || now - lastAt >= SUGGESTION_THROTTLE_MS || now < lastAt

    /**
     * Whether to recompute Suggestions now. One of them is gone (uninstalled): yes, even on screen, or the tile
     * shows a hole. Otherwise never while the Library is on screen; when hidden, if forced, empty or due.
     */
    fun suggestionsRefresh(onScreen: Boolean, force: Boolean, current: List<AppKey>, present: Set<AppKey>, lastAt: Long, now: Long): Boolean {
        if (current.any { it !in present }) return true
        if (onScreen) return false
        return force || current.isEmpty() || suggestionsDue(lastAt, now)
    }

    /** "By use": categories by the sum of member scores, ties and "Fixed" mode by the declared order, other last. */
    fun categoryOrder(apps: List<AppEntry>, scores: Map<AppKey, Double>, options: LibraryOptions): List<Category> {
        val fixed = Category.entries.filter { it != Category.OTHER }
        if (!options.orderByUse) return fixed + Category.OTHER
        val sums = HashMap<Category, Double>()
        for (a in apps) {
            if (a.isWork) continue
            val c = tileCategory(a.category, options.mergeFinance)
            sums[c] = (sums[c] ?: 0.0) + (scores[a.key] ?: 0.0)
        }
        return fixed.sortedWith(compareByDescending<Category> { sums[it] ?: 0.0 }.thenBy { it.ordinal }) + Category.OTHER
    }

    /** The category order is cached for a day: recompute on the first open after 04:00 local time. */
    fun orderDue(lastAt: Long, now: Long, tz: TimeZone): Boolean {
        if (lastAt <= 0L || now < lastAt) return true
        return resetMark(now, tz) > lastAt
    }

    /** The most recent 04:00 local time at or before [now]. */
    fun resetMark(now: Long, tz: TimeZone): Long {
        val local = now + tz.getOffset(now)
        val dayStart = local - ((local % DAY_MS) + DAY_MS) % DAY_MS
        var mark = dayStart + ORDER_RESET_HOUR * HOUR_MS
        if (mark > local) mark -= DAY_MS
        return mark - tz.getOffset(now)
    }

    private fun tileCategory(c: Category, merge: Boolean) = if (merge && c == Category.FINANCE) Category.PRODUCTIVITY else c

    const val WORK_ID = "work"
    const val WORK_TITLE = "Work"
}
