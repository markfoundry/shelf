package com.markfoundry.shelf.model

import com.markfoundry.shelf.group.Category
import com.markfoundry.shelf.model.TestApps.app
import com.markfoundry.shelf.model.TestApps.apps
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryBuilderTest {
    private val collator = SearchRanker.collator(Locale.ENGLISH)
    private val utc: TimeZone = TimeZone.getTimeZone("UTC")
    private val ist: TimeZone = TimeZone.getTimeZone("Asia/Kolkata")

    private fun build(list: List<AppEntry>, scores: Map<AppKey, Double> = emptyMap(), options: LibraryOptions = LibraryOptions(), suggestions: List<AppKey> = emptyList()) =
        LibraryBuilder.build(list, scores, options, suggestions, LibraryBuilder.categoryOrder(list, scores, options), collator)

    private fun tile(state: LibraryState, id: String) = state.tiles.single { it.id == id }

    // ---- tile slots ----

    @Test fun slotsForOneFourFiveSevenAndThirtyApps() {
        fun t(n: Int) = Tile("x", "X", Tile.Kind.CATEGORY, apps(n, Category.SOCIAL))
        assertEquals(1 to 0, t(1).big.size to t(1).cluster.size)
        assertEquals(4 to 0, t(4).big.size to t(4).cluster.size)
        assertEquals(3 to 2, t(5).big.size to t(5).cluster.size)
        assertEquals(3 to 4, t(7).big.size to t(7).cluster.size)
        val thirty = t(30)
        assertEquals(3 to 4, thirty.big.size to thirty.cluster.size)
        // Big icons are the first three, the cluster the next four, in order.
        assertEquals(thirty.apps.subList(0, 3), thirty.big)
        assertEquals(thirty.apps.subList(3, 7), thirty.cluster)
        assertEquals(30, thirty.apps.size)
        assertTrue(thirty.expandable)
    }

    @Test fun suggestionsAlwaysShowFourBigAndNeverExpand() {
        val s = Tile("suggestions", "Suggestions", Tile.Kind.SUGGESTIONS, apps(6, Category.SOCIAL))
        assertEquals(s.apps.take(4), s.big)
        assertTrue(s.cluster.isEmpty())
        assertFalse(s.expandable)
    }

    // ---- tiles and order ----

    @Test fun emptyCategoriesAreHiddenAndOtherIsLast() {
        val list = listOf(
            app("a.other", category = Category.OTHER), app("a.games", category = Category.GAMES),
            app("a.social", category = Category.SOCIAL), app("a.edu", category = Category.EDUCATION),
        )
        val state = build(list, options = LibraryOptions(orderByUse = false))
        assertEquals(listOf("recent", "social", "games", "education", "other"), state.tiles.map { it.id })
    }

    @Test fun otherStaysLastEvenWhenItIsUsedMost() {
        val o = app("a.other", category = Category.OTHER)
        val g = app("a.games", category = Category.GAMES)
        val state = build(listOf(o, g), scores = mapOf(o.key to 50.0))
        assertEquals("other", state.tiles.last().id)
    }

    @Test fun byUseOrdersCategoriesBySummedScoreWithTiesInFixedOrder() {
        val t1 = app("a.travel", category = Category.TRAVEL)
        val t2 = app("b.travel", category = Category.TRAVEL)
        val h = app("a.health", category = Category.HEALTH)
        val s = app("a.social", category = Category.SOCIAL)
        val e = app("a.edu", category = Category.EDUCATION)
        val scores = mapOf(t1.key to 1.0, t2.key to 1.5, h.key to 2.0)
        val order = LibraryBuilder.categoryOrder(listOf(t1, t2, h, s, e), scores, LibraryOptions())
        // travel 2.5 > health 2.0 > the unscored ones in declared order.
        assertEquals(listOf(Category.TRAVEL, Category.HEALTH, Category.SOCIAL), order.take(3))
        assertTrue(order.indexOf(Category.SOCIAL) < order.indexOf(Category.EDUCATION))
        assertEquals(Category.OTHER, order.last())
        val fixed = LibraryBuilder.categoryOrder(listOf(t1, h), scores, LibraryOptions(orderByUse = false))
        assertEquals(Category.entries.toList(), fixed)
    }

    @Test fun financeMergesIntoProductivityWhenAsked() {
        val list = listOf(app("bank", category = Category.FINANCE), app("mail", category = Category.PRODUCTIVITY))
        val merged = build(list, options = LibraryOptions(mergeFinance = true, orderByUse = false))
        val t = tile(merged, "productivity")
        assertEquals("Productivity & Finance", t.title)
        assertEquals(2, t.apps.size)
        assertTrue(merged.tiles.none { it.id == "finance" })
        val split = build(list, options = LibraryOptions(orderByUse = false))
        assertEquals("Productivity", tile(split, "productivity").title)
        assertEquals(1, tile(split, "finance").apps.size)
    }

    @Test fun insideATileScoreThenLabelThenPackageThenProfile() {
        val a = app("z.one", "Beta", Category.SOCIAL)
        val b = app("a.two", "alpha", Category.SOCIAL)
        val c = app("b.three", "Alpha", Category.SOCIAL)
        val work = app("b.three", "Alpha", Category.SOCIAL, serial = 10)
        val hot = app("m.hot", "Zulu", Category.SOCIAL)
        val list = listOf(a, b, c, work, hot)
        val state = build(list, scores = mapOf(hot.key to 3.0))
        // Zulu first (score), then alpha/Alpha (collator ties broken by package), then Beta. The work copy is in Work.
        assertEquals(listOf(hot, b, c, a), tile(state, "social").apps)
        assertEquals(listOf(work), tile(state, "work").apps)
        // The comparator itself still puts the owner before the work copy on a full tie.
        assertTrue(LibraryBuilder.comparator(emptyMap(), collator).compare(c, work) < 0)
        // Same order whatever the input order (stable and deterministic).
        assertEquals(tile(state, "social").apps, tile(build(list.reversed(), scores = mapOf(hot.key to 3.0)), "social").apps)
    }

    // ---- Recently Added ----

    @Test fun recentlyAddedIsTheTwelveNewestNonSystemAppsNewestFirst() {
        val list = (1..15).map { app("u.app$it", "U$it", installed = it * 1000L) } +
            app("s.newest", "System", installed = 99_000L, system = true)
        val recent = tile(build(list), "recent")
        assertEquals(12, recent.apps.size)
        assertEquals((15 downTo 4).map { "u.app$it" }, recent.apps.map { it.key.packageName })
        assertEquals(Tile.Kind.RECENT, recent.kind)
        assertEquals(3, recent.big.size)
    }

    @Test fun noRecentTileWhenEveryAppIsSystem() {
        val state = build(listOf(app("s.a", system = true, category = Category.UTILITIES)))
        assertNull(state.tiles.firstOrNull { it.id == "recent" })
    }

    // ---- Suggestions ----

    private val seed = listOf(listOf("g.photos", "g.gallery"), listOf("g.store"), listOf("g.settings"), listOf("g.clock"))

    @Test fun suggestionsWithoutDataFollowTheSeedThenTheAlphabet() {
        val list = listOf(app("g.gallery", "Gallery"), app("g.settings", "Settings"), app("x.b", "Bravo"), app("x.a", "Alpha"))
        val keys = LibraryBuilder.suggestions(list, emptyMap(), LibraryOptions(seed = seed), collator)
        // g.photos is missing, so its alternative g.gallery; g.store missing; then Settings; then A to Z fills.
        assertEquals(listOf("g.gallery", "g.settings", "x.a", "x.b"), keys.map { it.packageName })
    }

    @Test fun suggestionsWithDataPutTheTopScoresFirst() {
        val list = (1..6).map { app("x.app$it", "App $it") }
        val scores = mapOf(list[4].key to 5.0, list[1].key to 3.0, list[5].key to 4.0, list[0].key to 1.0, list[2].key to 0.5)
        val keys = LibraryBuilder.suggestions(list, scores, LibraryOptions(), collator)
        assertEquals(listOf("x.app5", "x.app6", "x.app2", "x.app1"), keys.map { it.packageName })
    }

    @Test fun suggestionsSkipDockAndPausedApps() {
        val list = (1..6).map { app("x.app$it", "App $it") } + app("w.paused", "Paused", serial = 10, paused = true)
        val scores = list.associate { it.key to 10.0 - list.indexOf(it) }
        val keys = LibraryBuilder.suggestions(list, scores, LibraryOptions(dock = setOf(list[0].key, list[2].key)), collator)
        assertEquals(listOf("x.app2", "x.app4", "x.app5", "x.app6"), keys.map { it.packageName })
    }

    @Test fun suggestionsTileShowsExactlyTheGivenKeys() {
        val list = (1..6).map { app("x.app$it", "App $it", Category.SOCIAL) }
        val state = build(list, suggestions = list.take(4).map { it.key })
        val s = state.tiles.first()
        assertEquals("suggestions", s.id)
        assertEquals(list.take(4), s.apps)
    }

    @Test fun suggestionsAreThrottledToTenMinutes() {
        val t0 = 1_000_000L
        assertTrue(LibraryBuilder.suggestionsDue(0L, t0))
        assertFalse(LibraryBuilder.suggestionsDue(t0, t0 + 9 * 60_000L))
        assertTrue(LibraryBuilder.suggestionsDue(t0, t0 + 10 * 60_000L))
        // Clock moved backwards: recompute.
        assertTrue(LibraryBuilder.suggestionsDue(t0, t0 - 1))
    }

    @Test fun timeOfDayBoostDoublesLaunchesNearTheSameHour() {
        val a = app("x.morning")
        val b = app("x.evening")
        val day = 86_400_000L
        val now = 10 * day + 9 * 3_600_000L // 09:00 UTC
        // Both launched once, three days ago: a at 08:00 (within 90 min), b at 20:00.
        val launches = listOf(Launch(now - 3 * day - 3_600_000L, a.key), Launch(now - 3 * day + 11 * 3_600_000L, b.key))
        val s = UsageScorer.scores(launches, now, utc)
        assertEquals(2.0 * Math.pow(0.5, (3 * 24 + 1) / 72.0), s[a.key]!!, 1e-9)
        assertEquals(1.0 * Math.pow(0.5, (3 * 24 - 11) / 72.0), s[b.key]!!, 1e-9)
        assertTrue("older but boosted wins", s[a.key]!! > s[b.key]!!)
        val keys = LibraryBuilder.suggestions(listOf(b, a), s, LibraryOptions(), collator)
        assertEquals(a.key, keys.first())
    }

    // ---- daily order cache ----

    @Test fun categoryOrderRefreshesOnceADayAfterFourAm() {
        val h = 3_600_000L
        val day = 24 * h
        val base = 100 * day // midnight UTC
        val computedAt = base + 10 * h // 10:00
        assertTrue(LibraryBuilder.orderDue(0L, computedAt, utc))
        assertFalse(LibraryBuilder.orderDue(computedAt, base + 23 * h, utc))
        assertFalse(LibraryBuilder.orderDue(computedAt, base + day + 3 * h, utc)) // 03:00 next day
        assertTrue(LibraryBuilder.orderDue(computedAt, base + day + 4 * h, utc)) // 04:00 next day
        // Computed at 02:00: the 04:00 of the same day already counts.
        assertTrue(LibraryBuilder.orderDue(base + 2 * h, base + 5 * h, utc))
    }

    @Test fun resetMarkUsesLocalTime() {
        val h = 3_600_000L
        val now = 100 * 24 * h + 1 * h // 01:00 UTC = 06:30 IST
        val mark = LibraryBuilder.resetMark(now, ist)
        // 04:00 IST that day = 22:30 UTC the day before.
        assertEquals(100 * 24 * h - 90 * 60_000L, mark)
    }

    @Test fun azListIsEveryAppAlphabetically() {
        val list = listOf(app("x.b", "beta"), app("x.a", "Alpha"), app("x.c", "Écho"), app("x.d", "9gag"))
        // "#" labels (digits, other scripts) go last, where the index strip has "#".
        assertEquals(listOf("Alpha", "beta", "Écho", "9gag"), build(list).az.map { it.label })
    }
}
