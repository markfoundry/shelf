package com.markfoundry.shelf.model

import com.markfoundry.shelf.group.Category
import com.markfoundry.shelf.group.ExportDevice
import com.markfoundry.shelf.group.ExportRow
import com.markfoundry.shelf.group.Exporter
import com.markfoundry.shelf.group.Layer

/** The three exports of the assignment screen, built from a snapshot. Pure; the screen adds sharing and copying. */
object Exports {
    enum class Kind(val title: String) {
        UNCATEGORISED("Shelf uncategorised apps"),
        OVERRIDES("Shelf category choices"),
        EVERYTHING("Shelf apps and categories"),
    }

    fun rows(apps: List<AppEntry>): List<ExportRow> = OwnApps.strip(apps).map {
        ExportRow(
            it.key.packageName, it.label, it.facts.platformCategory, it.facts.installer, it.isSystem,
            if (it.isWork) "work" else "owner", it.category, it.reason,
        )
    }

    /** Package to label for the overrides comments: the personal copy's label when there is one. */
    fun labels(apps: List<AppEntry>): Map<String, String> {
        val out = HashMap<String, String>()
        for (a in apps.sortedBy { it.isWork }) out.putIfAbsent(a.key.packageName, a.label)
        return out
    }

    fun text(kind: Kind, s: Snapshot, device: ExportDevice): String = when (kind) {
        Kind.UNCATEGORISED -> Exporter.uncategorised(rows(s.apps), device)
        Kind.EVERYTHING -> Exporter.everything(rows(s.apps), device)
        Kind.OVERRIDES -> Exporter.overrides(s.overrides, labels(s.apps))
    }

    /**
     * The "All apps" filter: every word of [query] must appear in the label, the package, the category title or id,
     * the reason as shown ([how]) or as stored (accents and case ignored). Keeps the order of [apps].
     */
    fun filter(apps: List<AppEntry>, query: String): List<AppEntry> {
        val words = SearchRanker.fold(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return apps
        return apps.filter { a ->
            val hay = SearchRanker.fold("${a.label} ${a.key.packageName} ${a.category.title} ${a.category.id} ${how(a)} ${a.reason}${if (a.isWork) " work" else ""}")
            words.all { it in hay }
        }
    }

    /** How the app was placed, as the Categories rows show it. */
    fun how(a: AppEntry): String = when {
        a.isOverride -> "your choice"
        a.reason == Layer.OTHER.id -> "no rule matched"
        else -> a.reason
    }

    /** The "Uncategorised" tab: apps no layer could place (not the ones a small folder moved into Other). */
    fun uncategorised(apps: List<AppEntry>): List<AppEntry> = apps.filter { it.category == Category.OTHER }
}
