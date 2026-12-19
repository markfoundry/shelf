package com.markfoundry.shelf.ui.library

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.TextView
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.Tile
import com.markfoundry.shelf.ui.Bars
import com.markfoundry.shelf.ui.Motion
import com.markfoundry.shelf.ui.Theme
import kotlin.math.ceil
import kotlin.math.min

/**
 * Every app of one tile: a large title and a rounded panel with a 4-column grid, over a dimmed Library.
 * Opens by growing out of the tile, closes back into it. Tap outside or Back closes.
 */
@SuppressLint("ViewConstructor")
class CategoryPanelView(
    context: Context,
    private val theme: Theme,
    private val icons: IconCache,
    private val host: Host,
) : FrameLayout(context) {
    interface Host {
        fun onLaunch(app: AppEntry, view: View, rect: android.graphics.Rect)
        fun onPanelClosed()
        fun onLongPressApp(app: AppEntry, view: View, rect: android.graphics.Rect)
        /** The Work panel's "paused" line was tapped. */
        fun onUnpauseWork(app: AppEntry) {}
    }

    var tile: Tile? = null
        private set
    private var apps: List<AppEntry> = emptyList()
    private var bars = Bars.NONE
    private var source: View? = null
    private var progress = 0f
    private var animator: ValueAnimator? = null
    var closing = false
        private set

    private val dimPaint = Paint().apply { color = theme.dim }
    private val dimAlpha = dimPaint.alpha
    private val margin = theme.dp(16f)
    private val padH = theme.dp(10f)
    private val padV = theme.dp(14f)
    private val panelW = theme.screenW - 2 * margin
    private val cellW = ((panelW - 2 * padH) / COLUMNS).toInt()
    private val iconSize = min(theme.dp(60f), cellW * 0.74f)
    private val labelPaint = theme.textPaint(12f, theme.regular, theme.text)
    private val cellH = AppCellView.height(theme, iconSize, labelPaint)

    private val title = TextView(context).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 28f)
        typeface = theme.bold
        setTextColor(theme.text)
        isSingleLine = true
        ellipsize = android.text.TextUtils.TruncateAt.END
    }
    private val adapter = Adapter()
    // A scrolled big folder: the row above fades out in the top padding instead of showing as cut labels under the
    // rounded corners. The bottom edge stays as it is (as on the Library page).
    private val grid = object : GridView(context) {
        override fun getBottomFadingEdgeStrength() = 0f
    }.apply {
        isVerticalFadingEdgeEnabled = true
        setFadingEdgeLength((padV + theme.dp(10f)).toInt())
        numColumns = COLUMNS
        stretchMode = GridView.NO_STRETCH
        columnWidth = cellW
        verticalSpacing = 0
        horizontalSpacing = 0
        selector = ColorDrawable(0)
        isVerticalScrollBarEnabled = false
        clipToPadding = false
        setPadding(padH.toInt(), padV.toInt(), padH.toInt(), padV.toInt())
        adapter = this@CategoryPanelView.adapter
        setOnItemClickListener { _, v, pos, _ ->
            val cell = v as AppCellView
            apps.getOrNull(pos)?.let { host.onLaunch(it, cell, cell.iconBounds()) }
        }
        setOnItemLongClickListener { _, v, pos, _ ->
            val cell = v as? AppCellView ?: return@setOnItemLongClickListener false
            val a = apps.getOrNull(pos) ?: return@setOnItemLongClickListener false
            host.onLongPressApp(a, cell, cell.iconBounds())
            true
        }
    }
    /** Work tile with a paused profile: a line on top that turns work apps back on. */
    private val pausedNote = TextView(context).apply {
        text = "Work apps are paused. Tap to turn on"
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        setTextColor(theme.accent)
        gravity = android.view.Gravity.CENTER
        isClickable = true
        visibility = GONE
        setOnClickListener { apps.firstOrNull { it.isPaused }?.let { host.onUnpauseWork(it) } }
    }
    private val noteH = theme.dpi(44f)
    private val panel = FrameLayout(context).apply {
        background = GradientDrawable().apply {
            setColor(theme.panel)
            cornerRadius = theme.dp(30f)
        }
        clipToOutline = true
        addView(grid, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(pausedNote, LayoutParams(LayoutParams.MATCH_PARENT, noteH))
    }

    init {
        setWillNotDraw(false)
        isClickable = true
        addView(title, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(panel, LayoutParams(panelW.toInt(), 0))
        contentDescription = "Category panel"
    }

    fun setBars(b: Bars) {
        bars = b
        if (tile != null) place()
    }

    /** Opens on [t]; [from] is the tile view to grow out of. */
    fun show(t: Tile, from: View?) {
        tile = t
        source = from
        closing = false
        title.text = t.title
        update(t)
        place()
        animateTo(1f, Motion.PANEL_OPEN, null)
    }

    fun update(t: Tile) {
        val paused = t.kind == Tile.Kind.WORK && t.apps.any { it.isPaused }
        val noteVis = if (paused) VISIBLE else GONE
        val grew = t.apps.size != apps.size || noteVis != pausedNote.visibility
        tile = t
        apps = t.apps
        pausedNote.visibility = noteVis
        (grid.layoutParams as LayoutParams).topMargin = if (paused) noteH else 0
        adapter.notifyDataSetChanged()
        // The app count or the paused line changed while open: resize the panel.
        if (grew && progress > 0f) place()
    }

    fun close(animated: Boolean, done: () -> Unit) {
        if (closing) return
        closing = true
        val finish = {
            tile = null
            host.onPanelClosed()
            done()
        }
        if (!animated || Motion.off(context)) {
            animator?.cancel()
            setProgress(0f)
            finish()
        } else {
            animateTo(0f, Motion.PANEL_CLOSE, finish)
        }
    }

    /** Title and panel geometry: centred in the space between the bars, as tall as the apps need. */
    private fun place() {
        // At least 44 dp, more with a large font so the 28 sp title is never clipped.
        val titleH = maxOf(theme.dp(44f), title.paint.fontMetrics.let { it.descent - it.ascent } + theme.dp(4f))
        val top = bars.top + theme.dp(24f)
        val bottom = theme.screenH - bars.bottom - theme.dp(24f)
        val maxPanel = bottom - top - titleH - theme.dp(10f)
        val rows = ceil(apps.size / COLUMNS.toFloat()).toInt().coerceAtLeast(1)
        val note = if (pausedNote.visibility == VISIBLE) noteH else 0
        val panelH = min(rows * cellH + 2 * padV + note, maxPanel)
        val blockH = titleH + theme.dp(10f) + panelH
        val blockTop = top + ((bottom - top) - blockH) / 2f
        (title.layoutParams as LayoutParams).apply {
            leftMargin = (margin + theme.dp(8f)).toInt()
            rightMargin = margin.toInt()
            topMargin = blockTop.toInt()
            height = titleH.toInt()
        }
        (panel.layoutParams as LayoutParams).apply {
            leftMargin = margin.toInt()
            topMargin = (blockTop + titleH + theme.dp(10f)).toInt()
            height = panelH.toInt()
        }
        requestLayout()
    }

    private fun animateTo(target: Float, duration: Long, end: (() -> Unit)?) {
        animator?.cancel()
        animator = ValueAnimator.ofFloat(progress, target).apply {
            this.duration = duration
            interpolator = Motion.decelerate
            addUpdateListener { setProgress(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }
                override fun onAnimationEnd(animation: Animator) {
                    panel.setLayerType(LAYER_TYPE_NONE, null)
                    if (!cancelled) end?.invoke()
                }
            })
            panel.setLayerType(LAYER_TYPE_HARDWARE, null)
            start()
        }
    }

    /** 0 = collapsed into the tile, 1 = open. Scales and fades the panel from the tile's bounds. */
    private fun setProgress(p: Float) {
        progress = p
        val from = sourceRect()
        if (from != null && panel.width > 0) {
            val loc = IntArray(2).also { getLocationOnScreen(it) }
            val px = panel.left + loc[0]
            val py = panel.top + loc[1]
            val sx = from.width() / panel.width
            val sy = from.height() / panel.height
            val s = sx.coerceAtMost(sy)
            panel.pivotX = 0f
            panel.pivotY = 0f
            val scale = s + (1 - s) * p
            panel.scaleX = scale
            panel.scaleY = scale
            panel.translationX = (from.left - px) * (1 - p)
            panel.translationY = (from.top - py) * (1 - p)
        }
        panel.alpha = p.coerceIn(0f, 1f)
        title.alpha = p.coerceIn(0f, 1f)
        title.translationY = (1 - p) * theme.dp(12f)
        invalidate()
    }

    private fun sourceRect(): RectF? {
        val v = source ?: return null
        if (!v.isAttachedToWindow) return null
        val loc = IntArray(2).also { v.getLocationOnScreen(it) }
        val s = v.width.toFloat()
        return RectF(loc[0].toFloat(), loc[1].toFloat(), loc[0] + s, loc[1] + s)
    }

    override fun onDraw(canvas: Canvas) {
        dimPaint.alpha = (dimAlpha * progress.coerceIn(0f, 1f)).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dimPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        // Taps that miss the panel close it.
        if (e.actionMasked == MotionEvent.ACTION_UP && !closing) close(true) {}
        return true
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(position: Int) = apps[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val v = convertView as? AppCellView ?: AppCellView(context, theme, icons, iconSize, cellW, cellH, labelPaint)
            v.app = apps[position]
            return v
        }
    }

    private companion object {
        const val COLUMNS = 4
    }
}
