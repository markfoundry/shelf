package com.markfoundry.shelf.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeLayoutTest {
    private fun k(name: String, serial: Long = 0L) = AppKey("p.$name", "p.$name.Main", serial)
    private fun ks(prefix: String, n: Int) = (1..n).map { k("$prefix$it") }

    @Test fun insertPlacesAtTheIndexAndClamps() {
        val l = HomeLayout(pages = listOf(listOf(k("a"), k("b"))))
        assertEquals(listOf(k("a"), k("x"), k("b")), l.insert(k("x"), Slot.Page(0, 1))!!.pages[0])
        assertEquals(listOf(k("a"), k("b"), k("y")), l.insert(k("y"), Slot.Page(0, 99))!!.pages[0])
        // A page index past the end adds a page.
        assertEquals(listOf(listOf(k("a"), k("b")), listOf(k("z"))), l.insert(k("z"), Slot.Page(7, 0))!!.pages)
    }

    @Test fun moveWithinAPageCountsPositionsWithoutTheMovedIcon() {
        val l = HomeLayout(pages = listOf(listOf(k("a"), k("b"), k("c"), k("d"))))
        // a to the end: positions without a are b c d, so index 3 is after d.
        assertEquals(listOf(k("b"), k("c"), k("d"), k("a")), l.move(k("a"), Slot.Page(0, 3)).pages[0])
        assertEquals(listOf(k("d"), k("a"), k("b"), k("c")), l.move(k("d"), Slot.Page(0, 0)).pages[0])
        assertEquals(listOf(k("a"), k("c"), k("b"), k("d")), l.move(k("b"), Slot.Page(0, 2)).pages[0])
    }

    @Test fun moveAcrossPages() {
        val l = HomeLayout(pages = listOf(listOf(k("a"), k("b")), listOf(k("c"))))
        val m = l.move(k("a"), Slot.Page(1, 1))
        assertEquals(listOf(listOf(k("b")), listOf(k("c"), k("a"))), m.pages)
        assertEquals(Slot.Page(1, 1), m.locate(k("a")))
    }

    @Test fun overflowCascadesThroughFullPagesAndCreatesOne() {
        val p1 = ks("a", 24)
        val p2 = ks("b", 24)
        val l = HomeLayout(pages = listOf(p1, p2))
        val m = l.insert(k("x"), Slot.Page(0, 0))!!
        assertEquals(3, m.pages.size)
        assertEquals(listOf(k("x")) + p1.take(23), m.pages[0])
        assertEquals(listOf(p1.last()) + p2.take(23), m.pages[1])
        assertEquals(listOf(p2.last()), m.pages[2])
        assertEquals(49, m.keys.size)
    }

    @Test fun moveIntoAFullPageFromAnotherPagePushesTheLastIconOn() {
        val p1 = ks("a", 24)
        val l = HomeLayout(pages = listOf(p1, listOf(k("x"), k("y"))))
        val m = l.move(k("y"), Slot.Page(0, 5))
        assertEquals(24, m.pages[0].size)
        assertEquals(k("y"), m.pages[0][5])
        assertEquals(listOf(p1.last(), k("x")), m.pages[1])
    }

    @Test fun dockHoldsFourAndAFullDockRejectsADrop() {
        val dock = ks("d", 4)
        val l = HomeLayout(dock = dock, pages = listOf(listOf(k("a"))))
        assertTrue(l.dockFull)
        assertNull(l.insert(k("x"), Slot.Dock(0)))
        // A drop on a full dock changes nothing: the icon goes back.
        assertSame(l, l.move(k("a"), Slot.Dock(1)))
        // Reordering inside a full dock works (the icon leaves first).
        assertEquals(listOf(dock[1], dock[2], dock[0], dock[3]), l.move(dock[0], Slot.Dock(2)).dock)
    }

    @Test fun moveBetweenDockAndPage() {
        val l = HomeLayout(dock = listOf(k("d1"), k("d2")), pages = listOf(listOf(k("a"), k("b"))))
        val out = l.move(k("d1"), Slot.Page(0, 1))
        assertEquals(listOf(k("d2")), out.dock)
        assertEquals(listOf(k("a"), k("d1"), k("b")), out.pages[0])
        val back = out.move(k("b"), Slot.Dock(0))
        assertEquals(listOf(k("b"), k("d2")), back.dock)
        assertEquals(listOf(k("a"), k("d1")), back.pages[0])
    }

    @Test fun removeKeepsPagesAndCleanupDropsEmptyOnesExceptPageOne() {
        val l = HomeLayout(pages = listOf(listOf(k("a")), listOf(k("b")), listOf(k("c"))))
        val r = l.remove(k("b"))
        assertEquals(3, r.pages.size)
        assertEquals(listOf(listOf(k("a")), listOf(k("c"))), r.cleanup().pages)
        // Page 1 stays even when empty.
        val emptied = l.move(k("a"), Slot.Page(2, 0))
        assertEquals(listOf(emptyList(), listOf(k("b")), listOf(k("a"), k("c"))), emptied.pages)
        // Moving the last icon off a later page removes that page.
        assertEquals(listOf(listOf(k("a"), k("b")), listOf(k("c"))), l.move(k("b"), Slot.Page(0, 1)).pages)
    }

    @Test fun packageRemovedDropsEveryEntryOfThatProfileOnly() {
        val a0 = AppKey("p.app", "p.app.Main", 0)
        val a0b = AppKey("p.app", "p.app.Second", 0)
        val a10 = AppKey("p.app", "p.app.Main", 10)
        val l = HomeLayout(dock = listOf(a0), pages = listOf(listOf(k("x"), a0b, a10), listOf(k("y"))))
        val r = l.removePackage("p.app", 0)
        assertTrue(r.dock.isEmpty())
        assertEquals(listOf(listOf(k("x"), a10), listOf(k("y"))), r.pages)
        // A page left empty by the removal goes away.
        val only = HomeLayout(pages = listOf(listOf(k("x")), listOf(a0)))
        assertEquals(listOf(listOf(k("x"))), only.removePackage("p.app", 0).pages)
        // Nothing to remove: same object.
        assertSame(only, only.removePackage("p.none", 0))
    }

    @Test fun aDropAmongHiddenEntriesLandsBeforeTheShownIconAtThatPlace() {
        // h is hidden (its profile is paused): the views show a, b, c.
        val l = HomeLayout(dock = listOf(k("d"), k("h")), pages = listOf(listOf(k("a"), k("h2"), k("b"), k("c"))))
        val shown: (AppKey) -> Boolean = { it.packageName != "p.h" && it.packageName != "p.h2" }
        assertEquals(Slot.Page(0, 2), l.fullSlot(k("x"), Slot.Page(0, 1), shown)) // before b
        assertEquals(Slot.Page(0, 4), l.fullSlot(k("x"), Slot.Page(0, 3), shown)) // end
        assertEquals(Slot.Page(0, 2), l.fullSlot(k("a"), Slot.Page(0, 1), shown)) // a moves: before c in [h2, b, c]
        assertEquals(Slot.Dock(2), l.fullSlot(k("x"), Slot.Dock(1), shown))
        assertEquals(Slot.Page(3, 0), l.fullSlot(k("x"), Slot.Page(3, 0), shown)) // new page
    }

    @Test fun appendFillsTheLastPageThenStartsANewOne() {
        val l = HomeLayout(pages = listOf(ks("a", 24)))
        val a = l.append(k("x"))
        assertEquals(listOf(k("x")), a.pages[1])
        assertEquals(listOf(k("x"), k("y")), a.append(k("y")).pages[1])
        assertSame(a, a.append(k("x")))
    }

    @Test fun normalizedDropsDuplicatesAndSpillsExtraDockIcons() {
        val l = HomeLayout(dock = ks("d", 6) + k("d1"), pages = listOf(listOf(k("a"), k("d2"), k("a"))))
        val n = l.normalized()
        assertEquals(ks("d", 4), n.dock)
        assertEquals(listOf(k("a"), k("d5"), k("d6")), n.pages[0])
        assertEquals(7, n.keys.size)
        assertFalse(k("missing") in n)
    }
}
