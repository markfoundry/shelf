package com.markfoundry.shelf.ui

/**
 * Debug builds only: `am start ... --ez shelf.fault true` arms one view fault in the first tile draw of the next snapshot, to check that
 * the root GuardLayout catches it and the last good snapshot comes back. Release builds never arm it.
 */
object FaultInjector {
    /** Set by the debug intent: arm on the next snapshot the Library renders. */
    @Volatile var pending = false
    @Volatile var armed = false

    /** Called when the Library renders a new snapshot. */
    fun onRender() {
        if (!pending) return
        pending = false
        armed = true
    }

    fun check() {
        if (!armed) return
        armed = false
        throw IllegalStateException("FaultInjector: injected view fault")
    }
}
