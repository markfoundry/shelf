package com.markfoundry.shelf.model

/**
 * First-run home: the dock gets the default dialer, SMS app, browser and camera (resolved by the Android side, in
 * that order, null when nothing resolves). Page 1 gets up to [PAGE_MAX] apps from seed.txt that are installed,
 * leaving out the dock apps. Everything else stays in the Library. Owner profile only.
 */
object Seeder {
    const val PAGE_MAX = 20

    /**
     * [apps] is every app (work copies are ignored). [dockPackages] are the role holders. [seed] lines hold
     * alternatives, the first installed one wins. [mainClass] maps a package to its main launcher class, used when a
     * package has several launcher entries.
     */
    fun seed(
        apps: List<AppEntry>,
        dockPackages: List<String?>,
        seed: List<List<String>>,
        mainClass: Map<String, String> = emptyMap(),
    ): HomeLayout {
        val byPkg = OwnApps.strip(apps).filter { !it.isWork }.groupBy { it.key.packageName }
        fun keyOf(pkg: String): AppKey? {
            val entries = byPkg[pkg] ?: return null
            val main = mainClass[pkg]
            return (entries.firstOrNull { it.key.className == main } ?: entries.minBy { it.key.className }).key
        }
        val dock = LinkedHashSet<AppKey>()
        for (pkg in dockPackages) {
            if (dock.size >= HomeLayout.DOCK_MAX) break
            pkg?.let { keyOf(it) }?.let { dock += it }
        }
        val page = LinkedHashSet<AppKey>()
        for (alternatives in seed) {
            if (page.size >= PAGE_MAX) break
            val key = alternatives.firstNotNullOfOrNull { keyOf(it) } ?: continue
            if (key !in dock) page += key
        }
        return HomeLayout(dock.toList(), listOf(page.toList()))
    }
}
