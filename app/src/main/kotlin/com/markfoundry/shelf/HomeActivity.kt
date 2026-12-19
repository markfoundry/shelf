package com.markfoundry.shelf

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.res.Configuration
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.markfoundry.shelf.data.AppRepository
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.data.Launcher
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import com.markfoundry.shelf.model.HomeLayout
import com.markfoundry.shelf.model.Slot
import com.markfoundry.shelf.model.Snapshot
import com.markfoundry.shelf.model.SnapshotGuard
import com.markfoundry.shelf.ui.Bars
import com.markfoundry.shelf.ui.DockView
import com.markfoundry.shelf.ui.DragController
import com.markfoundry.shelf.ui.DragLayer
import com.markfoundry.shelf.ui.GestureEdges
import com.markfoundry.shelf.ui.GuardLayout
import com.markfoundry.shelf.ui.HomeGeometry
import com.markfoundry.shelf.ui.HomePageView
import com.markfoundry.shelf.ui.IconView
import com.markfoundry.shelf.ui.Insets
import com.markfoundry.shelf.ui.PageDots
import com.markfoundry.shelf.ui.PagerLayout
import com.markfoundry.shelf.ui.PopupMenuView
import com.markfoundry.shelf.ui.Theme
import com.markfoundry.shelf.ui.TopScrimView
import com.markfoundry.shelf.ui.WallpaperTone
import com.markfoundry.shelf.ui.library.IconHolder
import com.markfoundry.shelf.ui.library.LibraryController
import com.markfoundry.shelf.ui.library.ScrimView

/**
 * The HOME activity: home pages (4 x 6 flow grid), the dock and page dots, and the App Library as the last page,
 * plus an overlay layer (search, panel, menus) and the drag layer on top. It never finishes: Back and HOME close
 * what is open and go back to page 1.
 */
class HomeActivity : Activity(), IconView.Host, DragController.Host {
    private lateinit var shelf: ShelfApp
    private lateinit var root: DragLayer
    override lateinit var pager: PagerLayout
        private set
    override lateinit var dock: DockView
        private set
    private lateinit var dots: PageDots
    private lateinit var library: LibraryController
    private lateinit var theme: Theme
    private lateinit var scrim: ScrimView
    private lateinit var topScrim: TopScrimView
    private lateinit var tone: WallpaperTone
    private lateinit var drag: DragController
    private val pages = ArrayList<HomePageView>()
    override var geometry: HomeGeometry? = null
        private set
    private var bars = Bars.NONE
    private var started = false
    private var lightBars: Boolean? = null
    private var snapshot: Snapshot = Snapshot.EMPTY
    private val homeGuard = SnapshotGuard()
    /** The layout on screen: the snapshot's, or the result of a drop until the next snapshot arrives. */
    private var shown: HomeLayout = HomeLayout()
    /** An empty page added past the last one during a drag. */
    private var dragPage = false
    /** Snapshot version when the last drop was committed (-1: the drag was cancelled). */
    private var dropVersion = -1
    private var pulling = false
    /** 1 = home content fully shown, 0 = hidden under the search. */
    private var veil = 1f
    private var veilAnim: android.animation.ValueAnimator? = null
    private var libraryFraction = 0f
    private var libraryVisible: Boolean? = null

    /** An OnBackInvokedCallback on API 33+; typed Any so API 30 to 32 never load the class. */
    private var backCallback: Any? = null
    private val listener = AppRepository.Listener { onSnapshot(it) }
    private val iconListener = IconCache.Listener { key -> redrawIcons(key) }
    private val debug get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    private val libraryIndex get() = pager.pageCount - 1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        shelf = ShelfApp.of(this)
        Insets.edgeToEdge(this)
        tone = WallpaperTone(this) { rebuild() }
        // Re-created within seconds (a navigation mode change): stay on the same page.
        val recent = SystemClock.uptimeMillis() - shelf.lastHomePageAt < RECREATE_MS
        build(page = if (recent) shelf.lastHomePage else 0)
        if (Build.VERSION.SDK_INT >= 33) {
            val cb = OnBackInvokedCallback { handleBack() }
            onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
            backCallback = cb
        }
        shelf.repository.addListener(listener)
        shelf.icons.addListener(iconListener)
        shelf.repository.useHome()
        debugIntent(intent)
    }

    /** Builds every view for the current configuration; also used after a light/dark or font change. */
    private fun build(page: Int) {
        theme = Theme(this, tone.darkText)
        root = DragLayer(this)
        val overlays = FrameLayout(this)
        library = LibraryController(this, theme, overlays, homeActions = true)
        library.onOverlayChanged = {
            updateBars()
            updateGestureExclusion()
        }
        library.onMenuChanged = { updateGestureExclusion() }
        library.onSearchCover = { cover, animate -> setVeil(1f - cover, animate) }
        veil = 1f
        pager = PagerLayout(this)
        pages.clear()
        pager.addView(library.page)
        pager.listener = object : PagerLayout.Listener {
            override fun onPageScroll(position: Float) {
                val f = (position - (libraryIndex - 1)).coerceIn(0f, 1f)
                scrim.fraction = f
                dots.position = position
                libraryFraction = f
                applyFades()
                updateBars()
                // Suggestions refresh as the Library starts to come in, not after it has settled on screen.
                if (started) setLibraryVisible(f > 0f)
            }

            override fun onPageSettled(page: Int) {
                if (started) setLibraryVisible(page == libraryIndex)
            }

            override fun onPull(phase: Int, dy: Float, vy: Float) = onSearchPull(phase, dy, vy)

            override fun onSwipeUp() = openLibrary()
        }
        scrim = ScrimView(this, theme)
        topScrim = TopScrimView(this, theme)
        library.page.scrimFraction = 0f
        dots = PageDots(this, theme)
        dock = DockView(this, theme, shelf.icons, this)
        drag = DragController(root, theme, shelf.icons, this)
        root.drag = drag
        val match = ViewGroup.LayoutParams.MATCH_PARENT
        root.addView(scrim, match, match)
        root.addView(topScrim, match, match)
        root.addView(pager, match, match)
        root.addView(dots, match, match)
        root.addView(dock, match, match)
        root.addView(overlays, match, match)
        Insets.listen(root) { b ->
            bars = b
            topScrim.barTop = b.top
            library.setBars(b)
            pager.topGuard = b.top
            pager.bottomGuard = maxOf(b.bottom, b.gestureBottom)
            root.post { relayoutHome() }
        }
        root.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) root.post { relayoutHome() }
        }
        // A view bug on new data shows the last good snapshot instead of crashing the home app.
        val guarded = GuardLayout(this, onDrawn = {
            homeGuard.drawn()
            library.onDrawn()
        }) { onViewFault() }
        guarded.addView(root, match, match)
        setContentView(guarded)
        lightBars = null
        homeGuard.offer(shelf.repository.snapshot)?.let { render(it, force = true) }
        pager.snapTo(page, animate = false)
        scrim.fraction = if (page == libraryIndex) 1f else 0f
        updateBars()
        if (started) library.start()
    }

    /** New geometry after insets or size changes. */
    private fun relayoutHome() {
        val w = root.width
        val h = root.height
        if (w == 0 || h == 0) return
        updateGestureExclusion()
        val g = HomeGeometry(w, h, bars, theme)
        geometry = g
        for (p in pages) p.geometry = g
        dock.geometry = g
        dots.geometry = g
    }

    // ---- snapshots ----

    private fun onSnapshot(s: Snapshot) {
        homeGuard.offer(s)?.let { render(it, force = false) }
    }

    private fun onViewFault() {
        drag.cancel()
        library.onFault()
        render(homeGuard.fault(), force = true)
        Log.w("Shelf", "HomeActivity.onViewFault: back to v${snapshot.version} after ${homeGuard.faults} faults")
    }

    /** Home views follow the snapshot, except while a drag runs (the drag ends by showing the real layout). */
    private fun render(s: Snapshot, force: Boolean) {
        snapshot = s
        if (drag.busy && !force) return
        shown = s.layout
        renderHome()
    }

    private fun renderHome() {
        val s = snapshot
        val count = shown.pages.size + if (dragPage) 1 else 0
        setHomePageCount(count.coerceAtLeast(1))
        for ((i, p) in pages.withIndex()) p.setApps(shown.pages.getOrNull(i).orEmpty().mapNotNull { s.byKey[it] })
        dock.setApps(shown.dock.mapNotNull { s.byKey[it] })
        dots.homePages = pages.size
        // Dock and the current page first.
        shelf.icons.prefetch(dock.apps + (pages.getOrNull(pager.currentPage)?.apps ?: emptyList()))
        shelf.icons.prefetch(pages.flatMap { it.apps })
    }

    /** Adds or removes home pages before the Library. Keeps the Library on screen if it was. */
    private fun setHomePageCount(n: Int) {
        if (pages.size == n) return
        val onLibrary = pager.currentPage == libraryIndex && pages.isNotEmpty()
        val cur = pager.currentPage
        while (pages.size < n) {
            val p = HomePageView(this, theme, shelf.icons, this) { v, x, y -> onEmptyLongPress(v, x, y) }
            p.geometry = geometry
            p.alpha = veil
            pager.addView(p, pages.size)
            pages += p
        }
        while (pages.size > n) {
            val p = pages.removeAt(pages.size - 1)
            pager.removeView(p)
        }
        dots.homePages = n
        // The pager keeps its scroll offset when children change; put it on the right page again.
        pager.snapTo(if (onLibrary) libraryIndex else cur.coerceAtMost(n - 1), animate = false)
    }

    private fun redrawIcons(key: AppKey?) {
        fun walk(v: View) {
            if (v is IconHolder && v.shows(key)) v.invalidate()
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        for (p in pages) walk(p)
        walk(dock)
        if (drag.busy) root.invalidate()
    }

    private fun setLibraryVisible(v: Boolean) {
        if (v == libraryVisible) return
        libraryVisible = v
        shelf.repository.setLibraryOnScreen(v)
    }

    /**
     * On home and the Library page the left and right edge strips belong to the pager (page swipes, drag edge-hold),
     * not to the Back gesture. With search, a panel or a menu open, Back works from the edges again.
     */
    private fun updateGestureExclusion() {
        val open = library.isOverlayOpen || library.isMenuOpen
        val bottom = root.height - maxOf(bars.bottom, bars.gestureBottom)
        root.systemGestureExclusionRects = if (open) emptyList() else GestureEdges.strips(root.width, bars.top, bottom, bars)
    }

    /** The dock and dots fade out as the Library comes in or the search covers home; hidden, they take no touches. */
    private fun applyFades() {
        val a = (1f - libraryFraction) * veil
        dock.alpha = a
        dots.alpha = a
        topScrim.alpha = a
        for (p in pages) p.alpha = veil
        val vis = if (a <= 0.001f) View.INVISIBLE else View.VISIBLE
        if (dock.visibility != vis) dock.visibility = vis
        if (dots.visibility != vis) dots.visibility = vis
    }

    private fun setVeil(target: Float, animate: Boolean) {
        veilAnim?.cancel()
        if (!animate || com.markfoundry.shelf.ui.Motion.off(this)) {
            veil = target
            applyFades()
            return
        }
        veilAnim = android.animation.ValueAnimator.ofFloat(veil, target).apply {
            duration = com.markfoundry.shelf.ui.Motion.SEARCH_OPEN
            addUpdateListener {
                veil = it.animatedValue as Float
                applyFades()
            }
            start()
        }
    }

    /** Over the Library or an overlay: dark bar icons in light mode. On home: dark only over a light wallpaper. */
    private fun updateBars() {
        val onLibrary = library.isOverlayOpen || scrim.fraction > 0.5f
        val light = if (onLibrary) !theme.night else theme.wallDark
        if (light != lightBars) {
            lightBars = light
            Insets.applyBarAppearance(this, light)
        }
    }

    // ---- icons on home ----

    private fun slotOf(v: IconView): Slot? {
        val key = v.app?.key ?: return null
        dock.apps.indexOfFirst { it.key == key }.takeIf { it >= 0 }?.let { return Slot.Dock(it) }
        for ((i, p) in pages.withIndex()) p.apps.indexOfFirst { it.key == key }.takeIf { it >= 0 }?.let { return Slot.Page(i, it) }
        return null
    }

    override fun onIconTap(v: IconView) {
        val app = v.app ?: return
        val user = shelf.repository.info(app.key)?.user ?: return
        if (Launcher.start(this, ComponentName(app.key.packageName, app.key.className), user, v, v.iconBounds(), app.isPaused, shelf.repository.isSuspended(app))) {
            shelf.repository.recordLaunch(app.key)
        }
    }

    /** Home and dock: Remove from Home, App info, Uninstall. */
    override fun onIconLongPress(v: IconView) {
        val app = v.app ?: return
        val items = ArrayList<PopupMenuView.Item>()
        items += PopupMenuView.Item("Remove from Home", destructive = true) { shelf.repository.removeFromHome(app.key) }
        items += library.appInfoItem(app)
        library.uninstallItem(app)?.let { items += it }
        library.showMenu(v.menuAnchor(), items, library.liftFor(app, v.iconOnScreen()))
    }

    override fun onIconDragStart(v: IconView, rawX: Float, rawY: Float, downRawX: Float, downRawY: Float) {
        val app = v.app ?: return
        val from = slotOf(v) ?: return
        library.closeMenu(false)
        drag.start(v, app, from, rawX, rawY, downRawX, downRawY)
    }

    private fun onEmptyLongPress(page: HomePageView, x: Float, y: Float) {
        val loc = IntArray(2).also { page.getLocationOnScreen(it) }
        val s = theme.dpi(4f)
        val anchor = Rect(loc[0] + x.toInt() - s, loc[1] + y.toInt() - s, loc[0] + x.toInt() + s, loc[1] + y.toInt() + s)
        library.showMenu(anchor, listOf(PopupMenuView.Item("Wallpaper") { openWallpaper() }, library.settingsItem()))
    }

    private fun openWallpaper() {
        val i = Intent(Intent.ACTION_SET_WALLPAPER)
        try {
            startActivity(i)
        } catch (e: RuntimeException) {
            try {
                startActivity(Intent.createChooser(i, "Wallpaper"))
            } catch (e2: RuntimeException) {
                Log.w("Shelf", "HomeActivity.openWallpaper: failed", e2)
            }
        }
    }

    // ---- drag host ----

    override fun homePages(): List<HomePageView> = pages

    override fun addDragPage(): Boolean {
        if (dragPage) return false
        dragPage = true
        val keepPage = pager.currentPage
        setHomePageCount(pages.size + 1)
        pages.last().setApps(emptyList())
        pager.snapTo(keepPage, animate = false)
        return true
    }

    override fun onDrop(app: AppEntry, to: Slot) {
        // Show the result right away; the repository applies the same edit to the same layout and publishes it.
        val full = shown.fullSlot(app.key, to) { it in snapshot.byKey }
        shown = shown.move(app.key, full)
        dropVersion = snapshot.version
        shelf.repository.moveOnHome(app.key, to)
        if (debug) Log.d("Shelf", "HomeActivity.onDrop: ${app.key.packageName} -> $to")
    }

    override fun onDragEnded() {
        dragPage = false
        for (p in pages) p.clearPreview()
        dock.clearPreview()
        // A cancel shows the snapshot again. After a drop, keep the dropped layout until a newer snapshot came in.
        if (dropVersion < 0 || snapshot.version > dropVersion) shown = snapshot.layout
        dropVersion = -1
        renderHome()
    }

    // ---- gestures ----

    private fun onSearchPull(phase: Int, dy: Float, vy: Float) {
        val h = root.height.coerceAtLeast(1).toFloat()
        when (phase) {
            PagerLayout.PULL_START -> {
                library.closeMenu(false)
                library.beginSearchPull()
                pulling = true
            }
            PagerLayout.PULL_MOVE -> if (pulling) library.searchPull(dy / (h * PULL_COMMIT))
            PagerLayout.PULL_END -> if (pulling) {
                pulling = false
                library.endSearchPull(dy > h * PULL_COMMIT || vy > pager.flingVelocity)
            }
        }
    }

    private fun openLibrary() {
        library.closeMenu(false)
        pager.snapTo(libraryIndex)
    }

    // ---- lifecycle, HOME and Back ----

    override fun onStart() {
        super.onStart()
        started = true
        library.start()
        shelf.repository.reloadIfStale()
        libraryVisible = null
        setLibraryVisible(pager.currentPage == libraryIndex)
        // Last: a wallpaper changed while stopped rebuilds the views (which starts the new controller).
        tone.start()
    }

    override fun onResume() {
        super.onResume()
        pager.swipeUpEnabled = shelf.repository.prefs.swipeUpLibrary
        dock.onSwipeUp = if (pager.swipeUpEnabled) ({ openLibrary() }) else null
    }

    override fun onStop() {
        super.onStop()
        started = false
        tone.stop()
        drag.cancel()
        library.closeAll(animated = false)
        library.stop()
        setLibraryVisible(false)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        debugIntent(intent)
        // HOME pressed while Shelf is in front: close what is open, else go to page 1.
        // Coming back from another app keeps the page the owner left (iOS returns to the App Library too).
        val alreadyInFront = hasWindowFocus() && intent.flags and Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT == 0
        if (alreadyInFront && Intent.ACTION_MAIN == intent.action && intent.hasCategory(Intent.CATEGORY_HOME)) {
            when {
                library.isMenuOpen -> library.closeMenu(true)
                drag.active -> drag.cancel()
                library.isOverlayOpen -> library.closeAll(animated = true)
                pager.currentPage != 0 -> pager.snapTo(0)
            }
        }
    }

    /** Debug builds: `am start ... --ez shelf.refresh true` recomputes Suggestions now (check 9). */
    private fun debugIntent(i: Intent?) {
        if (debug && i?.getBooleanExtra("shelf.refresh", false) == true) shelf.repository.debugRefreshCaches()
    }

    /** Menu, drag, search, panel, then from the Library or page N to page 1, else nothing. Never finishes. */
    private fun handleBack() {
        if (library.isMenuOpen) {
            library.closeMenu(true)
            return
        }
        if (drag.active) {
            drag.cancel()
            return
        }
        if (library.handleBack()) return
        if (pager.currentPage != 0) {
            pager.snapTo(0)
            return
        }
        Log.d("Shelf", "HomeActivity.handleBack: nothing open")
    }

    @Deprecated("API 30 to 32 only; 33+ uses the OnBackInvokedCallback")
    override fun onBackPressed() = handleBack()

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        rebuild()
    }

    /** New theme (light/dark, font size, wallpaper tone): close what is open and build the views again. */
    private fun rebuild() {
        val page = pager.currentPage
        veilAnim?.cancel()
        drag.cancel()
        library.closeAll(animated = false)
        library.stop()
        build(page)
    }

    override fun onDestroy() {
        shelf.lastHomePage = pager.currentPage
        shelf.lastHomePageAt = SystemClock.uptimeMillis()
        tone.stop()
        shelf.repository.removeListener(listener)
        shelf.icons.removeListener(iconListener)
        library.stop()
        if (Build.VERSION.SDK_INT >= 33) (backCallback as? OnBackInvokedCallback)?.let { onBackInvokedDispatcher.unregisterOnBackInvokedCallback(it) }
        super.onDestroy()
    }

    private companion object {
        /** A pull of a quarter of the screen (or a fling) opens the search. */
        const val PULL_COMMIT = 0.25f
        /** A re-create this soon after a destroy keeps the page. */
        const val RECREATE_MS = 10_000L
    }
}
