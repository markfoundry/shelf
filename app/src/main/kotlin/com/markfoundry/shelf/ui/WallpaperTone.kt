package com.markfoundry.shelf.ui

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Whether the system wallpaper is light enough for dark text and dark status bar icons
 * ([WallpaperColors.HINT_SUPPORTS_DARK_TEXT], API 31+; older versions say no). The hint covers the whole image.
 * Re-read when the wallpaper colours change; [onChange] runs on the main thread.
 */
class WallpaperTone(context: Context, private val onChange: () -> Unit) {
    private val wm: WallpaperManager? = try {
        WallpaperManager.getInstance(context.applicationContext)
    } catch (e: RuntimeException) {
        null
    }
    private val main = Handler(Looper.getMainLooper())
    private var listening = false
    private val listener = WallpaperManager.OnColorsChangedListener { colors, which ->
        if (which and WallpaperManager.FLAG_SYSTEM != 0) {
            val next = darkTextOf(colors)
            if (next != darkText) {
                darkText = next
                onChange()
            }
        }
    }

    var darkText: Boolean = read()
        private set

    fun start() {
        if (listening || wm == null) return
        try {
            wm.addOnColorsChangedListener(listener, main)
            listening = true
        } catch (e: RuntimeException) {
            Log.w("Shelf", "WallpaperTone.start: failed", e)
        }
        // The wallpaper may have changed while we were not listening.
        val now = read()
        if (now != darkText) {
            darkText = now
            onChange()
        }
    }

    fun stop() {
        if (!listening) return
        listening = false
        try {
            wm?.removeOnColorsChangedListener(listener)
        } catch (e: RuntimeException) {
            Log.w("Shelf", "WallpaperTone.stop: failed", e)
        }
    }

    private fun read(): Boolean = try {
        darkTextOf(wm?.getWallpaperColors(WallpaperManager.FLAG_SYSTEM))
    } catch (e: RuntimeException) {
        Log.w("Shelf", "WallpaperTone.read: failed", e)
        false
    }

    private fun darkTextOf(c: WallpaperColors?): Boolean {
        if (c == null || Build.VERSION.SDK_INT < 31) return false
        val dark = c.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0
        Log.i("Shelf", "WallpaperTone.darkTextOf: hints=${c.colorHints} darkText=$dark")
        return dark
    }
}
