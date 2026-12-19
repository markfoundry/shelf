package com.markfoundry.shelf

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import com.markfoundry.shelf.data.AppRepository
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.group.ExportDevice
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import com.markfoundry.shelf.model.Exports
import com.markfoundry.shelf.model.SearchRanker
import com.markfoundry.shelf.model.Snapshot
import com.markfoundry.shelf.model.SnapshotGuard
import com.markfoundry.shelf.ui.Bars
import com.markfoundry.shelf.ui.CategoryPicker
import com.markfoundry.shelf.ui.GuardLayout
import com.markfoundry.shelf.ui.IconPainter
import com.markfoundry.shelf.ui.Insets
import com.markfoundry.shelf.ui.LibraryMetrics
import com.markfoundry.shelf.ui.PopupMenuView
import com.markfoundry.shelf.ui.Theme
import com.markfoundry.shelf.ui.library.IconHolder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The assignment screen. "Uncategorised": apps no grouping layer could place. "All apps": every app with its
 * category and the reason, with a filter box. Tap a row to pick a category (the same picker as in the Library).
 * Export shares or copies the plain-text lists that feed the bundled table.
 */
class AssignActivity : Activity() {
    private lateinit var theme: Theme
    private lateinit var icons: IconCache
    private lateinit var overlays: FrameLayout
    private lateinit var list: ListView
    private lateinit var filter: EditText
    private lateinit var filterBox: FrameLayout
    private lateinit var empty: TextView
    private lateinit var tabViews: List<TextView>
    private val shelf get() = ShelfApp.of(this)
    private val guard = SnapshotGuard()
    private var snapshot: Snapshot = Snapshot.EMPTY
    private var tab = TAB_OTHER
    private var rows: List<AppEntry> = emptyList()
    private var bars = Bars.NONE
    private var menu: PopupMenuView? = null
    private var backCallback: Any? = null
    private var backRegistered = false
    private val adapter = Adapter()
    private val listener = AppRepository.Listener { offer(it) }
    private val iconListener = IconCache.Listener { list.invalidateViews() }
    private val debug get() = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Insets.edgeToEdge(this, navScrim = true)
        theme = Theme(this)
        icons = shelf.icons
        icons.configure(theme.iconBitmapPx(LibraryMetrics(theme.screenW, theme)), theme.night)
        tab = (savedInstanceState?.getInt(EXTRA_TAB) ?: intent.getIntExtra(EXTRA_TAB, TAB_OTHER)).coerceIn(TAB_OTHER, TAB_ALL)
        if (Build.VERSION.SDK_INT >= 33) backCallback = OnBackInvokedCallback { closeMenu() }

        val content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(topBar(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        content.addView(tabs(), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, theme.dpi(36f)).apply {
            setMargins(theme.dpi(20f), theme.dpi(4f), theme.dpi(20f), theme.dpi(10f))
        })
        filterBox = filterBox()
        content.addView(filterBox, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, theme.dpi(40f)).apply {
            setMargins(theme.dpi(20f), 0, theme.dpi(20f), theme.dpi(8f))
        })
        val listArea = FrameLayout(this)
        list = ListView(this).apply {
            divider = null
            selector = ColorDrawable(0)
            clipToPadding = false
            adapter = this@AssignActivity.adapter
            contentDescription = "Apps"
            setOnItemClickListener { _, v, pos, _ -> rows.getOrNull(pos)?.let { pick(it, v as? RowView) } }
            setOnScrollListener(object : AbsListView.OnScrollListener {
                override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {
                    if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) hideKeyboard()
                }
                override fun onScroll(view: AbsListView?, first: Int, visible: Int, total: Int) = Unit
            })
        }
        empty = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextColor(theme.textSecondary)
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(theme.dpi(24f), theme.dpi(48f), theme.dpi(24f), 0)
            visibility = View.GONE
        }
        listArea.addView(list, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        listArea.addView(empty, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
        content.addView(listArea, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))

        overlays = FrameLayout(this)
        val root = GuardLayout(this, onDrawn = { guard.drawn() }) { onFault() }
        root.addView(content)
        root.addView(overlays)
        Insets.listen(root) { b ->
            bars = b
            // Edge to edge: the keyboard does not resize the window, so the list makes room for it.
            content.setPadding(b.left, b.top, b.right, 0)
            list.setPadding(0, 0, 0, maxOf(b.bottom, b.ime) + theme.dpi(8f))
        }
        setContentView(root)
        Insets.applyBarAppearance(this, lightBackground = !theme.night)
        showTab(tab)
        // After a process death the filter comes back too (the view has no id, so it is saved by hand).
        savedInstanceState?.getString(KEY_FILTER)?.takeIf { it.isNotEmpty() }?.let { filter.setText(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(EXTRA_TAB, tab)
        outState.putString(KEY_FILTER, filter.text.toString())
    }

    override fun onStart() {
        super.onStart()
        shelf.repository.addListener(listener)
        icons.addListener(iconListener)
        offer(shelf.repository.snapshot)
    }

    override fun onStop() {
        super.onStop()
        closeMenu()
        shelf.repository.removeListener(listener)
        icons.removeListener(iconListener)
    }

    // ---- views ----

    private fun topBar() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(theme.dpi(20f), theme.dpi(16f), theme.dpi(8f), theme.dpi(8f))
        addView(TextView(context).apply {
            text = "Categories"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
            typeface = theme.bold
            setTextColor(theme.text)
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(TextView(context).apply {
            text = "Export"
            contentDescription = "Export lists"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextColor(theme.accent)
            gravity = Gravity.CENTER
            minHeight = theme.dpi(44f)
            setPadding(theme.dpi(12f), 0, theme.dpi(12f), 0)
            isClickable = true
            background = ripple()
            setOnClickListener { v -> showExportMenu(v) }
        })
    }

    /** The system's borderless touch ripple (from the Activity's own theme, not Shelf's colours). */
    private fun ripple(): android.graphics.drawable.Drawable? {
        val tv = TypedValue()
        val ok = getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, tv, true)
        return if (ok && tv.resourceId != 0) getDrawable(tv.resourceId) else null
    }

    /** A two-segment control: Uncategorised | All apps. */
    private fun tabs(): LinearLayout {
        val bg = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply {
                setColor(theme.pill)
                cornerRadius = theme.dp(10f)
            }
            setPadding(theme.dpi(2f), theme.dpi(2f), theme.dpi(2f), theme.dpi(2f))
        }
        tabViews = listOf("Uncategorised", "All apps").mapIndexed { i, label ->
            TextView(this).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                isSingleLine = true
                ellipsize = TextUtils.TruncateAt.END
                isClickable = true
                setOnClickListener { showTab(i) }
            }.also { bg.addView(it, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)) }
        }
        return bg
    }

    private fun filterBox(): FrameLayout {
        filter = EditText(this).apply {
            background = null
            hint = "Filter by name, category or reason"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(theme.text)
            setHintTextColor(theme.textSecondary)
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_DONE or EditorInfo.IME_FLAG_NO_EXTRACT_UI
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_FILTER
            setPadding(theme.dpi(14f), 0, theme.dpi(14f), 0)
            gravity = Gravity.CENTER_VERTICAL
            contentDescription = "Filter apps"
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) = refresh()
            })
            setOnEditorActionListener { _, _, _ ->
                hideKeyboard()
                true
            }
        }
        return FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(theme.pill)
                cornerRadius = theme.dp(10f)
            }
            addView(filter, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
    }

    private fun showTab(i: Int) {
        tab = i
        for ((j, v) in tabViews.withIndex()) {
            val on = j == i
            v.typeface = if (on) theme.semibold else theme.regular
            v.setTextColor(if (on) theme.text else theme.textSecondary)
            v.background = if (on) GradientDrawable().apply {
                setColor(if (theme.night) 0xFF636366.toInt() else 0xFFFFFFFF.toInt())
                cornerRadius = theme.dp(8f)
            } else null
            v.isSelected = on
            v.stateDescription = if (on) "Selected" else null
        }
        filterBox.visibility = if (i == TAB_ALL) View.VISIBLE else View.GONE
        if (i != TAB_ALL) hideKeyboard()
        refresh()
        list.setSelection(0)
    }

    // ---- data ----

    private fun offer(s: Snapshot) {
        guard.offer(s)?.let {
            snapshot = it
            refresh()
        }
    }

    private fun onFault() {
        closeMenu()
        snapshot = guard.fault()
        refresh()
    }

    private fun refresh() {
        val s = snapshot
        rows = if (tab == TAB_OTHER) SearchRanker.azOrder(Exports.uncategorised(s.apps))
        else Exports.filter(SearchRanker.azOrder(s.apps), filter.text.toString())
        empty.text = when {
            s.version == 0 -> "Loading apps"
            tab == TAB_OTHER -> "Every app has a category."
            else -> "No apps match."
        }
        empty.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        adapter.notifyDataSetChanged()
    }

    // ---- picker and export menus ----

    private fun pick(app: AppEntry, row: RowView?) {
        hideKeyboard()
        val anchor = row?.iconOnScreen() ?: Rect(0, bars.top, theme.screenW, bars.top + theme.dpi(56f))
        val lift = icons.get(app)?.let { b -> row?.let { PopupMenuView.Lift(b, it.iconOnScreen()) } }
        val pkg = app.key.packageName
        showMenu(anchor, CategoryPicker.items(app) { shelf.repository.setCategory(pkg, it) }, lift)
    }

    private fun showExportMenu(from: View) {
        hideKeyboard()
        val loc = IntArray(2).also { from.getLocationOnScreen(it) }
        val anchor = Rect(loc[0], loc[1], loc[0] + from.width, loc[1] + from.height)
        val kinds = if (tab == TAB_OTHER) listOf(Exports.Kind.UNCATEGORISED, Exports.Kind.OVERRIDES) else listOf(Exports.Kind.EVERYTHING, Exports.Kind.OVERRIDES)
        val items = ArrayList<PopupMenuView.Item>()
        items += PopupMenuView.Item("Plain text for a chat, to improve the grouping table", header = true)
        for (k in kinds) {
            val what = when (k) {
                Exports.Kind.UNCATEGORISED -> "uncategorised apps"
                Exports.Kind.OVERRIDES -> "my category choices"
                Exports.Kind.EVERYTHING -> "all apps"
            }
            items += PopupMenuView.Item("Share $what") { export(k, share = true) }
            items += PopupMenuView.Item("Copy $what") { export(k, share = false) }
        }
        showMenu(anchor, items, null)
    }

    /** Installers are read for the export only (one Binder call per app), on the model thread. */
    private fun export(kind: Exports.Kind, share: Boolean) {
        val base = snapshot
        if (kind == Exports.Kind.OVERRIDES) {
            deliver(kind, share, base)
            return
        }
        shelf.repository.withInstallers(base.apps) { apps -> if (!isDestroyed) deliver(kind, share, base.copy(apps = apps)) }
    }

    private fun deliver(kind: Exports.Kind, share: Boolean, s: Snapshot) {
        val device = ExportDevice(s.tableVersion, Build.MODEL ?: "?", Build.VERSION.SDK_INT, SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date()))
        val text = Exports.text(kind, s, device)
        if (text.isBlank()) {
            toast("No category choices yet.")
            return
        }
        // Check 8 reads the export from logcat (line by line: logcat cuts long lines).
        if (debug) text.lines().forEach { Log.d("ShelfExport", "${kind.name}: $it") }
        if (share) {
            val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, kind.title)
            try {
                startActivity(Intent.createChooser(i, kind.title))
            } catch (e: RuntimeException) {
                Log.w("Shelf", "AssignActivity.export: share failed", e)
                toast("Cannot share. Try Copy.")
            }
        } else {
            try {
                getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(kind.title, text))
                // Android 13 and later show their own "Copied" note.
                if (Build.VERSION.SDK_INT < 33) toast("Copied")
            } catch (e: RuntimeException) {
                Log.w("Shelf", "AssignActivity.export: copy failed", e)
                toast("Cannot copy.")
            }
        }
    }

    private fun showMenu(anchor: Rect, items: List<PopupMenuView.Item>, lift: PopupMenuView.Lift?) {
        closeMenu()
        val m = PopupMenuView(this, theme, anchor, items, bars, lift) { closed ->
            overlays.removeView(closed)
            if (menu === closed) menu = null
            updateBack()
        }
        overlays.addView(m, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        menu = m
        updateBack()
        m.show()
    }

    private fun closeMenu() {
        menu?.close(false)
    }

    private fun updateBack() {
        if (Build.VERSION.SDK_INT < 33) return
        val cb = backCallback as? OnBackInvokedCallback ?: return
        val open = menu != null
        try {
            if (open && !backRegistered) onBackInvokedDispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
            if (!open && backRegistered) onBackInvokedDispatcher.unregisterOnBackInvokedCallback(cb)
            backRegistered = open
        } catch (e: RuntimeException) {
            Log.w("Shelf", "AssignActivity.updateBack: failed", e)
        }
    }

    @Deprecated("API 30 to 32 only; 33+ uses the OnBackInvokedCallback")
    override fun onBackPressed() {
        if (menu != null) closeMenu()
        else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    private fun hideKeyboard() {
        try {
            getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(filter.windowToken, 0)
        } catch (e: RuntimeException) {
            Log.w("Shelf", "AssignActivity.hideKeyboard: failed", e)
        }
        filter.clearFocus()
    }

    private fun toast(text: String) {
        try {
            Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
        } catch (e: RuntimeException) {
            Log.w("Shelf", "AssignActivity.toast: failed", e)
        }
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View =
            (convertView as? RowView ?: RowView()).apply { app = rows[position] }
    }

    /** One app: icon, label (with "work"), and "Category, how it was placed" under it. */
    private inner class RowView : View(this@AssignActivity), IconHolder {
        var app: AppEntry? = null
            set(value) {
                field = value
                line1 = null
                line2 = null
                contentDescription = value?.let { "${it.label}${if (it.isWork) ", work" else ""}. ${it.category.title}. ${how(it)}" }
                invalidate()
            }
        private val painter = IconPainter(icons, theme, this)
        private val labelPaint = theme.textPaint(17f, theme.regular, theme.text)
        private val subPaint = theme.textPaint(13f, theme.regular, theme.textSecondary)
        private val sep = Paint().apply { color = theme.separator }
        private val iconSize = theme.dp(40f)
        private val side = theme.dp(20f)
        private val iconRect = RectF()
        private var line1: CharSequence? = null
        private var line2: CharSequence? = null
        private val rowH = run {
            val a = labelPaint.fontMetrics.let { it.descent - it.ascent }
            val b = subPaint.fontMetrics.let { it.descent - it.ascent }
            maxOf(theme.dp(64f), a + b + theme.dp(20f)).toInt()
        }

        init {
            isClickable = false
        }

        override fun shows(key: AppKey?) = key == null || app?.key == key

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), rowH)

        override fun setPressed(pressed: Boolean) {
            super.setPressed(pressed)
            invalidate()
        }

        fun iconOnScreen(): Rect {
            val loc = IntArray(2).also { getLocationOnScreen(it) }
            val top = (height - iconSize) / 2f
            return Rect((loc[0] + side).toInt(), (loc[1] + top).toInt(), (loc[0] + side + iconSize).toInt(), (loc[1] + top + iconSize).toInt())
        }

        override fun onDraw(c: Canvas) {
            val a = app ?: return
            if (isPressed) c.drawColor(theme.iconPlaceholder)
            val top = (height - iconSize) / 2f
            iconRect.set(side, top, side + iconSize, top + iconSize)
            painter.draw(c, a, iconRect)
            val x = side + iconSize + theme.dp(14f)
            val w = width - x - side
            val t1 = line1 ?: TextUtils.ellipsize(if (a.isWork) "${a.label} (work)" else a.label, labelPaint, w, TextUtils.TruncateAt.END).also { line1 = it }
            val t2 = line2 ?: TextUtils.ellipsize("${a.category.title}, ${how(a)}", subPaint, w, TextUtils.TruncateAt.END).also { line2 = it }
            val h1 = labelPaint.fontMetrics.let { it.descent - it.ascent }
            val h2 = subPaint.fontMetrics.let { it.descent - it.ascent }
            val y0 = (height - h1 - h2 - theme.dp(2f)) / 2f
            c.drawText(t1, 0, t1.length, x, y0 - labelPaint.fontMetrics.ascent, labelPaint)
            c.drawText(t2, 0, t2.length, x, y0 + h1 + theme.dp(2f) - subPaint.fontMetrics.ascent, subPaint)
            c.drawRect(x, height - theme.dp(0.5f), width.toFloat(), height.toFloat(), sep)
        }
    }

    private fun how(a: AppEntry) = when {
        CategoryPicker.isOverride(a) -> "your choice"
        a.reason == "other" -> "no rule matched"
        else -> a.reason
    }

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_OTHER = 0
        const val TAB_ALL = 1
        private const val KEY_FILTER = "filter"
    }
}
