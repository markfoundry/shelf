package com.markfoundry.shelf.group

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class GroupingTableTest {
    private fun errorsOf(text: String): List<String> = try {
        GroupingTable.parse(text)
        fail("expected a TableException")
        emptyList()
    } catch (e: TableException) {
        e.errors
    }

    @Test fun parsesAllThreeKindsWithCommentsAndTabs() {
        val t = GroupingTable.parse(
            """
            # header comment
            version 3

            p com.whatsapp social          # trailing comment
            p	com.phonepe.app	finance
            x com.supercell. games
            x com.supercell.extra. other
            k finance bank* UPI
            k finance wallet
            """.trimIndent(),
        )
        assertEquals(3, t.version)
        assertEquals(Category.SOCIAL, t.exact["com.whatsapp"])
        assertEquals(Category.FINANCE, t.exact["com.phonepe.app"])
        assertEquals(listOf("bank*", "upi", "wallet"), t.keywords[Category.FINANCE])
        // Longest prefix first.
        assertEquals("com.supercell.extra.", t.prefixes.first().first)
        assertEquals("com.supercell.extra." to Category.OTHER, t.prefixMatch("com.supercell.extra.game"))
        assertEquals("com.supercell." to Category.GAMES, t.prefixMatch("com.supercell.clash"))
        assertNull(t.prefixMatch("com.supercel"))
    }

    @Test fun keywordStarIsAPrefixAndPlainWordsMatchWholeTokens() {
        val t = GroupingTable.parse("version 1\nk finance bank* upi")
        assertEquals("bank*", t.keywordHit(Category.FINANCE, "banking"))
        assertEquals("bank*", t.keywordHit(Category.FINANCE, "bank"))
        assertEquals("upi", t.keywordHit(Category.FINANCE, "upi"))
        assertNull(t.keywordHit(Category.FINANCE, "upiapp"))
        assertNull(t.keywordHit(Category.SOCIAL, "bank"))
    }

    @Test fun rejectsUnknownKindWithItsLineNumber() {
        assertEquals(listOf("line 3: unknown kind 'q'"), errorsOf("version 1\np a.b social\nq a.c social"))
    }

    @Test fun rejectsUnknownCategory() {
        assertEquals(listOf("line 2: unknown category 'banking'"), errorsOf("version 1\np a.b banking"))
        assertEquals(listOf("line 2: unknown category 'money'"), errorsOf("version 1\nk money cash"))
    }

    @Test fun rejectsABareStarKeyword() {
        // "*" alone would match every word of every app.
        assertEquals(listOf("line 2: a keyword needs letters before '*'"), errorsOf("version 1\nk finance bank* *"))
        assertEquals(listOf("line 2: a keyword needs letters before '*'"), errorsOf("version 1\nk social **"))
    }

    @Test fun rejectsDuplicateExactAndPrefixKeys() {
        val errs = errorsOf("version 1\np a.b social\np a.b finance\nx a. games\nx a. other")
        assertEquals(listOf("line 3: duplicate p key 'a.b'", "line 5: duplicate x key 'a.'"), errs)
    }

    @Test fun samePackageAsExactAndPrefixIsAllowed() {
        val t = GroupingTable.parse("version 1\np a.b social\nx a.b games")
        assertEquals(Category.SOCIAL, t.exact["a.b"])
    }

    @Test fun rejectsMissingOrBadVersionAndShortLines() {
        assertEquals(listOf("no version line"), errorsOf("p a.b social"))
        assertEquals(listOf("line 1: version needs one number"), errorsOf("version one"))
        assertEquals(listOf("line 2: p needs a package and a category"), errorsOf("version 1\np a.b"))
        assertEquals(listOf("line 2: k needs a category and at least one word"), errorsOf("version 1\nk finance"))
        assertEquals(listOf("line 2: second version line"), errorsOf("version 1\nversion 2"))
    }

    @Test fun reportsEveryErrorNotJustTheFirst() {
        assertEquals(3, errorsOf("version 1\nz\np a nope\nx b").size)
    }

    @Test fun shippedTableParsesWithEnoughEntries() {
        val t = GroupingTable.parse(File("src/main/assets/grouping/table.txt").readText())
        assertTrue("at least 150 p lines, got ${t.exact.size}", t.exact.size >= 150)
        val withKeywords = Category.entries.filter { it != Category.OTHER && !t.keywords[it].isNullOrEmpty() }
        assertEquals("a k line for each of the 12 categories", 12, withKeywords.size)
        assertTrue(t.prefixes.size >= 10)
        // Spot checks from every starter list.
        mapOf(
            "com.whatsapp" to Category.SOCIAL, "com.google.android.gm" to Category.PRODUCTIVITY, "com.phonepe.app" to Category.FINANCE,
            "com.android.settings" to Category.UTILITIES, "com.sec.android.app.camera" to Category.CREATIVITY,
            "com.netflix.mediaclient" to Category.ENTERTAINMENT, "in.swiggy.android" to Category.SHOPPING,
            "com.google.android.apps.maps" to Category.TRAVEL, "org.wikipedia" to Category.READING, "com.strava" to Category.HEALTH,
            "com.chess" to Category.GAMES, "com.duolingo" to Category.EDUCATION, "com.markfoundry.shelf" to Category.UTILITIES,
        ).forEach { (pkg, cat) -> assertEquals(pkg, cat, t.exact[pkg]) }
    }

    @Test fun everyStarterPackageOfThePlanIsInTheShippedTable() {
        val plan = File("../docs/PLAN.md").takeIf { it.isFile } ?: return
        val t = GroupingTable.parse(File("src/main/assets/grouping/table.txt").readText())
        val section = plan.readText().substringAfter("Starter `p` entries").substringBefore("Starter `x` entries")
        var count = 0
        for (line in section.lines()) {
            val m = Regex("^- (\\w+): (.*)$").find(line.trim()) ?: continue
            val cat = Category.fromId(m.groupValues[1])!!
            for (pkg in m.groupValues[2].split(',').map { it.trim() }.filter { it.isNotEmpty() }) {
                assertEquals(pkg, cat, t.exact[pkg])
                count++
            }
        }
        assertTrue("found the starter lists ($count)", count >= 300)
    }
}
