package com.markfoundry.shelf.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SnapshotGuardTest {
    private fun snap(v: Int) = Snapshot.EMPTY.copy(version = v)

    @Test fun aSnapshotThatFailsToDrawGoesBackToTheLastGoodOne() {
        val g = SnapshotGuard()
        val good = snap(1)
        g.offer(good)
        g.drawn()
        val bad = snap(2)
        assertSame(bad, g.offer(bad))
        assertSame(good, g.fault())
        assertSame(good, g.current)
        // The bad version is never shown again; newer ones are tried.
        assertNull(g.offer(bad))
        val next = snap(3)
        assertSame(next, g.offer(next))
        g.drawn()
        assertSame(next, g.lastGood)
    }

    @Test fun aFaultOnTheLastGoodSnapshotRetriesThenShowsNothing() {
        val g = SnapshotGuard()
        val s = snap(1)
        g.offer(s)
        g.drawn()
        // A one-off fault: show it again.
        assertSame(s, g.fault())
        g.drawn()
        assertSame(s, g.fault())
        assertSame(s, g.fault())
        // Three in a row without a good frame: give up on it.
        assertEquals(0, g.fault().version)
        assertNull(g.offer(s))
        assertEquals(4, g.faults)
    }

    @Test fun aGoodFrameResetsTheRetries() {
        val g = SnapshotGuard()
        val s = snap(5)
        g.offer(s)
        g.drawn()
        repeat(10) {
            assertSame(s, g.fault())
            g.drawn()
        }
    }

    @Test fun anOlderSnapshotArrivingLateIsIgnored() {
        val g = SnapshotGuard()
        val v5 = snap(5)
        g.offer(v5)
        assertNull(g.offer(snap(4)))
        assertSame(v5, g.current)
        // The same version again (an activity coming back to the front) is shown again.
        assertSame(v5, g.offer(v5))
    }

    @Test fun aFaultBeforeAnythingDrewShowsEmpty() {
        val g = SnapshotGuard()
        g.offer(snap(1))
        assertEquals(0, g.fault().version)
        assertNull(g.offer(snap(1)))
    }
}
