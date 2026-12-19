package com.markfoundry.shelf.data

import android.Manifest
import android.app.AppOpsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Process
import android.os.UserManager
import android.provider.Settings
import android.util.Log
import com.markfoundry.shelf.model.UsageEvent

/**
 * Optional Suggestions source: ACTIVITY_RESUMED events from UsageStatsManager, only with usage access.
 * It only sees the calling user (the owner profile). Every call is guarded and falls back to null.
 */
class UsageSource(context: Context) {
    private val app = context.applicationContext

    // Deprecated on API 36 but still the documented check for usage access; guarded, so a removal reads as off.
    @Suppress("DEPRECATION")
    fun hasAccess(): Boolean = try {
        val ops = app.getSystemService(AppOpsManager::class.java)
        val mode = ops?.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), app.packageName)
        when (mode) {
            AppOpsManager.MODE_ALLOWED -> true
            AppOpsManager.MODE_DEFAULT -> app.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
            else -> false
        }
    } catch (e: RuntimeException) {
        Log.w(TAG, "UsageSource.hasAccess: failed", e)
        false
    } catch (e: LinkageError) {
        // A method removed on a newer Android: read as no access, never stop the snapshot.
        Log.w(TAG, "UsageSource.hasAccess: failed", e)
        false
    }

    /** Resumed events of the last [days] days, oldest first. Null without access, when the user is locked, or on error. */
    fun events(now: Long, days: Int = DAYS): List<UsageEvent>? {
        if (!hasAccess()) return null
        return try {
            if (app.getSystemService(UserManager::class.java)?.isUserUnlocked == false) return null
            val usm = app.getSystemService(UsageStatsManager::class.java) ?: return null
            val q = usm.queryEvents(now - days * DAY_MS, now) ?: return null
            val out = ArrayList<UsageEvent>()
            val e = UsageEvents.Event()
            while (q.hasNextEvent()) {
                q.getNextEvent(e)
                if (e.eventType == UsageEvents.Event.ACTIVITY_RESUMED) out += UsageEvent(e.timeStamp, e.packageName ?: continue, e.className)
            }
            out
        } catch (e: RuntimeException) {
            Log.w(TAG, "UsageSource.events: failed", e)
            null
        } catch (e: LinkageError) {
            Log.w(TAG, "UsageSource.events: failed", e)
            null
        }
    }

    companion object {
        private const val TAG = "Shelf"
        const val DAYS = 7
        private const val DAY_MS = 86_400_000L

        /** Opens Settings > Usage access, on Shelf's own page when the system supports it. */
        fun openSettings(context: Context): Boolean {
            val withPkg = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            for (i in listOf(withPkg, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))) {
                try {
                    context.startActivity(i)
                    return true
                } catch (e: RuntimeException) {
                    Log.w(TAG, "UsageSource.openSettings: ${i.data} failed", e)
                }
            }
            return false
        }
    }
}
