package com.markfoundry.shelf.ui.library

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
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
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import com.markfoundry.shelf.model.SearchRanker
import com.markfoundry.shelf.ui.Bars
import com.markfoundry.shelf.ui.IconPainter
import com.markfoundry.shelf.ui.Motion
import com.markfoundry.shelf.ui.Theme
import kotlin.math.max

/**
 * App search: a field with the keyboard up over the full A to Z list (section letters and an index strip).
 * Typing filters live; Enter launches the first hit. Also pulled down by a swipe on home ([beginPull]).
 * When the keyboard goes away (Back, or dragging the list) the field gives up focus, so no cursor is left behind.
 */
@SuppressLint("ViewConstructor")
class SearchOverlayView(
    context: Context,
    private val theme: Theme,
    private val icons: IconCache,
    private val host: Host,
    /** Not a home window (LibraryActivity): the index strip's gesture exclusion must fit the 200 dp limit. */
    limitExclusion: Boolean = false,
) : FrameLayout(context) {
    interface Host {
        fun onLaunch(app: AppEntry, view: View, rect: Rect)
        fun onSearchClosed()
        /** The close animation starts (the host can bring back what the search covered). */
        fun onSearchClosing() {}
        fun onLongPressApp(app: AppEntry, view: View, rect: Rect)
    }

    private sealed interface Row {
        data class Section(val letter: String) : Row
        data class App(val app: AppEntry) : Row
    }

    private var az: List<AppEntry> = emptyList()
    private var scores: Map<AppKey, Double> = emptyMap()
    private var rows: List<Row> = emptyList()
    private var results: List<AppEntry> = emptyList()
    private var bars = Bars.NONE
    var closing = false
        private set

    private val labelPaint = theme.textPaint(17f, theme.regular, theme.text)
    private val rowIcon = theme.dp(40f)
    private val rowH = max(theme.dp(58f), labelPaint.fontMetrics.let { it.descent - it.ascent } + theme.dp(24f)).toInt()
    private val side = theme.dp(20f)

    private val field: EditText = EditText(context).apply {
        background = null
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setTextColor(theme.text)
        setHintTextColor(theme.textSecondary)
        hint = "App Library"
        isSingleLine = true
        imeOptions = EditorInfo.IME_ACTION_GO or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_FILTER
        setPadding(theme.dpi(36f), 0, theme.dpi(36f), 0)
        gravity = Gravity.CENTER_VERTICAL
        contentDescription = "Search apps"
        textCursorDrawable = GradientDrawable().apply {
            setColor(theme.accent)
            setSize(theme.dpi(2f), theme.dpi(22f))
        }
        highlightColor = (theme.accent and 0x00FFFFFF) or 0x55000000
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                clear.visibility = if (s.isNullOrEmpty()) GONE else VISIBLE
                refresh()
            }
        })
        setOnEditorActionListener { _, actionId, event ->
            val enter = actionId == EditorInfo.IME_ACTION_GO ||
                (actionId == EditorInfo.IME_NULL && event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (enter) launchFirst()
            enter || (event?.keyCode == KeyEvent.KEYCODE_ENTER)
        }
    }
    /** The clear (x) button at the end of the field, shown while there is text. */
    private val clear: View = ClearView(context).apply {
        visibility = GONE
        contentDescription = "Clear search"
        isClickable = true
        setOnClickListener {
            field.setText("")
            field.requestFocus()
            showKeyboard()
        }
    }
    private val fieldBox = FrameLayout(context).apply {
        background = GradientDrawable().apply {
            setColor(theme.pill)
            cornerRadius = theme.dp(22f)
        }
        addView(MagnifierView(context), LayoutParams(theme.dpi(36f), LayoutParams.MATCH_PARENT))
        addView(field, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(clear, LayoutParams(theme.dpi(36f), LayoutParams.MATCH_PARENT, Gravity.END))
    }
    private val cancel = TextView(context).apply {
        text = "Cancel"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        setTextColor(theme.accent)
        gravity = Gravity.CENTER
        setPadding(theme.dpi(14f), 0, 0, 0)
        isClickable = true
        setOnClickListener { close(true) }
    }
    private val header = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        addView(fieldBox, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        addView(cancel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.MATCH_PARENT))
    }
    private val adapter = Adapter()
    private val list = ListView(context).apply {
        divider = null
        selector = ColorDrawable(0)
        isVerticalScrollBarEnabled = false
        clipToPadding = false
        adapter = this@SearchOverlayView.adapter
        contentDescription = "App list"
        setOnItemClickListener { _, v, _, _ ->
            val row = v as? AppRowView ?: return@setOnItemClickListener
            row.app?.let { launch(it, row) }
        }
        setOnItemLongClickListener { _, v, _, _ ->
            val row = v as? AppRowView ?: return@setOnItemLongClickListener false
            val a = row.app ?: return@setOnItemLongClickListener false
            hideKeyboard()
            host.onLongPressApp(a, row, row.iconBounds())
            true
        }
        setOnScrollListener(object : AbsListView.OnScrollListener {
            override fun onScrollStateChanged(view: AbsListView?, scrollState: Int) {
                // Dragging the list puts the keyboard away, as on iOS.
                if (scrollState == AbsListView.OnScrollListener.SCROLL_STATE_TOUCH_SCROLL) hideKeyboard()
            }
            override fun onScroll(view: AbsListView?, first: Int, visible: Int, total: Int) = Unit
        })
    }
    private val index = AzIndexView(context, theme, limitExclusion) { jumpTo(it) }
    private val empty = TextView(context).apply {
        text = "No Results"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        typeface = theme.semibold
        setTextColor(theme.textSecondary)
        gravity = Gravity.CENTER_HORIZONTAL
        visibility = GONE
    }
    private val backdrop = Paint().apply { color = theme.overlay }

    init {
        setWillNotDraw(false)
        isClickable = true
        // Takes focus from the field when the keyboard hides, so the cursor goes away.
        isFocusableInTouchMode = true
        defaultFocusHighlightEnabled = false
        addView(list, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        // 28 dp wide: a touch just inside the Back zone still reaches the strip.
        addView(index, LayoutParams(theme.dpi(28f), LayoutParams.MATCH_PARENT, Gravity.END))
        addView(empty, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, theme.dpi(44f)))
        contentDescription = "Search"
        place()
    }

    fun setBars(b: Bars) {
        val keyboardWent = bars.ime > 0 && b.ime == 0
        bars = b
        place()
        if (keyboardWent && field.hasFocus()) dropFocus()
    }

    private fun place() {
        val m = (theme.screenW * 0.068f).toInt()
        val top = bars.top + theme.dpi(10f)
        (header.layoutParams as LayoutParams).apply {
            topMargin = top
            leftMargin = m + bars.left
            rightMargin = m + bars.right
        }
        val listTop = top + theme.dpi(44f) + theme.dpi(8f)
        val bottom = max(bars.bottom, bars.ime)
        (list.layoutParams as LayoutParams).topMargin = listTop
        list.setPadding(bars.left, 0, bars.right + theme.dpi(24f), bottom + theme.dpi(8f))
        (index.layoutParams as LayoutParams).apply {
            topMargin = listTop
            bottomMargin = bottom
            rightMargin = bars.right + theme.dpi(2f)
        }
        (empty.layoutParams as LayoutParams).topMargin = listTop + theme.dpi(60f)
        requestLayout()
    }

    fun setApps(az: List<AppEntry>, scores: Map<AppKey, Double>) {
        this.az = az
        this.scores = scores
        refresh()
    }

    /** Opens with an empty query, the A to Z list and the keyboard up. */
    fun open() {
        closing = false
        field.setText("")
        list.setSelection(0)
        alpha = 0f
        header.translationY = -theme.dp(10f)
        settleOpen()
    }

    /** A swipe down on home starts: the overlay follows the finger ([pull]) until [endPull]. */
    fun beginPull() {
        closing = false
        field.setText("")
        list.setSelection(0)
        pull(0f)
    }

    /** [f] 0 to 1: how far the pull has come. The A to Z rows fade in and slide down with it. */
    fun pull(f: Float) {
        val p = f.coerceIn(0f, 1f)
        alpha = p
        header.translationY = -(1f - p) * theme.dp(PULL_SHIFT_DP)
        list.translationY = -(1f - p) * theme.dp(PULL_SHIFT_DP * 2)
    }

    fun endPull(commit: Boolean) {
        if (commit) {
            settleOpen()
            return
        }
        closing = true
        host.onSearchClosing()
        animate().alpha(0f).setDuration(Motion.PANEL_CLOSE).setInterpolator(Motion.decelerate)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = host.onSearchClosed()
            }).start()
    }

    private fun settleOpen() {
        animate().alpha(1f).setDuration(Motion.SEARCH_OPEN).setInterpolator(Motion.easeOut).setListener(null).start()
        header.animate().translationY(0f).setDuration(Motion.SEARCH_OPEN).setInterpolator(Motion.easeOut).start()
        list.animate().translationY(0f).setDuration(Motion.SEARCH_OPEN).setInterpolator(Motion.easeOut).start()
        field.requestFocus()
        field.post { showKeyboard() }
    }

    fun close(animated: Boolean) {
        if (closing) return
        closing = true
        hideKeyboard()
        host.onSearchClosing()
        if (!animated || Motion.off(context)) {
            animate().cancel()
            host.onSearchClosed()
            return
        }
        animate().alpha(0f).setDuration(Motion.PANEL_CLOSE).setInterpolator(Motion.decelerate)
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) = host.onSearchClosed()
            }).start()
    }

    fun query(): String = field.text.toString()

    /** Types into the field (used by checks and by the swipe-down entry). */
    fun setQuery(q: String) {
        field.setText(q)
        field.setSelection(q.length)
    }

    private fun refresh() {
        val q = query().trim()
        if (q.isEmpty()) {
            val out = ArrayList<Row>()
            var section: String? = null
            for (a in az) {
                val s = SearchRanker.section(a.label)
                if (s != section) {
                    out += Row.Section(s)
                    section = s
                }
                out += Row.App(a)
            }
            rows = out
            results = emptyList()
            index.visibility = VISIBLE
            empty.visibility = GONE
        } else {
            results = SearchRanker.rank(az, q, scores)
            rows = results.map { Row.App(it) }
            index.visibility = GONE
            empty.visibility = if (results.isEmpty()) VISIBLE else GONE
        }
        adapter.notifyDataSetChanged()
    }

    private fun launchFirst() {
        val first = results.firstOrNull() ?: return
        val pos = rows.indexOfFirst { it is Row.App && it.app == first }
        val v = (0 until list.childCount).map { list.getChildAt(it) }.firstOrNull { (it as? AppRowView)?.app == first } as? AppRowView
        if (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            Log.d("Shelf", "SearchOverlayView.launchFirst: ${first.key.packageName} at $pos")
        }
        launch(first, v)
    }

    private fun launch(app: AppEntry, row: AppRowView?) {
        hideKeyboard()
        host.onLaunch(app, row ?: this, row?.iconBounds() ?: Rect(0, 0, width, height))
    }

    /** Jumps to the section of [letter], or the next one that exists. */
    private fun jumpTo(letter: String) {
        val order = AzIndexView.LETTERS
        val from = order.indexOf(letter)
        for (l in order.drop(from)) {
            val pos = rows.indexOfFirst { it is Row.Section && it.letter == l }
            if (pos >= 0) {
                list.setSelectionFromTop(pos, 0)
                return
            }
        }
    }

    private fun showKeyboard() {
        try {
            context.getSystemService(InputMethodManager::class.java)?.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        } catch (e: RuntimeException) {
            Log.w("Shelf", "SearchOverlayView.showKeyboard: failed", e)
        }
    }

    private fun hideKeyboard() {
        try {
            context.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(field.windowToken, 0)
        } catch (e: RuntimeException) {
            Log.w("Shelf", "SearchOverlayView.hideKeyboard: failed", e)
        }
        dropFocus()
    }

    /** field.clearFocus() alone hands focus straight back to the field (the first focusable view), so take it here. */
    private fun dropFocus() {
        requestFocus()
        if (field.hasFocus()) field.clearFocus()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), backdrop)
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = rows.size
        override fun getItem(position: Int) = rows[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getViewTypeCount() = 2
        override fun getItemViewType(position: Int) = if (rows[position] is Row.Section) 0 else 1
        override fun isEnabled(position: Int) = rows[position] is Row.App
        override fun areAllItemsEnabled() = false

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View = when (val r = rows[position]) {
            is Row.Section -> (convertView as? TextView ?: TextView(context).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
                typeface = theme.semibold
                setTextColor(theme.textSecondary)
                setPadding(side.toInt(), theme.dpi(14f), 0, theme.dpi(4f))
            }).apply { text = r.letter }
            is Row.App -> (convertView as? AppRowView ?: AppRowView(context)).apply {
                app = r.app
                last = rows.getOrNull(position + 1) !is Row.App
            }
        }
    }

    /** One A to Z row: icon, label, hairline under the label. */
    inner class AppRowView(context: Context) : View(context), IconHolder {
        var app: AppEntry? = null
            set(value) {
                field = value
                contentDescription = value?.let { if (it.isWork) "${it.label}, work" else it.label }
                text = null
                invalidate()
            }
        var last = false
        private val painter = IconPainter(icons, theme, this)
        private val iconRect = RectF()
        private val sep = Paint().apply { color = theme.separator }
        private var text: CharSequence? = null
        private var down = false

        override fun shows(key: AppKey?) = key == null || app?.key == key

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) =
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), rowH)

        override fun setPressed(pressed: Boolean) {
            super.setPressed(pressed)
            if (down != pressed) {
                down = pressed
                invalidate()
            }
        }

        fun iconBounds(): Rect {
            val top = (height - rowIcon) / 2f
            return Rect(side.toInt(), top.toInt(), (side + rowIcon).toInt(), (top + rowIcon).toInt())
        }

        override fun onDraw(c: Canvas) {
            val a = app ?: return
            if (down) c.drawColor(theme.iconPlaceholder)
            val top = (height - rowIcon) / 2f
            iconRect.set(side, top, side + rowIcon, top + rowIcon)
            painter.draw(c, a, iconRect)
            val x = side + rowIcon + theme.dp(14f)
            val label = if (a.isWork) "${a.label} (work)" else a.label
            val t = text ?: TextUtils.ellipsize(label, labelPaint, width - x - theme.dp(8f), TextUtils.TruncateAt.END).also { text = it }
            c.drawText(t, 0, t.length, x, height / 2f - (labelPaint.descent() + labelPaint.ascent()) / 2f, labelPaint)
            if (!last) c.drawRect(x, height - theme.dp(0.5f), width.toFloat(), height.toFloat(), sep)
        }
    }

    /** A grey circle with an x, as in the iOS search field. */
    private inner class ClearView(context: Context) : View(context) {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.textSecondary }
        private val cross = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = theme.dp(1.6f)
            strokeCap = Paint.Cap.ROUND
            color = if (theme.night) 0xFF1C1C1E.toInt() else 0xFFF2F2F7.toInt()
        }

        override fun onDraw(c: Canvas) {
            val cx = width / 2f - theme.dp(2f)
            val cy = height / 2f
            val r = theme.dp(8.5f)
            c.drawCircle(cx, cy, r, fill)
            val d = r * 0.42f
            c.drawLine(cx - d, cy - d, cx + d, cy + d, cross)
            c.drawLine(cx - d, cy + d, cx + d, cy - d, cross)
        }
    }

    /** The magnifier inside the field. */
    private inner class MagnifierView(context: Context) : View(context) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = theme.dp(1.8f)
            strokeCap = Paint.Cap.ROUND
            color = theme.textSecondary
        }

        override fun onDraw(c: Canvas) = SearchPillView.drawMagnifier(c, theme.dp(12f), height / 2f, theme.dp(14f), p)
    }

    private companion object {
        const val PULL_SHIFT_DP = 40f
    }
}
