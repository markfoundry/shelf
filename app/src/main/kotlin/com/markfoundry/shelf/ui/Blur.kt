package com.markfoundry.shelf.ui

import android.app.Activity
import android.os.Build
import android.util.Log
import android.view.Window
import android.view.WindowManager
import java.util.function.Consumer

/**
 * Optional blur of the wallpaper behind the standalone Library (Settings switch, default off; API 31+, only while
 * the system allows cross-window blur; battery saver turns it off). FLAG_BLUR_BEHIND, set once when the Library
 * starts and cleared when it stops, never per frame. On the emulator it blurs the wallpaper but is not clearly
 * better than the scrim alone, so the owner decides on the phone. The scrim stays as it is either way.
 */
class Blur(private val activity: Activity) {
    var active = false
        private set
    private var window: Window? = null
    private var listener: Any? = null

    fun start(w: Window, wanted: Boolean) {
        if (!wanted || Build.VERSION.SDK_INT < 31) return
        window = w
        try {
            val wm = activity.getSystemService(WindowManager::class.java) ?: return
            val l = Consumer<Boolean> { on -> apply(on) }
            listener = l
            // Called at once with the current state, then on every change.
            wm.addCrossWindowBlurEnabledListener(l)
        } catch (e: RuntimeException) {
            Log.w("Shelf", "Blur.start: failed", e)
        }
    }

    fun stop() {
        if (Build.VERSION.SDK_INT < 31) return
        @Suppress("UNCHECKED_CAST")
        val l = listener as? Consumer<Boolean> ?: return
        listener = null
        try {
            activity.getSystemService(WindowManager::class.java)?.removeCrossWindowBlurEnabledListener(l)
        } catch (e: RuntimeException) {
            Log.w("Shelf", "Blur.stop: failed", e)
        }
        apply(false)
    }

    private fun apply(on: Boolean) {
        if (Build.VERSION.SDK_INT < 31) return
        try {
            val w = window ?: return
            val r = (RADIUS_DP * activity.resources.displayMetrics.density).toInt()
            if (on) w.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND) else w.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            w.attributes = w.attributes.apply { blurBehindRadius = if (on) r else 0 }
        } catch (e: RuntimeException) {
            Log.w("Shelf", "Blur.apply: failed", e)
            return
        }
        active = on
    }

    private companion object {
        const val RADIUS_DP = 24f
    }
}
