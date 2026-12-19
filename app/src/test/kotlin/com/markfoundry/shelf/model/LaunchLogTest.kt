package com.markfoundry.shelf.model

import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class LaunchLogTest {
    private val k1 = AppKey("com.a", "com.a.Main", 0)
    private val k2 = AppKey("com.b", "com.b.Main", 10)

    @Test fun appKeyFlatFormRoundTrips() {
        assertEquals("com.b/com.b.Main#10", k2.flat())
        assertEquals(k2, AppKey.parse(k2.flat()))
        for (bad in listOf("", "com.a", "com.a/", "/cls#0", "com.a/cls#", "com.a/cls#x", "com.a#0")) assertNull(bad, AppKey.parse(bad))
    }

    @Test fun encodeDecodeRoundTrip() {
        val launches = listOf(Launch(1000, k1), Launch(2000, k2))
        val text = LaunchLog.encode(launches)
        assertEquals("v1\n1000\tcom.a/com.a.Main#0\n2000\tcom.b/com.b.Main#10\n", text)
        assertEquals(launches, LaunchLog.decode(text))
    }

    @Test fun badLinesAreSkippedButAWrongVersionThrows() {
        val text = "v1\n1000\tcom.a/com.a.Main#0\ngarbage\nnotanumber\tcom.a/x#0\n3000\tbroken\n4000\tcom.b/com.b.Main#10\n"
        assertEquals(listOf(Launch(1000, k1), Launch(4000, k2)), LaunchLog.decode(text))
        assertEquals(emptyList<Launch>(), LaunchLog.decode(""))
        try {
            LaunchLog.decode("v9\n1\tcom.a/com.a.Main#0")
            fail("unknown version must throw")
        } catch (e: IllegalArgumentException) {
            // expected
        }
    }

    @Test fun compactionKeepsTheNewest3000OncePast4000() {
        assertFalse(LaunchLog.needsCompaction(4000))
        assertTrue(LaunchLog.needsCompaction(4001))
        val many = (1..4001).map { Launch(it.toLong(), if (it % 2 == 0) k1 else k2) }
        val kept = LaunchLog.compact(many)
        assertEquals(3000, kept.size)
        assertEquals(1002L, kept.first().time)
        assertEquals(4001L, kept.last().time)
        // Small logs are left alone.
        assertEquals(many.take(10), LaunchLog.compact(many.take(10)))
    }

    @Test fun scorerIgnoresLaunchesOlderThanFourteenDaysOrInTheFuture() {
        val day = 86_400_000L
        val now = 30 * day
        val utc = TimeZone.getTimeZone("UTC")
        val s = UsageScorer.scores(listOf(Launch(now - 15 * day, k1), Launch(now + day, k1), Launch(now, k2)), now, utc)
        assertNull(s[k1])
        // A launch right now, same time of day: 1 * 2.
        assertEquals(2.0, s[k2]!!, 1e-9)
    }

    @Test fun scoreHalvesEveryThreeDays() {
        val day = 86_400_000L
        val now = 30 * day
        val utc = TimeZone.getTimeZone("UTC")
        val s = UsageScorer.scores(listOf(Launch(now - 3 * day, k1), Launch(now - 6 * day, k2)), now, utc)
        assertEquals(1.0, s[k1]!!, 1e-9) // 0.5 * tod 2
        assertEquals(0.5, s[k2]!!, 1e-9) // 0.25 * tod 2
    }

    @Test fun timeOfDayWindowWrapsAroundMidnight() {
        assertEquals(2.0, UsageScorer.tod(23 * 60 + 30, 0 * 60 + 50), 0.0) // 80 minutes apart across midnight
        assertEquals(1.0, UsageScorer.tod(22 * 60, 0 * 60), 0.0) // 120 minutes
        assertEquals(2.0, UsageScorer.tod(600, 690), 0.0) // exactly 90
        assertEquals(1.0, UsageScorer.tod(600, 691), 0.0)
    }
}
