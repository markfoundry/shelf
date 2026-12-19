package com.markfoundry.shelf.group

/** One app as it appears in an export. [profile] is "owner" or "work". */
data class ExportRow(
    val packageName: String,
    val label: String,
    val platformCategory: Int,
    val installer: String?,
    val isSystem: Boolean,
    val profile: String,
    val category: Category,
    val reason: String,
)

/** Device line of the export header. [date] is yyyy-mm-dd. */
data class ExportDevice(val tableVersion: Int, val model: String, val sdk: Int, val date: String)

/** The three plain-text exports that feed the bundled table. Pure text, no Android. */
object Exporter {
    fun uncategorised(rows: List<ExportRow>, device: ExportDevice): String {
        val other = sorted(rows.filter { it.category == Category.OTHER })
        return buildString {
            append("# shelf other-export v1\n")
            append(deviceLine(device, rows.size, other.size))
            for (r in other) append(columns(r)).append('\n')
        }
    }

    fun everything(rows: List<ExportRow>, device: ExportDevice): String = buildString {
        append("# shelf all-export v1\n")
        append(deviceLine(device, rows.size, rows.count { it.category == Category.OTHER }))
        for (r in sorted(rows)) append(columns(r)).append('\t').append(r.category.id).append('\t').append(clean(r.reason)).append('\n')
    }

    /** Ready-to-paste table lines. [labels] maps package to a label for the trailing comment. */
    fun overrides(overrides: Overrides, labels: Map<String, String>): String = buildString {
        for ((pkg, cat) in overrides.byPackage.toSortedMap()) {
            append("p ").append(pkg).append(' ').append(cat.id)
            labels[pkg]?.takeIf { it.isNotBlank() }?.let { append("   # ").append(clean(it)) }
            append('\n')
        }
    }

    private fun deviceLine(d: ExportDevice, apps: Int, other: Int) =
        "# table=${d.tableVersion} model=${clean(d.model).replace(' ', '_')} sdk=${d.sdk} date=${d.date} apps=$apps other=$other\n"

    private fun columns(r: ExportRow) = listOf(
        r.packageName, clean(r.label), PlatformCategory.name(r.platformCategory),
        r.installer ?: "-", if (r.isSystem) "system" else "user", r.profile,
    ).joinToString("\t")

    private fun sorted(rows: List<ExportRow>) = rows.sortedWith(compareBy({ it.packageName }, { it.profile }))

    // Tabs and line breaks would break the columns.
    private fun clean(s: String) = s.replace(Regex("[\t\r\n]+"), " ").trim()
}
