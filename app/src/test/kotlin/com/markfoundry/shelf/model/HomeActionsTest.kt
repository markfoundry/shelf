package com.markfoundry.shelf.model

import com.markfoundry.shelf.group.Category
import com.markfoundry.shelf.model.TestApps.app
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeActionsTest {
    private val own = app(OwnApps.PACKAGE, "Shelf Settings", Category.UTILITIES)

    @Test fun addAllAppendsEveryPersonalAppNotOnHomeAToZ() {
        val zed = app("p.zed", "Zed")
        val alpha = app("p.alpha", "alpha")
        val mid = app("p.mid", "Mid")
        val work = app("w.work", "Aardvark", serial = 10)
        val start = HomeLayout(dock = listOf(mid.key), pages = listOf(emptyList()))
        val l = HomeActions.addAll(start, listOf(zed, work, alpha, mid, own))
        // Mid is in the dock already; work apps and Shelf itself stay off home.
        assertEquals(listOf(mid.key), l.dock)
        assertEquals(listOf(listOf(alpha.key, zed.key)), l.pages)
    }

    @Test fun addAllFillsPagesAndAddsNewOnes() {
        val apps = TestApps.apps(30, Category.SOCIAL)
        val l = HomeActions.addAll(HomeLayout(), apps)
        assertEquals(listOf(24, 6), l.pages.map { it.size })
        assertEquals(apps.map { it.key }, l.pages.flatten())
        // Running it again changes nothing.
        assertEquals(l, HomeActions.addAll(l, apps))
    }

    @Test fun addNewPutsAFreshOwnerInstallAtTheEnd() {
        val a = app("p.a", "A")
        val newApp = app("p.new", "New")
        val second = AppEntry(AppKey("p.new", "p.new.Second", 0), "New 2", newApp.facts, Category.OTHER, "test", 0, false, false, false)
        val start = HomeLayout(pages = listOf(listOf(a.key)))
        val l = HomeActions.addNew(start, listOf(a, newApp, second), "p.new", serial = 0, ownerSerial = 0)
        assertEquals(listOf(listOf(a.key, newApp.key, second.key)), l.pages)
        // Already there: nothing moves.
        assertEquals(l, HomeActions.addNew(l, listOf(a, newApp, second), "p.new", 0, 0))
    }

    @Test fun addNewIgnoresWorkInstallsAndShelfItself() {
        val w = app("p.w", "W", serial = 10)
        val start = HomeLayout()
        assertEquals(start, HomeActions.addNew(start, listOf(w), "p.w", serial = 10, ownerSerial = 0))
        assertEquals(start, HomeActions.addNew(start, listOf(own), OwnApps.PACKAGE, serial = 0, ownerSerial = 0))
    }
}
