package com.markfoundry.shelf

import android.app.Activity
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.markfoundry.shelf.ui.Insets
import com.markfoundry.shelf.ui.Theme
import com.markfoundry.shelf.ui.library.LibraryController

/**
 * The "App Library" launcher icon: the Library alone (search, tiles, panels, launch) without making Shelf the
 * default home. A normal activity: Back closes the panel or search first, then finishes.
 */
class LibraryActivity : Activity() {
    private lateinit var shelf: ShelfApp
    private lateinit var library: LibraryController
    private var started = false
    private var backCallback: Any? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shelf = ShelfApp.of(this)
        Insets.edgeToEdge(this)
        build()
        if (Build.VERSION.SDK_INT >= 33) {
            val cb = OnBackInvokedCallback { handleBack() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
            backCallback = cb
        }
    }

    private fun build() {
        val theme = Theme(this)
        val root = FrameLayout(this)
        val overlays = FrameLayout(this)
        library = LibraryController(this, theme, overlays, homeActions = false)
        library.page.scrimFraction = 1f
        root.addView(library.page)
        root.addView(overlays)
        Insets.listen(root) { library.setBars(it) }
        setContentView(root)
        Insets.applyBarAppearance(this, lightBackground = !theme.night)
        if (started) library.start()
    }

    override fun onStart() {
        super.onStart()
        started = true
        library.start()
        shelf.repository.reloadIfStale()
        shelf.repository.setLibraryOnScreen(true)
    }

    override fun onStop() {
        super.onStop()
        started = false
        library.closeAll(animated = false)
        library.stop()
        shelf.repository.setLibraryOnScreen(false)
    }

    private fun handleBack() {
        if (!library.handleBack()) finish()
    }

    @Deprecated("API 30 to 32 only; 33+ uses the OnBackInvokedCallback")
    override fun onBackPressed() = handleBack()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        library.closeAll(animated = false)
        library.stop()
        build()
    }

    override fun onDestroy() {
        library.stop()
        if (Build.VERSION.SDK_INT >= 33) (backCallback as? OnBackInvokedCallback)?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        super.onDestroy()
    }
}
