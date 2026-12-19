package com.markfoundry.shelf.model

import com.markfoundry.shelf.group.AppFacts
import com.markfoundry.shelf.group.Category
import com.markfoundry.shelf.group.ExportDevice
import com.markfoundry.shelf.group.Overrides
import com.markfoundry.shelf.group.PlatformCategory
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportsTest {
    private val device = ExportDevice(tableVersion = 3, model = "SM-S921E", sdk = 37, date = "2026-12-19")

    private fun entry(pkg: String, label: String, cat: Category, reason: String, serial: Long = 0, system: Boolean = false, installer: String? = null, platform: Int = PlatformCategory.UNDEFINED) =
        AppEntry(
            AppKey(pkg, "$pkg.Main", serial), label, AppFacts(pkg, label, platform, isSystem = system, installer = installer),
            cat, reason, 0, system, serial != 0L, false,
        )

    private val bank = entry("com.zz.bank", "ZZ Bank", Category.FINANCE, "keyword: bank*", installer = "com.android.vending")
    private val odd = entry("com.qq.odd", "Odd", Category.OTHER, "other")
    private val oddWork = entry("com.qq.odd", "Odd", Category.OTHER, "other", serial = 10)
    private val mail = entry("com.mail", "Mail", Category.PRODUCTIVITY, "override")
    private val sys = entry("com.sys.tool", "Tool", Category.UTILITIES, "system", system = true, platform = PlatformCategory.PRODUCTIVITY)
    private val own = entry(OwnApps.PACKAGE, "Shelf Settings", Category.UTILITIES, "table: com.markfoundry.shelf")
    private val apps = listOf(bank, odd, oddWork, mail, sys, own)
    private val snapshot = Snapshot.EMPTY.copy(apps = apps, version = 4, overrides = Overrides().with("com.mail", Category.PRODUCTIVITY).with("com.gone", Category.GAMES))

    @Test fun uncategorisedExportHasTheExactFormatOfThePlan() {
        assertEquals(
            "# shelf other-export v1\n" +
                "# table=3 model=SM-S921E sdk=37 date=2026-12-19 apps=5 other=2\n" +
                "com.qq.odd\tOdd\tUNDEFINED\t-\tuser\towner\n" +
                "com.qq.odd\tOdd\tUNDEFINED\t-\tuser\twork\n",
            Exports.text(Exports.Kind.UNCATEGORISED, snapshot, device),
        )
    }

    @Test fun everythingExportListsEveryAppWithCategoryAndReason() {
        assertEquals(
            "# shelf all-export v1\n" +
                "# table=3 model=SM-S921E sdk=37 date=2026-12-19 apps=5 other=2\n" +
                "com.mail\tMail\tUNDEFINED\t-\tuser\towner\tproductivity\toverride\n" +
                "com.qq.odd\tOdd\tUNDEFINED\t-\tuser\towner\tother\tother\n" +
                "com.qq.odd\tOdd\tUNDEFINED\t-\tuser\twork\tother\tother\n" +
                "com.sys.tool\tTool\tPRODUCTIVITY\t-\tsystem\towner\tutilities\tsystem\n" +
                "com.zz.bank\tZZ Bank\tUNDEFINED\tcom.android.vending\tuser\towner\tfinance\tkeyword: bank*\n",
            Exports.text(Exports.Kind.EVERYTHING, snapshot, device),
        )
    }

    @Test fun overridesExportIsReadyToPasteWithLabels() {
        assertEquals("p com.gone games\np com.mail productivity   # Mail\n", Exports.text(Exports.Kind.OVERRIDES, snapshot, device))
    }

    @Test fun labelsPreferThePersonalCopy() {
        val w = entry("com.x", "Work X", Category.OTHER, "other", serial = 10)
        val p = entry("com.x", "X", Category.OTHER, "other")
        assertEquals("X", Exports.labels(listOf(w, p))["com.x"])
    }

    @Test fun uncategorisedMeansNoLayerPlacedItNotAFoldedFolder() {
        // A one-app Education folder folds into the Other tile, but the app keeps its category: not uncategorised.
        val edu = entry("com.edu", "Edu", Category.EDUCATION, "keyword: learn*")
        assertEquals(listOf(odd), Exports.uncategorised(listOf(edu, odd)))
    }

    @Test fun filterMatchesEveryWordInLabelPackageCategoryOrReason() {
        val list = listOf(bank, odd, oddWork, mail, sys)
        assertEquals(listOf(bank), Exports.filter(list, "finance"))
        assertEquals(listOf(bank), Exports.filter(list, "  BANK  zz "))
        assertEquals(listOf(oddWork), Exports.filter(list, "odd work"))
        assertEquals(listOf(mail), Exports.filter(list, "override"))
        // The reason as the rows show it (Opus m1, Fable M6 finding 6).
        assertEquals(listOf(mail), Exports.filter(list, "choice"))
        assertEquals(listOf(mail), Exports.filter(list, "Your Choice"))
        assertEquals(listOf(odd, oddWork), Exports.filter(list, "no rule"))
        assertEquals("your choice", Exports.how(mail))
        assertEquals("no rule matched", Exports.how(odd))
        assertEquals("keyword: bank*", Exports.how(bank))
        assertEquals(list, Exports.filter(list, "   "))
        assertEquals(emptyList<AppEntry>(), Exports.filter(list, "nothing-like-this"))
    }
}
