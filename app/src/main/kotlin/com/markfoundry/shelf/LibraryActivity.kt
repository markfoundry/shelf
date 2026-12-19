package com.markfoundry.shelf

import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.ViewTreeObserver
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.widget.FrameLayout
import com.markfoundry.shelf.ui.Blur
import com.markfoundry.shelf.ui.FaultInjector
import com.markfoundry.shelf.ui.GuardLayout
import com.markfoundry.shelf.ui.Insets
import com.markfoundry.shelf.ui.Theme
import com.markfoundry.shelf.ui.WallpaperTone
import com.markfoundry.shelf.ui.library.LibraryController

/**
 * The "App Library" app: the Library alone (search, tiles, panels, launch) over the wallpaper, opened from its
 * launcher icon, the Quick Settings tile or the side key, while One UI Home stays the default home. singleTask:
 * one instance; a new launch closes search or a panel and shows the top. Back closes search or a panel, then
 * leaves through the system's default Back (with the predictive animation on Android 13 and later).
 */
class LibraryActivity : Activity() {
    private lateinit var shelf: ShelfApp
    private lateinit var library: LibraryController
    private lateinit var root: GuardLayout
    private lateinit var tone: WallpaperTone
    private lateinit var blur: Blur
    private var started = false

    /** An OnBackInvokedCallback on API 33+, registered only while something is open; typed Any for API 30 to 32. */
    private var backCallback: Any? = null
    private var backRegistered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shelf = ShelfApp.of(this)
        Insets.edgeToEdge(this, navScrim = true)
        tone = WallpaperTone(this) { rebuild() }
        blur = Blur(this)
        if (Build.VERSION.SDK_INT >= 33) backCallback = OnBackInvokedCallback { library.handleBack() }
        build()
        debugIntent(intent)
    }

    /** Debug builds: `--ez shelf.fault true` arms one view fault and publishes a fresh snapshot (M6 guard check). */
    private fun debugIntent(i: Intent?) {
        if (applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0) return
        if (i?.getBooleanExtra("shelf.fault", false) == true) {
            FaultInjector.pending = true
            shelf.repository.debugRefreshCaches()
        }
        if (i?.getBooleanExtra("shelf.refresh", false) == true) shelf.repository.debugRefreshCaches()
    }

    private fun build() {
        val t = Theme(this, tone.darkText)
        val overlays = FrameLayout(this)
        library = LibraryController(this, t, overlays, homeActions = false)
        root = GuardLayout(this, onDrawn = { library.onDrawn() }) { library.onFault() }
        library.onOverlayChanged = { updateBack() }
        library.onMenuChanged = { updateBack() }
        root.addView(library.page)
        root.addView(overlays)
        Insets.listen(root) { library.setBars(it) }
        setContentView(root)
        Insets.applyBarAppearance(this, lightBackground = !t.night)
        library.page.scrimFraction = 1f
        updateBack()
        if (started) library.start()
    }

    private fun rebuild() {
        library.closeAll(animated = false)
        library.stop()
        build()
    }

    override fun onStart() {
        super.onStart()
        started = true
        library.start()
        // The snapshot at hand is from the last visit; Suggestions and the order refresh as the Library shows. Hold
        // the first frame for that fresh snapshot (capped), so the tiles never reshuffle after the first frame. A
        // cold start has nothing to show yet and never waits.
        if (shelf.repository.snapshot.version > 0) holdFirstFrame()
        holdToken += 1
        val token = holdToken
        shelf.repository.setLibraryOnScreen(true) { if (token == holdToken) releaseFrame(fresh = true) }
        // After the on-show publish, so a 6-hour safety reload never delays the first frame.
        shelf.repository.reloadIfStale()
        tone.start()
        blur.start(window, shelf.repository.prefs.blurLibrary)
    }

    private var hold: ViewTreeObserver.OnPreDrawListener? = null
    /** Only the ready call of the latest start may release the hold. */
    private var holdToken = 0
    private var holdAt = 0L
    private val holdTimeout = Runnable { releaseFrame(fresh = false) }

    private fun holdFirstFrame() {
        releaseFrame(fresh = false)
        val l = ViewTreeObserver.OnPreDrawListener { false }
        try {
            window.decorView.viewTreeObserver.addOnPreDrawListener(l)
        } catch (e: RuntimeException) {
            Log.w("Shelf", "LibraryActivity.holdFirstFrame: failed", e)
            return
        }
        hold = l
        holdAt = SystemClock.uptimeMillis()
        window.decorView.postDelayed(holdTimeout, HOLD_MS)
    }

    private fun releaseFrame(fresh: Boolean) {
        val l = hold ?: return
        hold = null
        val decor = window.decorView
        decor.removeCallbacks(holdTimeout)
        try {
            // The observer of the attached window, not the one the listener was added to before attach.
            decor.viewTreeObserver.removeOnPreDrawListener(l)
        } catch (e: RuntimeException) {
            Log.w("Shelf", "LibraryActivity.releaseFrame: failed", e)
        }
        decor.invalidate()
        Log.i("Shelf", "LibraryActivity.releaseFrame: held ${SystemClock.uptimeMillis() - holdAt} ms, fresh=$fresh")
    }

    override fun onStop() {
        super.onStop()
        releaseFrame(fresh = false)
        started = false
        tone.stop()
        blur.stop()
        library.closeAll(animated = false)
        library.stop()
        shelf.repository.setLibraryOnScreen(false)
    }

    /** The icon, the tile or the side key again: back to a clean Library at the top. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        debugIntent(intent)
        library.closeAll(animated = hasWindowFocus())
        library.page.scrollToTop()
    }

    /** Back is ours only while search, a panel or a menu is open; otherwise the system leaves the app. */
    private fun updateBack() {
        if (Build.VERSION.SDK_INT < 33) return
        val cb = backCallback as? OnBackInvokedCallback ?: return
        val open = library.isOverlayOpen || library.isMenuOpen
        try {
            if (open && !backRegistered) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
            if (!open && backRegistered) onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb)
            backRegistered = open
        } catch (e: RuntimeException) {
            android.util.Log.w("Shelf", "LibraryActivity.updateBack: failed", e)
        }
    }

    @Deprecated("API 30 to 32 only; 33+ uses the OnBackInvokedCallback")
    override fun onBackPressed() {
        @Suppress("DEPRECATION")
        if (!library.handleBack()) super.onBackPressed()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        rebuild()
    }

    override fun onDestroy() {
        releaseFrame(fresh = false)
        library.stop()
        tone.stop()
        blur.stop()
        if (Build.VERSION.SDK_INT >= 33 && backRegistered) {
            (backCallback as? OnBackInvokedCallback)?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        }
        super.onDestroy()
    }

    private companion object {
        /** Longest wait for the fresh snapshot before the first frame (the publish includes the usage query). */
        const val HOLD_MS = 150L
    }
}
