package com.markfoundry.shelf.model

import com.markfoundry.shelf.group.Category
import com.markfoundry.shelf.model.TestApps.app
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Shelf's own launcher entries never show up in anything Shelf lists. */
class OwnAppsTest {
    private val collator = SearchRanker.collator(Locale.ENGLISH)
    private val own = listOf("HomeActivity", "LibraryActivity", "SettingsActivity").map { cls ->
        app(OwnApps.PACKAGE, "Shelf $cls", Category.UTILITIES, installed = 9_999_999L).let { it.copy(key = it.key.copy(className = "${OwnApps.PACKAGE}.$cls")) }
    }
    private val others = (1..6).map { app("x.app$it", "App $it", Category.UTILITIES, installed = it.toLong()) }
    private val all = own + others

    private fun clean(keys: Collection<AppKey>, where: String) =
        assertTrue("$where lists Shelf: $keys", keys.none { it.packageName == OwnApps.PACKAGE })

    @Test fun ownPackageNeverAppearsInAnyList() {
        val list = OwnApps.strip(all)
        assertEquals(others, list)
        // Heavily used and newest: it would win every list if it were not filtered.
        val scores = all.associate { it.key to if (it.key.packageName == OwnApps.PACKAGE) 99.0 else 1.0 }
        val seed = listOf(listOf(OwnApps.PACKAGE), listOf("x.app1"))
        val sugg = LibraryBuilder.suggestions(all, scores, LibraryOptions(seed = seed), collator)
        clean(sugg, "suggestions")
        val state = LibraryBuilder.build(all, scores, LibraryOptions(seed = seed), sugg, LibraryBuilder.categoryOrder(all, scores, LibraryOptions()), collator)
        for (t in state.tiles) clean(t.apps.map { it.key }, "tile ${t.id}")
        clean(state.az.map { it.key }, "A to Z")
        clean(SearchRanker.rank(state.az, "shelf", scores, collator).map { it.key }, "search")
        val layout = Seeder.seed(all, listOf(OwnApps.PACKAGE), seed)
        clean(layout.keys, "seeded home")
        assertEquals(listOf(others[0].key), layout.pages[0])
    }

    @Test fun ownEntriesInAnOldLayoutAreDropped() {
        val l = HomeLayout(dock = listOf(own[2].key), pages = listOf(listOf(others[0].key, own[0].key)))
        val r = l.retain { !OwnApps.isOwn(it) }
        clean(r.keys, "layout")
        assertEquals(listOf(listOf(others[0].key)), r.pages)
    }
}
