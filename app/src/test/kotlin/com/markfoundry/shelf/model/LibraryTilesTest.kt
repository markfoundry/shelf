package com.markfoundry.shelf.model

import com.markfoundry.shelf.group.Category
import com.markfoundry.shelf.model.TestApps.app
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Work tile and small folders folding into Other (owner decisions during Run B). */
class LibraryTilesTest {
    private val collator = SearchRanker.collator(Locale.ENGLISH)

    private fun build(list: List<AppEntry>, options: LibraryOptions = LibraryOptions(orderByUse = false), scores: Map<AppKey, Double> = emptyMap(), suggestions: List<AppKey> = emptyList()) =
        LibraryBuilder.build(list, scores, options, suggestions, LibraryBuilder.categoryOrder(list, scores, options), collator)

    private fun ids(s: LibraryState) = s.tiles.map { it.id }
    private fun tile(s: LibraryState, id: String) = s.tiles.single { it.id == id }

    // ---- Work ----

    @Test fun workAppsLiveOnlyInTheWorkTileRightAfterRecentlyAdded() {
        val mail = app("p.mail", "Mail", Category.PRODUCTIVITY, installed = 5)
        val chat = app("p.chat", "Chat", Category.SOCIAL, installed = 4)
        val wMail = app("p.mail", "Mail", Category.PRODUCTIVITY, installed = 9, serial = 10)
        val wDocs = app("w.docs", "Docs", Category.PRODUCTIVITY, installed = 8, serial = 10)
        val wBank = app("w.bank", "Bank", Category.FINANCE, installed = 7, serial = 10)
        val list = listOf(mail, chat, wMail, wDocs, wBank)
        val s = build(list, suggestions = list.map { it.key })
        assertEquals(listOf("suggestions", "recent", "work", "social", "productivity"), ids(s))
        // A to Z inside Work, whatever their category; overrides and categories do not move them.
        assertEquals(listOf(wBank, wDocs, wMail), tile(s, "work").apps)
        assertEquals(Tile.Kind.WORK, tile(s, "work").kind)
        assertTrue(tile(s, "work").expandable)
        // Personal tiles, Recently Added and Suggestions stay personal.
        assertEquals(listOf(mail), tile(s, "productivity").apps)
        assertEquals(listOf(mail, chat), tile(s, "recent").apps)
        assertEquals(listOf(mail, chat), tile(s, "suggestions").apps)
        assertNull(s.tiles.firstOrNull { it.id == "finance" })
        // Search and A to Z still list work apps.
        assertEquals(5, s.az.size)
        assertTrue(s.az.contains(wMail))
    }

    @Test fun noWorkTileWithoutWorkApps() {
        assertFalse(ids(build(listOf(app("p.a", "A", Category.SOCIAL)))).contains("work"))
    }

    @Test fun suggestionsAndCategoryOrderIgnoreWorkApps() {
        val p = app("p.a", "A", Category.TRAVEL)
        val w = app("w.b", "B", Category.HEALTH, serial = 10)
        val scores = mapOf(w.key to 50.0, p.key to 1.0)
        assertEquals(listOf(p.key), LibraryBuilder.suggestions(listOf(p, w), scores, LibraryOptions(), collator))
        val order = LibraryBuilder.categoryOrder(listOf(p, w), scores, LibraryOptions())
        assertEquals(Category.TRAVEL, order.first())
    }

    @Test fun aWorkTileOfOneIsNeverFolded() {
        val s = build(listOf(app("w.a", "A", Category.SOCIAL, serial = 10)), LibraryOptions(orderByUse = false, minFolder = 3))
        assertEquals(listOf("work"), ids(s))
    }

    // ---- small folders ----

    /** [n] apps in Education, 3 in Social, 1 in Other, at the given setting. */
    private fun folded(n: Int, min: Int): LibraryState {
        val edu = (1..n).map { app("e.app$it", "Edu $it", Category.EDUCATION) }
        val social = (1..3).map { app("s.app$it", "Social $it", Category.SOCIAL) }
        return build(edu + social + app("o.app", "Odd", Category.OTHER), LibraryOptions(orderByUse = false, minFolder = min))
    }

    @Test fun settingOneNeverFolds() {
        assertEquals(listOf("social", "other"), ids(folded(0, 1)).drop(1))
        assertEquals(listOf("social", "education", "other"), ids(folded(1, 1)).drop(1))
        assertEquals(listOf("social", "education", "other"), ids(folded(2, 1)).drop(1))
    }

    @Test fun settingTwoFoldsSingleAppFolders() {
        assertEquals(listOf("social", "other"), ids(folded(0, 2)).drop(1))
        val one = folded(1, 2)
        assertEquals(listOf("social", "other"), ids(one).drop(1))
        assertEquals(listOf("Edu 1", "Odd"), tile(one, "other").apps.map { it.label })
        // The app keeps its real category.
        assertEquals(Category.EDUCATION, tile(one, "other").apps.first().category)
        assertEquals(listOf("social", "education", "other"), ids(folded(2, 2)).drop(1))
    }

    @Test fun settingThreeFoldsOneAndTwoAppFolders() {
        assertEquals(listOf("social", "other"), ids(folded(1, 3)).drop(1))
        val two = folded(2, 3)
        assertEquals(listOf("social", "other"), ids(two).drop(1))
        assertEquals(3, tile(two, "other").apps.size)
        // Social has 3: it stays.
        assertEquals(3, tile(two, "social").apps.size)
    }

    @Test fun otherStaysLastAndUsesTheTileOrder() {
        val a = app("x.a", "Zed", Category.TRAVEL)
        val b = app("x.b", "Alpha", Category.HEALTH)
        val o = app("x.o", "Mid", Category.OTHER)
        val s = build(listOf(a, b, o), LibraryOptions(orderByUse = false, minFolder = 2), scores = mapOf(a.key to 2.0))
        assertEquals("other", s.tiles.last().id)
        // Score first (Zed), then label.
        assertEquals(listOf("Zed", "Alpha", "Mid"), tile(s, "other").apps.map { it.label })
        // A lone Other app is never folded away: Other itself is not a folder that moves.
        val lone = build(listOf(o, app("s.1", "S1", Category.SOCIAL), app("s.2", "S2", Category.SOCIAL)), LibraryOptions(orderByUse = false, minFolder = 2))
        assertEquals(listOf("social", "other"), ids(lone).drop(1))
    }

    @Test fun mergedFinanceCountsAsOneFolder() {
        val bank = app("f.bank", "Bank", Category.FINANCE)
        val mail = app("p.mail", "Mail", Category.PRODUCTIVITY)
        val merged = build(listOf(bank, mail), LibraryOptions(orderByUse = false, mergeFinance = true, minFolder = 2))
        assertEquals(listOf("productivity"), ids(merged).drop(1))
        assertEquals("Productivity & Finance", tile(merged, "productivity").title)
        assertEquals(2, tile(merged, "productivity").apps.size)
        // Not merged: two folders of one, both fold.
        val split = build(listOf(bank, mail), LibraryOptions(orderByUse = false, minFolder = 2))
        assertEquals(listOf("other"), ids(split).drop(1))
    }

    @Test fun suggestionsAndRecentAreNeverFolded() {
        val one = app("x.only", "Only", Category.GAMES, installed = 1)
        val s = build(listOf(one), LibraryOptions(orderByUse = false, minFolder = 5), suggestions = listOf(one.key))
        assertEquals(listOf("suggestions", "recent", "other"), ids(s))
    }

    // ---- Suggestions refresh rule ----

    @Test fun suggestionsRefreshRule() {
        val a = AppKey("p.a", "p.a.M", 0)
        val b = AppKey("p.b", "p.b.M", 0)
        val t0 = 1_000_000L
        val present = setOf(a, b)
        // On screen: never, unless one is gone.
        assertFalse(LibraryBuilder.suggestionsRefresh(true, true, listOf(a), present, 0L, t0))
        assertTrue(LibraryBuilder.suggestionsRefresh(true, false, listOf(a, AppKey("gone", "g", 0)), present, t0, t0))
        // Hidden: forced, empty or due.
        assertTrue(LibraryBuilder.suggestionsRefresh(false, true, listOf(a), present, t0, t0))
        assertTrue(LibraryBuilder.suggestionsRefresh(false, false, emptyList(), present, t0, t0))
        assertFalse(LibraryBuilder.suggestionsRefresh(false, false, listOf(a), present, t0, t0 + 60_000L))
        assertTrue(LibraryBuilder.suggestionsRefresh(false, false, listOf(a), present, t0, t0 + 10 * 60_000L))
    }
}
