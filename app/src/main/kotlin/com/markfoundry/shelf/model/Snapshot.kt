package com.markfoundry.shelf.model

import com.markfoundry.shelf.group.Layer
import com.markfoundry.shelf.group.Overrides

/**
 * Everything the views render, immutable. Built on the model thread, posted to the main thread.
 * [layout] holds every home entry, also those whose app is not loaded (a paused profile): views skip those.
 */
data class Snapshot(
    val apps: List<AppEntry>,
    val library: LibraryState,
    val scores: Map<AppKey, Double>,
    val layout: HomeLayout,
    val version: Int,
    /** Usage access is on and Suggestions read usage events (owner profile). */
    val usageAccess: Boolean = false,
    /** The owner's category choices (for "Export my overrides" and the picker's Reset row). */
    val overrides: Overrides = Overrides(),
    /** Version line of the loaded table.txt (0 when it failed to parse). */
    val tableVersion: Int = 0,
) {
    /** The loaded app behind each key. */
    val byKey: Map<AppKey, AppEntry> by lazy { apps.associateBy { it.key } }

    companion object {
        val EMPTY = Snapshot(emptyList(), LibraryState.EMPTY, emptyMap(), HomeLayout(), 0)

        /** How many apps each grouping layer placed, in layer order, from the reason strings ("table: x" is "table"). */
        fun layerCounts(apps: List<AppEntry>): List<Pair<Layer, Int>> {
            val counts = apps.groupingBy { a -> Layer.entries.firstOrNull { a.reason == it.id || a.reason.startsWith(it.id + ":") } }.eachCount()
            return Layer.entries.map { it to (counts[it] ?: 0) }
        }
    }
}
