package com.markfoundry.shelf.model

/**
 * Shelf never lists itself: its own launcher entries (Home, App Library, Shelf Settings) stay out of the Library,
 * search, Suggestions, seeding and home. They exist only for other launchers. Settings is reached from the
 * long-press menus inside Shelf.
 */
object OwnApps {
    const val PACKAGE = "com.markfoundry.shelf"

    fun isOwn(key: AppKey, self: String = PACKAGE) = key.packageName == self

    fun strip(apps: List<AppEntry>, self: String = PACKAGE): List<AppEntry> =
        if (apps.none { isOwn(it.key, self) }) apps else apps.filter { !isOwn(it.key, self) }
}
