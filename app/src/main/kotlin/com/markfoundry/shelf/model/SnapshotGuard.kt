package com.markfoundry.shelf.model

/**
 * The last good snapshot. A snapshot is good once a frame showing it was drawn without a view fault.
 * A fault on a snapshot that never drew: it is rejected for good and the screen goes back to the last good one.
 * A fault on the last good snapshot itself: it is shown again (views rebuilt) up to [RETRIES] times in a row, then
 * rejected too, and the screen shows nothing rather than crash. Newer snapshots are always tried.
 */
class SnapshotGuard {
    var current: Snapshot = Snapshot.EMPTY
        private set
    var lastGood: Snapshot = Snapshot.EMPTY
        private set
    private val rejected = HashSet<Int>()
    private var inARow = 0
    var faults = 0
        private set

    /** A new snapshot came in: the one to show, or null to keep the current one (it failed before, or is older). */
    fun offer(s: Snapshot): Snapshot? {
        // A late delivery of an older snapshot (a listener added while a newer one was being posted) is ignored.
        if (s.version in rejected || s.version < current.version) return null
        current = s
        return s
    }

    /** A frame showing [current] was drawn without a fault. */
    fun drawn() {
        if (current.version in rejected) return
        lastGood = current
        inARow = 0
    }

    /** A view fault while [current] was on screen: what to show instead. */
    fun fault(): Snapshot {
        faults++
        val c = current
        if (c.version != lastGood.version) {
            if (c.version > 0) rejected += c.version
            current = lastGood
            return lastGood
        }
        if (++inARow <= RETRIES) return c
        if (c.version > 0) rejected += c.version
        lastGood = Snapshot.EMPTY
        current = Snapshot.EMPTY
        return Snapshot.EMPTY
    }

    companion object {
        const val RETRIES = 2
    }
}
