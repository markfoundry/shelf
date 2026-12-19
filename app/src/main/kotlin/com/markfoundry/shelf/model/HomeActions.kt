package com.markfoundry.shelf.model

/** Settings actions on the home layout, pure so they are tested on the JVM. */
object HomeActions {
    /** "Add all apps to Home": every personal app not on home yet, A to Z, appended after the last icon. */
    fun addAll(layout: HomeLayout, apps: List<AppEntry>, self: String = OwnApps.PACKAGE): HomeLayout {
        var l = layout
        for (a in SearchRanker.azOrder(OwnApps.strip(apps, self).filter { !it.isWork })) if (a.key !in l) l = l.append(a.key)
        return l
    }

    /**
     * "New apps go to: Home": the launcher entries of a freshly installed [pkg] in the owner profile go to the end of
     * the last page. Work profile installs, Shelf itself and entries already on home are left alone.
     */
    fun addNew(layout: HomeLayout, apps: List<AppEntry>, pkg: String, serial: Long, ownerSerial: Long, self: String = OwnApps.PACKAGE): HomeLayout {
        if (serial != ownerSerial || pkg == self) return layout
        var l = layout
        for (a in apps) if (a.key.packageName == pkg && a.key.userSerial == serial && a.key !in l) l = l.append(a.key)
        return l
    }
}
