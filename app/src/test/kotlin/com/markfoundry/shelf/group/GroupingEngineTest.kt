package com.markfoundry.shelf.group

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupingEngineTest {
    private val table = GroupingTable.parse(
        """
        version 1
        p com.exact.app social
        p com.both.app travel
        x com.both. games
        x com.pre. games
        x com.pre.fin. finance
        k social chat dating
        k productivity notes
        k finance bank* pay
        k utilities settings
        k creativity photo*
        k shopping food
        k games game*
        """.trimIndent(),
    )

    private fun facts(
        pkg: String = "com.unknown.thing", label: String = "Thing", platform: Int = PlatformCategory.UNDEFINED,
        gameFlag: Boolean = false, system: Boolean = false, signals: Set<String> = emptySet(),
    ) = AppFacts(pkg, label, platform, gameFlag, system, signals)

    private fun classify(f: AppFacts, o: Overrides = Overrides()) = GroupingEngine.classify(f, table, o)

    // ---- each layer alone ----

    @Test fun overrideLayer() {
        val r = classify(facts(pkg = "com.exact.app"), Overrides(mapOf("com.exact.app" to Category.HEALTH)))
        assertEquals(GroupResult(Category.HEALTH, Layer.OVERRIDE), r)
        assertEquals("override", r.reason)
    }

    @Test fun tableLayer() {
        val r = classify(facts(pkg = "com.exact.app"))
        assertEquals(Category.SOCIAL, r.category)
        assertEquals("table: com.exact.app", r.reason)
    }

    @Test fun prefixLayerPicksTheLongestPrefix() {
        assertEquals(GroupResult(Category.FINANCE, Layer.PREFIX, "com.pre.fin."), classify(facts(pkg = "com.pre.fin.trade")))
        assertEquals(GroupResult(Category.GAMES, Layer.PREFIX, "com.pre."), classify(facts(pkg = "com.pre.other")))
    }

    @Test fun platformLayerMapsEveryCategory() {
        val expected = mapOf(
            PlatformCategory.GAME to Category.GAMES, PlatformCategory.AUDIO to Category.ENTERTAINMENT,
            PlatformCategory.VIDEO to Category.ENTERTAINMENT, PlatformCategory.IMAGE to Category.CREATIVITY,
            PlatformCategory.SOCIAL to Category.SOCIAL, PlatformCategory.NEWS to Category.READING,
            PlatformCategory.MAPS to Category.TRAVEL, PlatformCategory.PRODUCTIVITY to Category.PRODUCTIVITY,
            PlatformCategory.ACCESSIBILITY to Category.UTILITIES,
        )
        for ((p, cat) in expected) {
            val r = classify(facts(platform = p))
            assertEquals(PlatformCategory.name(p), cat, r.category)
            assertEquals("platform: ${PlatformCategory.name(p)}", r.reason)
        }
        assertEquals(GroupResult(Category.GAMES, Layer.PLATFORM, "game flag"), classify(facts(gameFlag = true)))
    }

    @Test fun unknownPlatformValueFallsThrough() {
        assertEquals(Layer.OTHER, classify(facts(platform = 42)).layer)
    }

    @Test fun weakProductivityGivesWayToFinanceKeywords() {
        val r = classify(facts(label = "Neo Bank", platform = PlatformCategory.PRODUCTIVITY))
        assertEquals(Category.FINANCE, r.category)
        assertEquals(Layer.PLATFORM, r.layer)
        assertEquals("platform: PRODUCTIVITY, keyword: bank*", r.reason)
        // Other keywords do not override a platform productivity.
        assertEquals(Category.PRODUCTIVITY, classify(facts(label = "Food Notes", platform = PlatformCategory.PRODUCTIVITY)).category)
        // Only productivity is weak: a platform social stays social.
        assertEquals(Category.SOCIAL, classify(facts(label = "Bank", platform = PlatformCategory.SOCIAL)).category)
    }

    @Test fun signalLayerUsesThePriorityOrder() {
        assertEquals(GroupResult(Category.SOCIAL, Layer.SIGNAL, "dialer"), classify(facts(signals = setOf("browser", "dialer", "contacts"))))
        assertEquals(GroupResult(Category.CREATIVITY, Layer.SIGNAL, "camera"), classify(facts(signals = setOf("gallery", "camera", "files"))))
        assertEquals(GroupResult(Category.UTILITIES, Layer.SIGNAL, "browser"), classify(facts(signals = setOf("vpn", "browser"))))
        assertEquals(GroupResult(Category.READING, Layer.SIGNAL, "weather"), classify(facts(signals = setOf("weather"))))
        assertEquals(GroupResult(Category.HEALTH, Layer.SIGNAL, "fitness"), classify(facts(signals = setOf("fitness", "weather"))))
    }

    @Test fun keywordLayerScoresLabelHitsAboveThePackage() {
        // Label "Photo" (3) beats package "food" (1).
        val r = classify(facts(pkg = "com.food.x", label = "Photo Lab"))
        assertEquals(GroupResult(Category.CREATIVITY, Layer.KEYWORD, "photo*"), r)
        // Two package hits (2) still lose to one label hit (3).
        assertEquals(Category.GAMES, classify(facts(pkg = "com.food.pay", label = "Gamezone")).category)
    }

    @Test fun keywordTieGoesToTheEarlierCategory() {
        // social (chat) and finance (pay) both score 3: social is declared first.
        assertEquals(Category.SOCIAL, classify(facts(label = "Pay Chat")).category)
        assertEquals(Category.SOCIAL, classify(facts(label = "Chat Pay")).category)
        // Package-only tie: 1 each, productivity (notes) before finance (bank).
        assertEquals(Category.PRODUCTIVITY, classify(facts(pkg = "com.bank.notes", label = "Zz")).category)
    }

    @Test fun keywordNeedsAtLeastOneHit() {
        assertNull(GroupingEngine.keyword(facts(label = "Zentrix"), table))
        assertEquals("bank* pay", GroupingEngine.keyword(facts(label = "Banking Pay"), table)?.rule)
    }

    @Test fun systemThenOther() {
        assertEquals(GroupResult(Category.UTILITIES, Layer.SYSTEM), classify(facts(label = "Zz", system = true)))
        assertEquals(GroupResult(Category.OTHER, Layer.OTHER), classify(facts(label = "Zz")))
        assertEquals("other", classify(facts(label = "Zz")).reason)
    }

    // ---- precedence: override > table > prefix > platform > signal > keyword > system ----

    @Test fun precedenceChain() {
        val all = facts(
            pkg = "com.both.app", label = "Chat", platform = PlatformCategory.NEWS, system = true, signals = setOf("camera"),
        )
        assertEquals(Layer.OVERRIDE, classify(all, Overrides(mapOf("com.both.app" to Category.EDUCATION))).layer)
        assertEquals(GroupResult(Category.TRAVEL, Layer.TABLE, "com.both.app"), classify(all))
        val noTable = all.copy(packageName = "com.both.zz")
        assertEquals(Layer.PREFIX, classify(noTable).layer)
        val noPrefix = all.copy(packageName = "com.zz.zz")
        assertEquals(GroupResult(Category.READING, Layer.PLATFORM, "NEWS"), classify(noPrefix))
        val noPlatform = noPrefix.copy(platformCategory = PlatformCategory.UNDEFINED)
        assertEquals(GroupResult(Category.CREATIVITY, Layer.SIGNAL, "camera"), classify(noPlatform))
        val noSignal = noPlatform.copy(signals = emptySet())
        assertEquals(GroupResult(Category.SOCIAL, Layer.KEYWORD, "chat"), classify(noSignal))
        val noKeyword = noSignal.copy(label = "Zz")
        assertEquals(Layer.SYSTEM, classify(noKeyword).layer)
        assertEquals(Layer.OTHER, classify(noKeyword.copy(isSystem = false)).layer)
    }

    @Test fun overridesFollowThePackageNotTheLabel() {
        val o = Overrides(mapOf("com.zz.zz" to Category.GAMES))
        assertEquals(Category.GAMES, classify(facts(pkg = "com.zz.zz", label = "Bank"), o).category)
        assertEquals(Category.FINANCE, classify(facts(pkg = "com.zz.other", label = "Bank"), o).category)
    }

    // ---- fixtures against the shipped table ----

    private val shipped by lazy { GroupingTable.parse(File("src/main/assets/grouping/table.txt").readText()) }

    private fun tsv(name: String): List<List<String>> =
        javaClass.getResource("/$name")!!.readText().lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { it.split('\t') }

    private fun fixtureFacts(r: List<String>): AppFacts {
        assertEquals("7 columns: $r", 7, r.size)
        val (pkg, label, platform, signals, system) = r
        return AppFacts(
            packageName = pkg, label = label,
            platformCategory = when (platform) {
                "-", "flag" -> PlatformCategory.UNDEFINED
                else -> PlatformCategory.fromName(platform) ?: error("bad platform $platform")
            },
            isGameFlag = platform == "flag",
            isSystem = system == "y",
            signals = if (signals == "-") emptySet() else signals.split(',').toSet(),
        )
    }

    /** Untuned unknown apps: Other is allowed, a wrong category is not. The Other share is only reported. */
    @Test fun holdoutAppsAreNeverPutInAWrongCategory() {
        val rows = tsv("fixture_holdout.tsv")
        val wrong = ArrayList<String>()
        var other = 0
        for (r in rows) {
            val got = GroupingEngine.classify(fixtureFacts(r), shipped)
            if (got.category == Category.OTHER) other++
            else if (got.category.id != r[5]) wrong += "${r[0]} (${r[1]}): want ${r[5]}, got ${got.category.id} (${got.reason})"
        }
        report("holdout", "${rows.size} rows, ${wrong.size} wrong, $other in other (${"%.1f".format(100.0 * other / rows.size)}%)", wrong)
        assertTrue("holdout wrong guesses:\n" + wrong.joinToString("\n"), wrong.isEmpty())
    }

    @Test fun fixtureAppsAllLandWhereExpected() {
        val rows = tsv("fixture_apps.tsv")
        assertTrue("at least 60 rows, got ${rows.size}", rows.size >= 60)
        val failures = ArrayList<String>()
        var nonNonsense = 0
        var nonNonsenseOther = 0
        for (r in rows) {
            val pkg = r[0]
            val label = r[1]
            val expected = r[5]
            val got = GroupingEngine.classify(fixtureFacts(r), shipped)
            if (r[6] != "nonsense") {
                nonNonsense++
                if (got.category == Category.OTHER) nonNonsenseOther++
            }
            if (got.category.id != expected) failures += "$pkg ($label): want $expected, got ${got.category.id} (${got.reason})"
        }
        val share = 100.0 * nonNonsenseOther / nonNonsense
        report("fixture_apps", "${rows.size} rows, ${failures.size} wrong, non-nonsense in other: $nonNonsenseOther of $nonNonsense (${"%.1f".format(share)}%)", failures)
        assertTrue("fixture failures:\n" + failures.joinToString("\n"), failures.isEmpty())
        assertTrue("no more than 5% of non-nonsense rows in other, got $share", share <= 5.0)
    }

    /** The owner's real S24 launcher list (lead input, 2026-12-19). No labels are known, so only package facts count. */
    @Test fun realPhoneAppsLandWhereExpected() {
        val rows = tsv("fixture_real_phone.tsv")
        assertEquals(88, rows.size)
        val failures = ArrayList<String>()
        var checked = 0
        var inOther = 0
        for (r in rows) {
            val pkg = r[0]
            val expected = r[1]
            if (expected == "any") continue
            checked++
            val allowed = expected.split('|').filter { it != "any" }.map { Category.fromId(it) ?: error("bad category $it") }
            val system = SYSTEM_PREFIXES.any { pkg.startsWith(it) }
            val got = GroupingEngine.classify(AppFacts(pkg, "", isSystem = system), shipped)
            if (got.category == Category.OTHER) inOther++
            if (got.category !in allowed && !expected.contains("any")) failures += "$pkg: want $expected, got ${got.category.id} (${got.reason})"
            else if (got.category == Category.OTHER) failures += "$pkg: in other (${got.reason})"
        }
        report("real_phone", "$checked checked rows, ${failures.size} wrong, $inOther in other", failures)
        assertTrue("real phone failures:\n" + failures.joinToString("\n"), failures.isEmpty())
    }

    private fun report(name: String, summary: String, failures: List<String>) {
        val text = "$name: $summary\n" + failures.joinToString("") { "  $it\n" }
        println(text)
        File("build/grouping-report-$name.txt").apply { parentFile?.mkdirs() }.writeText(text)
    }

    private companion object {
        val SYSTEM_PREFIXES = listOf("com.samsung.", "com.sec.", "com.google.android.", "com.android.")
    }
}
