package com.markfoundry.shelf.model

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageScorerTest {
    private val owner = 0L
    private fun k(pkg: String, serial: Long = owner) = AppKey(pkg, "$pkg.Main", serial)

    @Test fun withoutUsageAccessTheLaunchLogIsUsedAsIs() {
        val log = listOf(Launch(1, k("a")), Launch(2, k("b", 10)))
        assertEquals(log, UsageScorer.inputs(log, null, owner))
    }

    @Test fun withUsageAccessTheOwnerComesFromUsageAndWorkFromTheLog() {
        val log = listOf(Launch(1, k("a")), Launch(2, k("w", 10)), Launch(3, k("a")))
        val usage = listOf(Launch(5, k("b")), Launch(6, k("c")))
        assertEquals(usage + Launch(2, k("w", 10)), UsageScorer.inputs(log, usage, owner))
        // Empty usage (access on, nothing recorded yet) still replaces the owner's log.
        assertEquals(listOf(Launch(2, k("w", 10))), UsageScorer.inputs(log, emptyList(), owner))
    }

    @Test fun eventsCollapseRepeatsAndDropShelfAndUnknownPackages() {
        val known = setOf("p.mail", "p.chat")
        val events = listOf(
            UsageEvent(1, "p.mail", "p.mail.Inbox"),
            UsageEvent(2, "p.mail", "p.mail.Compose"), // same app, second screen: one launch
            UsageEvent(3, "com.markfoundry.shelf", "x.Home"), // back home
            UsageEvent(4, "p.mail", "p.mail.Inbox"), // a new launch
            UsageEvent(5, "p.service", null), // no launcher entry
            UsageEvent(6, "p.chat", "p.chat.Main"),
        )
        val out = UsageScorer.launchesFromEvents(events, "com.markfoundry.shelf") { e -> if (e.packageName in known) k(e.packageName) else null }
        assertEquals(listOf(Launch(1, k("p.mail")), Launch(4, k("p.mail")), Launch(6, k("p.chat"))), out)
    }

    @Test fun scoresFromUsageFeedTheSameScorer() {
        val day = 86_400_000L
        val now = 20 * day
        val usage = listOf(Launch(now - day, k("a")), Launch(now - 2 * day, k("a")), Launch(now - day, k("b")))
        val s = UsageScorer.scores(UsageScorer.inputs(emptyList(), usage, owner), now, TimeZone.getTimeZone("UTC"))
        assertTrue(s[k("a")]!! > s[k("b")]!!)
        // Older than 14 days counts nothing.
        assertTrue(UsageScorer.scores(listOf(Launch(now - 15 * day, k("c"))), now, TimeZone.getTimeZone("UTC")).isEmpty())
    }
}
