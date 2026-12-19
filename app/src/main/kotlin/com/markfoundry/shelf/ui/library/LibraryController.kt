package com.markfoundry.shelf.ui.library

import android.app.Activity
import android.content.ComponentName
import android.content.Intent
import android.graphics.Rect
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.markfoundry.shelf.SettingsActivity
import com.markfoundry.shelf.ShelfApp
import com.markfoundry.shelf.data.AppRepository
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.data.Launcher
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import com.markfoundry.shelf.model.Snapshot
import com.markfoundry.shelf.model.SnapshotGuard
import com.markfoundry.shelf.model.Tile
import com.markfoundry.shelf.ui.Bars
import com.markfoundry.shelf.ui.CategoryPicker
import com.markfoundry.shelf.ui.Motion
import com.markfoundry.shelf.ui.PopupMenuView
import com.markfoundry.shelf.ui.Theme

/**
 * Wires the Library page to the data and owns the overlays (category panel, search, long-press menus) in an
 * activity-level layer, so they never scroll with a pager and Home can reuse them. Used by HomeActivity
 * ([homeActions] true: "Add to Home") and LibraryActivity (no home actions).
 */
class LibraryController(
    private val activity: Activity,
    private val theme: Theme,
    private val overlayLayer: FrameLayout,
    private val homeActions: Boolean,
) : LibraryPageView.Host, CategoryPanelView.Host, SearchOverlayView.Host {
    private val shelf = ShelfApp.of(activity)
    private val icons: IconCache = shelf.icons
    val page = LibraryPageView(activity, theme, icons, this)
    private var panel: CategoryPanelView? = null
    private var search: SearchOverlayView? = null
    private var menu: PopupMenuView? = null
    private var snapshot: Snapshot = Snapshot.EMPTY
    /** Debug: log the version the first frame after [start] shows. */
    private var firstFrame = false
    private val guard = SnapshotGuard()
    private var bars = Bars.NONE
    private val debug = activity.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0

    /** Called when the panel or search opens or closes, so the host can update its bar colours. */
    var onOverlayChanged: () -> Unit = {}

    /** A long-press menu opened or closed. */
    var onMenuChanged: () -> Unit = {}

    /** How much of the search covers the screen, 0 to 1, while it opens, follows a pull, or closes. */
    var onSearchCover: (Float, Boolean) -> Unit = { _, _ -> }

    private val snapshotListener = AppRepository.Listener { offer(it) }
    private val iconListener = IconCache.Listener { key -> redrawIcons(key) }

    init {
        icons.configure(theme.iconBitmapPx(page.metrics), theme.night)
    }

    fun start() {
        firstFrame = true
        shelf.repository.addListener(snapshotListener)
        icons.addListener(iconListener)
        offer(shelf.repository.snapshot)
    }

    fun stop() {
        shelf.repository.removeListener(snapshotListener)
        icons.removeListener(iconListener)
    }

    val isOverlayOpen: Boolean get() = panel != null || search != null
    val isMenuOpen: Boolean get() = menu != null

    fun setBars(b: Bars) {
        bars = b
        page.setBars(b)
        panel?.setBars(b)
        search?.setBars(b)
    }

    private fun offer(s: Snapshot) {
        guard.offer(s)?.let { render(it) }
    }

    /** A frame was drawn without a view fault: what is on screen is good. */
    fun onDrawn() {
        guard.drawn()
        if (firstFrame) {
            firstFrame = false
            if (debug) Log.d("Shelf", "LibraryController.onDrawn: first frame after start shows v${snapshot.version}")
        }
        if (!iconsLogged && snapshot.version > 0) checkFirstIcons()
    }

    /** A view fault (caught by the root GuardLayout): show the last good snapshot instead. */
    fun onFault() {
        closeAll(animated = false)
        render(guard.fault())
        Log.w("Shelf", "LibraryController.onFault: back to v${snapshot.version} after ${guard.faults} faults")
    }

    // Cold start timing, logged once per process: first snapshot, and first-screen icons all drawn.
    private var snapshotLogged = false
    private var iconsLogged = false

    private fun checkFirstIcons() {
        val first = snapshot.library.tiles.take(FIRST_SCREEN_TILES).flatMap { it.big + it.cluster }
        if (first.isEmpty() || first.any { !icons.has(it) }) return
        iconsLogged = true
        Log.i("Shelf", "LibraryController.timing: icons ready ${sinceStart()} ms after process start (${first.size} icons)")
    }

    private fun sinceStart() = android.os.SystemClock.uptimeMillis() - android.os.Process.getStartUptimeMillis()

    private fun render(s: Snapshot) {
        snapshot = s
        if (debug) Log.d("Shelf", "LibraryController.render: v${s.version}")
        if (!snapshotLogged && s.version > 0) {
            snapshotLogged = true
            Log.i("Shelf", "LibraryController.timing: first snapshot ${sinceStart()} ms after process start (${s.apps.size} apps)")
        }
        com.markfoundry.shelf.ui.FaultInjector.onRender()
        page.setLibrary(s.library)
        // The open panel follows its tile; when the tile is gone (last app removed, folded away) the panel closes.
        panel?.let { p ->
            p.tile?.let { t ->
                val now = s.library.tiles.firstOrNull { it.id == t.id }
                if (now != null && now.expandable) p.update(now) else if (!p.closing) p.close(true) {}
            }
        }
        search?.setApps(s.library.az, s.scores)
        // Suggestions and Recently Added first, then what the tiles show, then the rest.
        val tiles = s.library.tiles
        icons.prefetch(tiles.take(2).flatMap { it.big + it.cluster })
        icons.prefetch(tiles.drop(2).flatMap { it.big + it.cluster })
        icons.prefetch(s.library.az)
    }

    private fun redrawIcons(key: AppKey?) {
        if (!iconsLogged) checkFirstIcons()
        fun walk(v: View) {
            if (v is IconHolder && v.shows(key)) v.invalidate()
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(page)
        walk(overlayLayer)
    }

    // ---- Host callbacks ----

    override fun onLaunch(app: AppEntry, view: View, rect: Rect) {
        val user = shelf.repository.info(app.key)?.user ?: return
        val counts = Launcher.start(activity, ComponentName(app.key.packageName, app.key.className), user, view, rect, app.isPaused, shelf.repository.isSuspended(app))
        if (counts) shelf.repository.recordLaunch(app.key)
    }

    override fun onOpenTile(tile: Tile, view: View) {
        if (!tile.expandable || panel != null) return
        val p = CategoryPanelView(activity, theme, icons, this)
        p.setBars(bars)
        overlayLayer.addView(p, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        panel = p
        p.show(tile, view)
        onOverlayChanged()
    }

    override fun onPanelClosed() {
        panel?.let { overlayLayer.removeView(it) }
        panel = null
        onOverlayChanged()
    }

    override fun onOpenSearch(from: View) = openSearch()

    override fun onUnpauseWork(app: AppEntry) {
        val user = shelf.repository.info(app.key)?.user ?: return
        Launcher.unpause(activity, user)
    }

    override fun onPillLongPress(from: View) = showMenu(screenRect(from, null), listOf(settingsItem()))

    override fun onLongPressApp(app: AppEntry, view: View, rect: Rect) = showAppMenu(app, screenRect(view, rect))

    fun openSearch(query: String = "") {
        val s = addSearch() ?: return
        s.open()
        onSearchCover(1f, true)
        if (query.isNotEmpty()) s.setQuery(query)
    }

    private fun addSearch(): SearchOverlayView? {
        if (search != null) return null
        closeMenu(false)
        panel?.close(false) {}
        val s = SearchOverlayView(activity, theme, icons, this, limitExclusion = !homeActions)
        s.setBars(bars)
        s.setApps(snapshot.library.az, snapshot.scores)
        overlayLayer.addView(s, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        search = s
        page.fadeContent(false, Motion.SEARCH_OPEN)
        onOverlayChanged()
        return s
    }

    // ---- swipe down on home: the search follows the finger ----

    private var pulling: SearchOverlayView? = null

    fun beginSearchPull() {
        val s = addSearch() ?: return
        s.beginPull()
        pulling = s
    }

    fun searchPull(fraction: Float) {
        val s = pulling ?: return
        s.pull(fraction)
        onSearchCover(fraction.coerceIn(0f, 1f), false)
    }

    fun endSearchPull(commit: Boolean) {
        val s = pulling ?: return
        pulling = null
        s.endPull(commit)
        if (commit) onSearchCover(1f, true)
    }

    override fun onSearchClosing() = onSearchCover(0f, true)

    override fun onSearchClosed() {
        page.fadeContent(true, Motion.PANEL_CLOSE)
        search?.let { overlayLayer.removeView(it) }
        search = null
        pulling = null
        onOverlayChanged()
    }

    // ---- long-press menus ----

    /** Library icons: Add to Home (greyed "On Home" when it is there; Home only), Change category, App info, Uninstall. */
    fun showAppMenu(app: AppEntry, anchor: Rect) {
        val items = ArrayList<PopupMenuView.Item>()
        if (homeActions) {
            items += if (app.key in snapshot.layout) PopupMenuView.Item("On Home", enabled = false)
            else PopupMenuView.Item("Add to Home") { shelf.repository.addToHome(app.key) }
        }
        items += PopupMenuView.Item("Change category") { showCategoryPicker(app, anchor) }
        items += appInfoItem(app)
        uninstallItem(app)?.let { items += it }
        showMenu(anchor, items, liftFor(app, anchor))
    }

    /** The long-pressed icon drawn above the menu dim; [iconOnScreen] is the icon only (no label). */
    fun liftFor(app: AppEntry, iconOnScreen: Rect): PopupMenuView.Lift? = icons.get(app)?.let { PopupMenuView.Lift(it, Rect(iconOnScreen)) }

    fun appInfoItem(app: AppEntry) = PopupMenuView.Item("App info") {
        val user = shelf.repository.info(app.key)?.user ?: return@Item
        Launcher.appInfo(activity, ComponentName(app.key.packageName, app.key.className), user, null)
    }

    /** Null for system apps (they cannot be uninstalled). */
    fun uninstallItem(app: AppEntry): PopupMenuView.Item? {
        if (app.isSystem) return null
        return PopupMenuView.Item("Uninstall", destructive = true) {
            val user = shelf.repository.info(app.key)?.user ?: return@Item
            Launcher.uninstall(activity, app.key.packageName, user)
        }
    }

    fun settingsItem() = PopupMenuView.Item("Shelf Settings") {
        try {
            activity.startActivity(Intent(activity, SettingsActivity::class.java))
        } catch (e: RuntimeException) {
            Log.w("Shelf", "LibraryController.settingsItem: failed", e)
        }
    }

    /** The shared category picker (the same rows as in AssignActivity). */
    private fun showCategoryPicker(app: AppEntry, anchor: Rect) {
        val pkg = app.key.packageName
        showMenu(anchor, CategoryPicker.items(app) { shelf.repository.setCategory(pkg, it) }, liftFor(app, anchor))
    }

    fun showMenu(anchor: Rect, items: List<PopupMenuView.Item>, lift: PopupMenuView.Lift? = null) {
        closeMenu(false)
        val m = PopupMenuView(activity, theme, anchor, items, bars, lift) { closed ->
            overlayLayer.removeView(closed)
            if (menu === closed) menu = null
            onMenuChanged()
        }
        overlayLayer.addView(m, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        menu = m
        onMenuChanged()
        m.show()
        if (debug) Log.d("Shelf", "LibraryController.showMenu: ${m.titles()}")
    }

    fun closeMenu(animated: Boolean) {
        menu?.close(animated)
    }

    private fun screenRect(v: View, local: Rect?): Rect {
        val loc = IntArray(2).also { v.getLocationOnScreen(it) }
        val r = local ?: Rect(0, 0, v.width, v.height)
        return Rect(r).apply { offset(loc[0], loc[1]) }
    }

    /** Closes the top overlay: menu, then search, then panel. False when nothing was open. */
    fun handleBack(): Boolean {
        menu?.let { if (!it.closing) it.close(true); return true }
        search?.let { if (!it.closing) it.close(true); return true }
        panel?.let { if (!it.closing) it.close(true) {}; return true }
        return false
    }

    private companion object {
        /** Tiles on the first screen of the Library (4 rows of 2). */
        const val FIRST_SCREEN_TILES = 8
    }

    fun closeAll(animated: Boolean) {
        closeMenu(animated)
        if (pulling != null) endSearchPull(false)
        search?.close(animated)
        panel?.close(animated) {}
    }
}
