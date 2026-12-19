package com.markfoundry.shelf.model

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
) {
    /** The loaded app behind each key. */
    val byKey: Map<AppKey, AppEntry> by lazy { apps.associateBy { it.key } }

    companion object {
        val EMPTY = Snapshot(emptyList(), LibraryState.EMPTY, emptyMap(), HomeLayout(), 0)
    }
}
