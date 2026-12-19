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
import com.markfoundry.shelf.group.Category
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import com.markfoundry.shelf.model.Snapshot
import com.markfoundry.shelf.model.Tile
import com.markfoundry.shelf.ui.Bars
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
    private var bars = Bars.NONE
    private val debug = activity.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0

    /** Called when the panel or search opens or closes, so the host can update its bar colours. */
    var onOverlayChanged: () -> Unit = {}

    /** A long-press menu opened or closed. */
    var onMenuChanged: () -> Unit = {}

    /** How much of the search covers the screen, 0 to 1, while it opens, follows a pull, or closes. */
    var onSearchCover: (Float, Boolean) -> Unit = { _, _ -> }

    private val snapshotListener = AppRepository.Listener { render(it) }
    private val iconListener = IconCache.Listener { key -> redrawIcons(key) }

    init {
        icons.configure(theme.iconBitmapPx(page.metrics), theme.night)
    }

    fun start() {
        shelf.repository.addListener(snapshotListener)
        icons.addListener(iconListener)
        render(shelf.repository.snapshot)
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

    private fun render(s: Snapshot) {
        snapshot = s
        page.setLibrary(s.library)
        panel?.let { p -> p.tile?.let { t -> s.library.tiles.firstOrNull { it.id == t.id }?.let { p.update(it) } } }
        search?.setApps(s.library.az, s.scores)
        // Suggestions and Recently Added first, then what the tiles show, then the rest.
        val tiles = s.library.tiles
        icons.prefetch(tiles.take(2).flatMap { it.big + it.cluster })
        icons.prefetch(tiles.drop(2).flatMap { it.big + it.cluster })
        icons.prefetch(s.library.az)
    }

    private fun redrawIcons(key: AppKey?) {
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
        val ok = Launcher.start(activity, ComponentName(app.key.packageName, app.key.className), user, view, rect, app.isPaused)
        if (ok) shelf.repository.recordLaunch(app.key)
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
        val s = SearchOverlayView(activity, theme, icons, this)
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
        showMenu(anchor, items)
    }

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

    /** The 12 categories (the current one marked) plus "Reset to automatic" when an override is set. */
    private fun showCategoryPicker(app: AppEntry, anchor: Rect) {
        val pkg = app.key.packageName
        val items = Category.entries.filter { it != Category.OTHER }.map { c ->
            PopupMenuView.Item(c.title, current = c == app.category) { shelf.repository.setCategory(pkg, c) }
        }.toMutableList()
        if (app.reason.startsWith("override")) items += PopupMenuView.Item("Reset to automatic") { shelf.repository.setCategory(pkg, null) }
        showMenu(anchor, items)
    }

    fun showMenu(anchor: Rect, items: List<PopupMenuView.Item>) {
        closeMenu(false)
        val m = PopupMenuView(activity, theme, anchor, items, bars) { closed ->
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

    fun closeAll(animated: Boolean) {
        closeMenu(animated)
        if (pulling != null) endSearchPull(false)
        search?.close(animated)
        panel?.close(animated) {}
    }
}
