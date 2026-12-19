package com.markfoundry.shelf.model

/** What happens to one home entry when the app list is reloaded. */
sealed interface Fate {
    data object Keep : Fate
    data object Drop : Fate

    /** The app is still there under another launcher entry (an alias switch, a renamed activity). */
    data class Swap(val to: AppKey) : Fate
}

/** What the system says about the profile of an entry that is not loaded. */
enum class ProfileState {
    /** The profile no longer exists. */
    GONE,

    /** Available, unlocked, not paused, and its app list loaded without error. */
    LIVE,

    /** Paused, locked, failed to load, or unknown: its entries are never dropped. */
    ASLEEP,
}

/** What the system says about the package of an entry that is not loaded. */
enum class PackageState { MISSING, DISABLED, INSTALLED, UNKNOWN }

/**
 * Home entries whose app is not loaded. Without this they stay in layout.txt for good, invisible, and still count
 * against the dock and page limits.
 */
object LayoutRepair {
    /**
     * The fate of [key]. [sibling] is a loaded entry of the same package in the same profile, if any.
     * [full] is true on a full reload: only then may an entry with no loaded sibling be dropped, because a single
     * package callback can see a short empty list. [profile] and [pkg] are asked only when needed (Binder calls).
     */
    fun fate(
        key: AppKey, self: String, loaded: Set<AppKey>, sibling: () -> AppKey?, full: Boolean,
        profile: () -> ProfileState, pkg: () -> PackageState,
    ): Fate {
        if (OwnApps.isOwn(key, self)) return Fate.Drop
        if (key in loaded) return Fate.Keep
        sibling()?.let { return Fate.Swap(it) }
        if (!full) return Fate.Keep
        return when (profile()) {
            ProfileState.GONE -> Fate.Drop
            ProfileState.ASLEEP -> Fate.Keep
            ProfileState.LIVE -> when (pkg()) {
                PackageState.MISSING, PackageState.DISABLED -> Fate.Drop
                PackageState.INSTALLED, PackageState.UNKNOWN -> Fate.Keep
            }
        }
    }

    /** Applies [fate] to every key in place. A swap onto a key already on home (or already used) drops the old key. */
    fun repair(l: HomeLayout, fate: (AppKey) -> Fate): HomeLayout {
        val taken = HashSet(l.keys)
        fun map(k: AppKey): AppKey? = when (val f = fate(k)) {
            Fate.Keep -> k
            Fate.Drop -> null
            is Fate.Swap -> f.to.takeIf { taken.add(it) }
        }
        val next = l.copy(dock = l.dock.mapNotNull(::map), pages = l.pages.map { p -> p.mapNotNull(::map) }).cleanup()
        return if (next == l) l else next
    }
}
