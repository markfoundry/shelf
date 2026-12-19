package com.markfoundry.shelf

import android.app.Application
import android.content.Context
import com.markfoundry.shelf.data.AppRepository
import com.markfoundry.shelf.data.IconCache

/** Owns the one AppRepository and IconCache shared by Home, Library and Settings. */
class ShelfApp : Application() {
    val icons: IconCache by lazy { IconCache(this) { repository } }
    val repository: AppRepository by lazy { AppRepository(this) { pkg, serial -> icons.invalidate(pkg, serial) } }

    /** The home page when HomeActivity was last destroyed, and when (uptime ms): a quick re-create keeps it. */
    var lastHomePage = 0
    var lastHomePageAt = 0L

    companion object {
        fun of(context: Context): ShelfApp = context.applicationContext as ShelfApp
    }
}
