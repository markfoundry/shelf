package com.markfoundry.shelf.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class LayoutRepairTest {
    private fun k(pkg: String, cls: String = "Main", serial: Long = 0) = AppKey(pkg, cls, serial)

    private val phone = k("p.phone")
    private val sms = k("p.sms")
    private val chrome = k("p.chrome")
    private val camera = k("p.camera")
    private val web = k("p.web")

    /** Fate with the usual inputs; [pkg] fails the test when it is asked but should not be. */
    private fun fate(
        key: AppKey, loaded: Set<AppKey>, sibling: AppKey? = null, profile: ProfileState = ProfileState.LIVE,
        full: Boolean = true, pkg: PackageState? = null,
    ) = LayoutRepair.fate(key, OwnApps.PACKAGE, loaded, { sibling }, full, { profile }) {
        pkg ?: run { fail("package state asked for $key"); PackageState.UNKNOWN }
    }

    @Test fun aSwitchedLauncherAliasIsSwappedInPlace() {
        val old = k("p.food", "IconSummer")
        val new = k("p.food", "IconWinter")
        val l = HomeLayout(dock = listOf(phone, old, camera), pages = listOf(listOf(web)))
        val loaded = setOf(phone, camera, web, new)
        val out = LayoutRepair.repair(l) { fate(it, loaded, sibling = if (it.packageName == "p.food") new else null) }
        assertEquals(listOf(phone, new, camera), out.dock)
        assertEquals(listOf(listOf(web)), out.pages)
    }

    @Test fun aSwapOntoAnEntryAlreadyOnHomeDropsTheOldKey() {
        val old = k("p.food", "Old")
        val main = k("p.food", "Main")
        val l = HomeLayout(dock = listOf(main), pages = listOf(listOf(old, web)))
        val loaded = setOf(main, web)
        val out = LayoutRepair.repair(l) { fate(it, loaded, sibling = if (it.packageName == "p.food") main else null) }
        assertEquals(listOf(main), out.dock)
        assertEquals(listOf(listOf(web)), out.pages)
    }

    @Test fun twoOldKeysOfOnePackageKeepOnlyTheFirstSwap() {
        val a = k("p.food", "A")
        val b = k("p.food", "B")
        val main = k("p.food", "Main")
        val l = HomeLayout(pages = listOf(listOf(a, web, b)))
        val out = LayoutRepair.repair(l) { fate(it, setOf(web, main), sibling = if (it.packageName == "p.food") main else null) }
        assertEquals(listOf(listOf(main, web)), out.pages)
    }

    @Test fun aDisabledAppLeavesAFullDockSoItAcceptsAnotherIcon() {
        val l = HomeLayout(dock = listOf(phone, sms, chrome, camera), pages = listOf(listOf(web)))
        val loaded = setOf(phone, sms, camera, web)
        val out = LayoutRepair.repair(l) { fate(it, loaded, pkg = PackageState.DISABLED) }
        assertEquals(listOf(phone, sms, camera), out.dock)
        assertFalse(out.dockFull)
        assertEquals(listOf(phone, sms, camera, web), out.move(web, Slot.Dock(3)).dock)
    }

    @Test fun aPageLeftWithOnlyAnUninstalledAppGoesAway() {
        val l = HomeLayout(pages = listOf(listOf(web), listOf(chrome)))
        val out = LayoutRepair.repair(l) { fate(it, setOf(web), pkg = PackageState.MISSING) }
        assertEquals(listOf(listOf(web)), out.pages)
    }

    @Test fun pausedLockedOrFailedProfilesKeepTheirEntries() {
        val work = k("w.mail", serial = 10)
        val l = HomeLayout(pages = listOf(listOf(web, work)))
        // ASLEEP never asks for the package state, even when the package looks missing.
        val out = LayoutRepair.repair(l) { fate(it, setOf(web), profile = ProfileState.ASLEEP) }
        assertSame(l, out)
    }

    @Test fun aSinglePackageCallbackNeverDrops() {
        // onPackageChanged can see a short empty list: without a sibling the key stays, even if disabled.
        val l = HomeLayout(dock = listOf(chrome), pages = listOf(listOf(web)))
        assertSame(l, LayoutRepair.repair(l) { fate(it, setOf(web), full = false) })
    }

    @Test fun anInstalledEnabledAppWithNoEntryRightNowStays() {
        val l = HomeLayout(dock = listOf(chrome))
        assertSame(l, LayoutRepair.repair(l) { fate(it, emptySet(), pkg = PackageState.INSTALLED) })
        assertSame(l, LayoutRepair.repair(l) { fate(it, emptySet(), pkg = PackageState.UNKNOWN) })
    }

    @Test fun aRemovedProfileDropsItsEntriesAndShelfIsAlwaysDropped() {
        val work = k("w.mail", serial = 10)
        val own = k(OwnApps.PACKAGE, "LibraryActivity")
        val l = HomeLayout(dock = listOf(own), pages = listOf(listOf(web, work)))
        val out = LayoutRepair.repair(l) { fate(it, setOf(web, own), profile = if (it.userSerial == 10L) ProfileState.GONE else ProfileState.LIVE) }
        assertEquals(emptyList<AppKey>(), out.dock)
        assertEquals(listOf(listOf(web)), out.pages)
    }

    @Test fun loadedKeysNeverAskTheSystem() {
        val l = HomeLayout(dock = listOf(phone), pages = listOf(listOf(web)))
        assertSame(l, LayoutRepair.repair(l) { fate(it, setOf(phone, web)) })
    }
}
