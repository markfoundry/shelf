package com.markfoundry.shelf.ui.library

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ScrollView
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.model.LibraryState
import com.markfoundry.shelf.model.Tile
import com.markfoundry.shelf.ui.Bars
import com.markfoundry.shelf.ui.LibraryMetrics
import com.markfoundry.shelf.ui.Theme
import kotlin.math.ceil

/**
 * The App Library page: a pinned search pill and a scrolling 2-column grid of tiles over a scrim.
 * It knows nothing about the pager: HomeActivity and LibraryActivity both host it through [Host].
 */
@SuppressLint("ViewConstructor")
class LibraryPageView(
    context: Context,
    private val theme: Theme,
    private val icons: IconCache,
    private val host: Host,
) : FrameLayout(context) {
    interface Host : CategoryTileView.Host {
        fun onOpenSearch(from: View)
        /** Long-press on the search pill: a small menu with Shelf Settings. */
        fun onPillLongPress(from: View)
    }

    val metrics = LibraryMetrics(theme.screenW, theme)
    private val scrimPaint = Paint().apply { color = theme.scrim }
    private val scrimAlpha = scrimPaint.alpha
    private val grid = TileGrid(context)
    private val scroll = TopFadeScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        isVerticalFadingEdgeEnabled = true
        setFadingEdgeLength(theme.dpi(18f))
        clipToPadding = false
        overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        addView(grid, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    val pill = SearchPillView(context, theme, "App Library").apply {
        contentDescription = "Search App Library"
        setOnClickListener { host.onOpenSearch(it) }
        setOnLongClickListener {
            host.onPillLongPress(it)
            true
        }
    }
    private var bars = Bars.NONE

    /** 0 to 1: how much of the page's own scrim shows. LibraryActivity uses 1; Home draws a screen-wide [ScrimView]. */
    var scrimFraction = 1f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    init {
        setWillNotDraw(false)
        addView(scroll, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(pill, LayoutParams(LayoutParams.MATCH_PARENT, metrics.pillH.toInt()))
        applyBars()
    }

    fun setBars(b: Bars) {
        bars = b
        applyBars()
    }

    private fun applyBars() {
        val side = metrics.side.toInt()
        (pill.layoutParams as LayoutParams).apply {
            topMargin = bars.top + metrics.pillTop.toInt()
            leftMargin = side + bars.left
            rightMargin = side + bars.right
        }
        (scroll.layoutParams as LayoutParams).topMargin = bars.top + (metrics.pillTop + metrics.pillH + theme.dp(4f)).toInt()
        scroll.setPadding(bars.left, 0, bars.right, bars.bottom + theme.dpi(20f))
        grid.setPadding(0, (metrics.gridTop - theme.dp(4f)).toInt(), 0, 0)
        requestLayout()
    }

    fun setLibrary(state: LibraryState) = grid.setTiles(state.tiles)

    /** Back to the first row (a new launch of the standalone Library). */
    fun scrollToTop() = scroll.scrollTo(0, 0)

    /** Fades the pill and tiles (not the scrim), e.g. while search covers the page. */
    fun fadeContent(visible: Boolean, duration: Long) {
        val a = if (visible) 1f else 0f
        for (v in listOf(scroll, pill)) v.animate().alpha(a).setDuration(duration).start()
    }

    override fun onDraw(canvas: Canvas) {
        scrimPaint.alpha = (scrimAlpha * scrimFraction).toInt()
        if (scrimPaint.alpha > 0) canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
    }

    /** Two columns of tiles; children are reused across snapshots. */
    private inner class TileGrid(context: Context) : ViewGroup(context) {
        private val views = ArrayList<CategoryTileView>()

        fun setTiles(tiles: List<Tile>) {
            val count = views.size
            while (views.size < tiles.size) {
                val v = CategoryTileView(context, theme, metrics, icons, host)
                views += v
                addView(v)
            }
            while (views.size > tiles.size) removeView(views.removeAt(views.size - 1))
            for (i in tiles.indices) views[i].tile = tiles[i]
            // Tiles have a fixed size: only a new count needs a layout pass.
            if (views.size != count) requestLayout()
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            for (v in views) v.measure(0, 0)
            val rows = (views.size + 1) / 2
            val h = paddingTop + paddingBottom + rows * metrics.cellH + (rows - 1).coerceAtLeast(0) * metrics.rowGap
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), ceil(h).toInt())
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val usable = width - paddingLeft - paddingRight
            val side = (usable - 2 * metrics.tile - metrics.gapX) / 2f
            for ((i, v) in views.withIndex()) {
                val x = paddingLeft + side + (i % 2) * (metrics.tile + metrics.gapX)
                val y = paddingTop + (i / 2) * (metrics.cellH + metrics.rowGap)
                v.layout(x.toInt(), y.toInt(), x.toInt() + v.measuredWidth, y.toInt() + v.measuredHeight)
            }
        }
    }
}

/** A screen-wide Library scrim whose strength follows the pager, so the frosting fades in across the whole screen. */
@SuppressLint("ViewConstructor")
class ScrimView(context: Context, theme: Theme) : View(context) {
    private val paint = Paint().apply { color = theme.scrim }
    private val full = paint.alpha

    var fraction = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        paint.alpha = (full * fraction).toInt()
        if (paint.alpha > 0) canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
    }
}

/** Fades only the top edge (under the pill); the bottom runs on under the gesture bar. */
private class TopFadeScrollView(context: Context) : ScrollView(context) {
    override fun getBottomFadingEdgeStrength() = 0f
}

/** The 44 dp pill: magnifier and a centred placeholder. Used by the Library page and as the search field's backdrop. */
@SuppressLint("ViewConstructor")
class SearchPillView(context: Context, private val theme: Theme, private val hint: String) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.pill }
    private val glyph = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = theme.dp(1.8f)
        strokeCap = Paint.Cap.ROUND
        color = theme.textSecondary
    }
    private val text = theme.textPaint(17f, theme.regular, theme.textSecondary)
    private val rect = RectF()

    init {
        isClickable = true
        isFocusable = true
        defaultFocusHighlightEnabled = false
    }

    override fun onDraw(c: Canvas) {
        rect.set(0f, 0f, width.toFloat(), height.toFloat())
        val r = height / 2f
        c.drawRoundRect(rect, r, r, fill)
        val tw = text.measureText(hint)
        val g = theme.dp(14f)
        val gap = theme.dp(6f)
        val left = (width - (g + gap + tw)) / 2f
        val cy = height / 2f
        drawMagnifier(c, left, cy, g, glyph)
        c.drawText(hint, left + g + gap, cy - (text.descent() + text.ascent()) / 2f, text)
    }

    companion object {
        /** A magnifier [size] wide whose left edge is [left], centred on [cy]. */
        fun drawMagnifier(c: Canvas, left: Float, cy: Float, size: Float, p: Paint) {
            val rad = size * 0.36f
            val cx = left + rad + p.strokeWidth / 2
            val ccy = cy - size * 0.1f
            c.drawCircle(cx, ccy, rad, p)
            val d = rad * 0.707f
            c.drawLine(cx + d, ccy + d, left + size, ccy + d + (left + size - cx - d), p)
        }
    }
}
