package com.markfoundry.shelf.ui

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController

/**
 * System bar, cutout and keyboard insets in pixels. [gestureBottom] is the system's own bottom gesture strip;
 * [gestureLeft] and [gestureRight] are the Back gesture zones (0 with 3-button navigation).
 */
data class Bars(
    val top: Int, val bottom: Int, val left: Int, val right: Int, val ime: Int,
    val gestureBottom: Int = 0, val gestureLeft: Int = 0, val gestureRight: Int = 0,
) {
    companion object {
        val NONE = Bars(0, 0, 0, 0, 0)
    }
}

object Insets {
    /**
     * Edge to edge with transparent bars on every API level (enforced on 35+, set by hand on 30 to 34).
     * [navScrim]: the system draws its see-through scrim behind 3-button navigation (never with gestures), so
     * scrolled content does not run under the buttons. Home keeps a clear bar over its dock.
     */
    @Suppress("DEPRECATION")
    fun edgeToEdge(activity: Activity, navScrim: Boolean = false) {
        val w = activity.window
        w.setDecorFitsSystemWindows(false)
        w.statusBarColor = Color.TRANSPARENT
        w.navigationBarColor = Color.TRANSPARENT
        w.isNavigationBarContrastEnforced = navScrim
        w.isStatusBarContrastEnforced = false
    }

    /** Dark status and nav icons over a light background, light icons otherwise. Call after setContentView. */
    fun applyBarAppearance(activity: Activity, lightBackground: Boolean) {
        try {
            val c = activity.window.decorView.windowInsetsController ?: return
            val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            c.setSystemBarsAppearance(if (lightBackground) mask else 0, mask)
        } catch (e: RuntimeException) {
            android.util.Log.w("Shelf", "Insets.applyBarAppearance: failed", e)
        }
    }

    fun isNight(cfg: Configuration) = cfg.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** Calls [block] with the current bars every time the insets change. */
    fun listen(view: View, block: (Bars) -> Unit) {
        view.setOnApplyWindowInsetsListener { _, wi ->
            val sys = wi.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val ime = wi.getInsets(WindowInsets.Type.ime())
            val gesture = wi.getInsets(WindowInsets.Type.mandatorySystemGestures())
            val sides = wi.getInsets(WindowInsets.Type.systemGestures())
            block(Bars(sys.top, sys.bottom, sys.left, sys.right, ime.bottom, gesture.bottom, sides.left, sides.right))
            wi
        }
        view.requestApplyInsets()
    }
}
