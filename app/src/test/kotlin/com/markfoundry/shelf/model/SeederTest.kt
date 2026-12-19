package com.markfoundry.shelf.model

import com.markfoundry.shelf.model.TestApps.app
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeederTest {
    private val dialer = app("g.dialer", "Phone")
    private val sms = app("g.sms", "Messages")
    private val chrome = app("g.chrome", "Chrome")
    private val camera = app("g.camera", "Camera")
    private val photos = app("g.photos", "Photos")
    private val store = app("g.store", "Play Store")
    private val settings = app("g.settings", "Settings")
    private val shelf = app("com.markfoundry.shelf", "Shelf Settings")

    @Test fun dockIsTheRoleHoldersInOrderSkippingTheMissing() {
        val apps = listOf(dialer, sms, chrome, camera)
        val l = Seeder.seed(apps, listOf("g.dialer", null, "g.chrome", "g.camera"), emptyList())
        assertEquals(listOf(dialer.key, chrome.key, camera.key), l.dock)
        // A role held by an app without a launcher entry is skipped too.
        assertEquals(listOf(sms.key), Seeder.seed(apps, listOf("g.nolauncher", "g.sms"), emptyList()).dock)
        // One app holding two roles is docked once.
        assertEquals(listOf(dialer.key), Seeder.seed(apps, listOf("g.dialer", "g.dialer"), emptyList()).dock)
    }

    @Test fun pageOneFollowsTheSeedWithAlternativesAndSkipsDockApps() {
        val apps = listOf(dialer, chrome, photos, store, settings, shelf)
        val seed = listOf(
            listOf("g.gallery", "g.photos"), listOf("g.store"), listOf("g.missing"),
            listOf("g.chrome"), listOf("g.settings"), listOf("com.markfoundry.shelf"),
        )
        val l = Seeder.seed(apps, listOf("g.dialer", null, "g.chrome", null), seed)
        assertEquals(listOf(dialer.key, chrome.key), l.dock)
        // Shelf's own entry is never seeded, even when a seed line names it.
        assertEquals(listOf(listOf(photos.key, store.key, settings.key)), l.pages)
    }

    @Test fun pageOneStopsAtTwenty() {
        val apps = (1..30).map { app("x.app%02d".format(it)) }
        val seed = apps.map { listOf(it.key.packageName) }
        val l = Seeder.seed(apps, emptyList(), seed)
        assertEquals(20, l.pages.single().size)
        assertEquals(apps.take(20).map { it.key }, l.pages.single())
    }

    @Test fun workCopiesAreNeverSeeded() {
        val work = app("g.photos", "Photos", serial = 10)
        val l = Seeder.seed(listOf(work), listOf("g.photos"), listOf(listOf("g.photos")))
        assertTrue(l.dock.isEmpty())
        assertTrue(l.pages.single().isEmpty())
    }

    @Test fun aPackageWithSeveralEntriesUsesItsMainActivity() {
        val a = AppEntry(AppKey("g.multi", "g.multi.A", 0), "A", photos.facts, photos.category, "test", 0, false, false, false)
        val b = AppEntry(AppKey("g.multi", "g.multi.B", 0), "B", photos.facts, photos.category, "test", 0, false, false, false)
        val seed = listOf(listOf("g.multi"))
        assertEquals(a.key, Seeder.seed(listOf(b, a), emptyList(), seed).pages[0][0])
        assertEquals(b.key, Seeder.seed(listOf(a, b), emptyList(), seed, mapOf("g.multi" to "g.multi.B")).pages[0][0])
    }

    @Test fun nothingInstalledGivesAnEmptyPageOne() {
        val l = Seeder.seed(emptyList(), listOf("g.dialer"), listOf(listOf("g.photos")))
        assertEquals(HomeLayout(), l)
    }
}
