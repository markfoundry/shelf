package com.markfoundry.shelf

import com.markfoundry.shelf.group.GroupingTable
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

/** What a release must keep true: three permissions only, no backup, the right exported activities, no AndroidX. */
class ReleaseHygieneTest {
    private val manifest: Element = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File("src/main/AndroidManifest.xml")).documentElement

    private fun Element.children(tag: String) = getElementsByTagName(tag).let { l -> (0 until l.length).map { l.item(it) as Element } }

    private fun activity(name: String) = manifest.children("activity").single { it.getAttribute("android:name") == name }

    /** Each intent filter of [a] as (actions, categories). */
    private fun filters(a: Element) = a.children("intent-filter").map { f ->
        f.children("action").map { it.getAttribute("android:name") }.toSet() to f.children("category").map { it.getAttribute("android:name") }.toSet()
    }

    @Test fun permissionsAreExactlyTheThreeDeclaredInThePlan() {
        assertEquals(
            listOf("android.permission.QUERY_ALL_PACKAGES", "android.permission.PACKAGE_USAGE_STATS", "android.permission.REQUEST_DELETE_PACKAGES"),
            manifest.children("uses-permission").map { it.getAttribute("android:name") },
        )
        assertTrue("no uses-permission-sdk-23", manifest.children("uses-permission-sdk-23").isEmpty())
    }

    @Test fun backupIsOff() {
        assertEquals("false", manifest.children("application").single().getAttribute("android:allowBackup"))
    }

    @Test fun homeActivityIsExportedWithMainHomeDefault() {
        val home = activity(".HomeActivity")
        assertEquals("true", home.getAttribute("android:exported"))
        assertEquals(listOf(setOf("android.intent.action.MAIN") to setOf("android.intent.category.HOME", "android.intent.category.DEFAULT")), filters(home))
        assertEquals("singleTask", home.getAttribute("android:launchMode"))
        // What a home activity needs: no recents entry, no saved state, the task cleared, predictive back.
        for (attr in listOf("stateNotNeeded", "clearTaskOnLaunch", "excludeFromRecents")) assertEquals(attr, "true", home.getAttribute("android:$attr"))
        assertEquals("true", manifest.children("application").single().getAttribute("android:enableOnBackInvokedCallback"))
    }

    @Test fun onlyTheLibraryHasALauncherIcon() {
        val lib = activity(".LibraryActivity")
        assertEquals("true", lib.getAttribute("android:exported"))
        assertEquals(listOf(setOf("android.intent.action.MAIN") to setOf("android.intent.category.LAUNCHER")), filters(lib))
        assertEquals("App Library", lib.getAttribute("android:label"))
        // Settings: no icon of its own, reached from the Library or from App info.
        val settings = activity(".SettingsActivity")
        assertEquals("true", settings.getAttribute("android:exported"))
        assertEquals(listOf(setOf("android.intent.action.APPLICATION_PREFERENCES") to setOf("android.intent.category.DEFAULT")), filters(settings))
        assertEquals("Shelf Settings", settings.getAttribute("android:label"))
    }

    @Test fun assignActivityIsNotExported() {
        val a = activity(".AssignActivity")
        assertEquals("false", a.getAttribute("android:exported"))
        assertTrue(a.children("intent-filter").isEmpty())
    }

    @Test fun exactlyFourActivitiesOneTileServiceAndNoReceivers() {
        assertEquals(4, manifest.children("activity").size)
        assertEquals(1, manifest.children("service").size)
        for (tag in listOf("receiver", "provider", "activity-alias")) assertTrue(tag, manifest.children(tag).isEmpty())
    }

    @Test fun quickSettingsTileIsBoundOnlyBySystemUi() {
        val s = manifest.children("service").single()
        assertEquals(".LibraryTileService", s.getAttribute("android:name"))
        // Exported so System UI can bind it, and only a holder of BIND_QUICK_SETTINGS_TILE (System UI) may.
        assertEquals("true", s.getAttribute("android:exported"))
        assertEquals("android.permission.BIND_QUICK_SETTINGS_TILE", s.getAttribute("android:permission"))
        assertEquals("App Library", s.getAttribute("android:label"))
        assertEquals(listOf(setOf("android.service.quicksettings.action.QS_TILE") to emptySet<String>()), filters(s))
    }

    @Test fun standaloneLibraryNeverStacks() {
        // One instance: the icon, the tile and the side key bring back the same Library.
        assertEquals("singleTask", activity(".LibraryActivity").getAttribute("android:launchMode"))
    }

    @Test fun androidXStaysOff() {
        val props = File("../gradle.properties").readLines().map { it.trim() }
        assertTrue(props.contains("android.useAndroidX=false"))
    }

    @Test fun shippedTableParses() {
        val t = GroupingTable.parse(File("src/main/assets/grouping/table.txt").readText())
        assertTrue(t.version >= 1)
    }
}
