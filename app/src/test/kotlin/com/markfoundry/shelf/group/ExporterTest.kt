package com.markfoundry.shelf.group

import org.junit.Assert.assertEquals
import org.junit.Test

class ExporterTest {
    private val device = ExportDevice(tableVersion = 2, model = "SM-S921E", sdk = 37, date = "2026-12-19")

    private val rows = listOf(
        ExportRow("com.zz.thing", "Zz\tThing", PlatformCategory.UNDEFINED, null, false, "owner", Category.OTHER, "other"),
        ExportRow("com.whatsapp", "WhatsApp", PlatformCategory.SOCIAL, "com.android.vending", false, "work", Category.SOCIAL, "table: com.whatsapp"),
        ExportRow("com.whatsapp", "WhatsApp", PlatformCategory.SOCIAL, "com.android.vending", false, "owner", Category.SOCIAL, "table: com.whatsapp"),
        ExportRow("com.aa.tool", "Aa Tool", PlatformCategory.GAME, "com.sec.android.app.samsungapps", true, "owner", Category.OTHER, "other"),
    )

    @Test fun uncategorisedExport() {
        assertEquals(
            "# shelf other-export v1\n" +
                "# table=2 model=SM-S921E sdk=37 date=2026-12-19 apps=4 other=2\n" +
                "com.aa.tool\tAa Tool\tGAME\tcom.sec.android.app.samsungapps\tsystem\towner\n" +
                "com.zz.thing\tZz Thing\tUNDEFINED\t-\tuser\towner\n",
            Exporter.uncategorised(rows, device),
        )
    }

    @Test fun everythingExportAddsCategoryAndReasonSortedByPackageThenProfile() {
        assertEquals(
            "# shelf all-export v1\n" +
                "# table=2 model=SM-S921E sdk=37 date=2026-12-19 apps=4 other=2\n" +
                "com.aa.tool\tAa Tool\tGAME\tcom.sec.android.app.samsungapps\tsystem\towner\tother\tother\n" +
                "com.whatsapp\tWhatsApp\tSOCIAL\tcom.android.vending\tuser\towner\tsocial\ttable: com.whatsapp\n" +
                "com.whatsapp\tWhatsApp\tSOCIAL\tcom.android.vending\tuser\twork\tsocial\ttable: com.whatsapp\n" +
                "com.zz.thing\tZz Thing\tUNDEFINED\t-\tuser\towner\tother\tother\n",
            Exporter.everything(rows, device),
        )
    }

    @Test fun overridesExportIsReadyToPasteIntoTheTable() {
        val o = Overrides().with("com.zz.thing", Category.HEALTH).with("com.gone.app", Category.GAMES)
        val text = Exporter.overrides(o, mapOf("com.zz.thing" to "Zz Thing"))
        assertEquals("p com.gone.app games\np com.zz.thing health   # Zz Thing\n", text)
        // And the lines parse as table lines.
        val t = GroupingTable.parse("version 9\n$text")
        assertEquals(Category.HEALTH, t.exact["com.zz.thing"])
    }

    @Test fun modelWithSpacesStaysOneField() {
        val text = Exporter.uncategorised(emptyList(), device.copy(model = "Pixel 9 Pro"))
        assertEquals("# shelf other-export v1\n# table=2 model=Pixel_9_Pro sdk=37 date=2026-12-19 apps=0 other=0\n", text)
    }
}
