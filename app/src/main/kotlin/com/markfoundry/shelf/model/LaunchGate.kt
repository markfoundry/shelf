package com.markfoundry.shelf.model

/**
 * Drops a second launch of the same app within [windowMs] (a fast double tap would start it twice and count two
 * launches). Keyed by package and profile. Times are a monotonic clock in ms. Not thread safe: main thread only.
 */
class LaunchGate(private val windowMs: Long = WINDOW_MS) {
    private val last = HashMap<String, Long>()

    /** True when a launch of [pkg] in profile [user] may go ahead at [now]; it is then remembered. */
    fun allow(pkg: String, user: String, now: Long): Boolean {
        val k = "$pkg#$user"
        val prev = last[k]
        if (prev != null && now >= prev && now - prev < windowMs) return false
        last[k] = now
        if (last.size > 64) last.entries.removeAll { now - it.value >= windowMs }
        return true
    }

    companion object {
        const val WINDOW_MS = 500L
    }
}
