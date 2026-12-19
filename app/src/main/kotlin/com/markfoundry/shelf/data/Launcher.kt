package com.markfoundry.shelf.data

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.net.Uri
import android.os.UserHandle
import android.os.UserManager
import android.util.Log
import android.view.View
import android.widget.Toast

/** Starts apps, App info and the uninstall dialog. Every call is guarded: a home app must never crash. */
object Launcher {
    private const val TAG = "Shelf"

    /**
     * Returns true when the start call went through. [local] is the icon rect inside [source], in view pixels;
     * null means the whole view.
     */
    fun start(
        context: Context, component: ComponentName, user: UserHandle,
        source: View?, local: Rect? = null, paused: Boolean = false,
    ): Boolean {
        if (paused && unpause(context, user)) return false
        val r = source?.let { local ?: Rect(0, 0, it.width, it.height) }
        val bounds = source?.let { v -> boundsOf(v).let { Rect(it.left + r!!.left, it.top + r.top, it.left + r.right, it.top + r.bottom) } }
        val opts = source?.let {
            try {
                ActivityOptions.makeClipRevealAnimation(it, r!!.left, r.top, r.width(), r.height()).toBundle()
            } catch (e: RuntimeException) {
                null
            }
        }
        return try {
            val la = context.getSystemService(LauncherApps::class.java)
            la.startMainActivity(component, user, bounds, opts)
            true
        } catch (e: RuntimeException) {
            // SecurityException, ActivityNotFoundException, IllegalStateException (locked profile) and friends.
            fail(context, "start", component, e)
        }
    }

    fun appInfo(context: Context, component: ComponentName, user: UserHandle, source: View?) {
        try {
            context.getSystemService(LauncherApps::class.java)
                .startAppDetailsActivity(component, user, source?.let { boundsOf(it) }, null)
        } catch (e: RuntimeException) {
            fail(context, "appInfo", component, e)
        }
    }

    fun uninstall(context: Context, packageName: String, user: UserHandle) {
        try {
            val i = Intent(Intent.ACTION_DELETE, Uri.fromParts("package", packageName, null))
                .putExtra(Intent.EXTRA_USER, user)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(i)
        } catch (e: RuntimeException) {
            Log.w(TAG, "Launcher.uninstall: failed for $packageName", e)
            toast(context, "Cannot uninstall this app")
        }
    }

    /** A paused work profile: ask to turn it back on. True when the request was made. */
    fun unpause(context: Context, user: UserHandle): Boolean = try {
        context.getSystemService(UserManager::class.java).requestQuietModeEnabled(false, user)
        true
    } catch (e: RuntimeException) {
        Log.w(TAG, "Launcher.unpause: failed", e)
        toast(context, "Work apps are paused")
        true
    }

    private fun boundsOf(v: View): Rect {
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        return Rect(loc[0], loc[1], loc[0] + v.width, loc[1] + v.height)
    }

    private fun fail(context: Context, what: String, component: ComponentName, e: Exception): Boolean {
        Log.w(TAG, "Launcher.$what: failed for ${component.flattenToShortString()}", e)
        toast(context, "Cannot open this app")
        return false
    }

    private fun toast(context: Context, text: String) {
        try {
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Launcher.toast: failed", e)
        }
    }
}
