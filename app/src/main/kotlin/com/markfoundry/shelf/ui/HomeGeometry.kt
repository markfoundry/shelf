package com.markfoundry.shelf.ui

import android.graphics.RectF
import com.markfoundry.shelf.model.HomeLayout
import kotlin.math.max
import kotlin.math.min

/**
 * Home geometry for one screen size and set of insets, iOS proportions: 4 columns of 60 dp icons, 6 rows between
 * the status bar and the page dots, a dock pill above the gesture bar. All values in pixels.
 */
class HomeGeometry(val w: Int, val h: Int, val bars: Bars, t: Theme) {
    val cols = HomeLayout.COLS
    val rows = HomeLayout.ROWS

    /** Outer margin to the first icon and the gap between icons. */
    private val outer = w * 0.075f + bars.left
    val icon = min(t.dp(60f), (w - bars.left - bars.right - 2 * outer) / (cols + (cols - 1) * 0.55f))
    private val gap = (w - bars.left - bars.right - 2 * outer - cols * icon) / (cols - 1)
    /** Column pitch; a cell is one pitch wide, centred on its icon. */
    val pitch = icon + gap

    val labelGap = t.dp(5f)

    // Dock: a pill above the gesture bar, icons on the grid columns.
    val dockPad = t.dp(13f)
    val dockH = icon + 2 * dockPad
    val dockBottom = h - bars.bottom - t.dp(8f)
    val dockTop = dockBottom - dockH
    val dockSide = t.dp(10f) + bars.left
    val dockRect = RectF(dockSide, dockTop, w - t.dp(10f) - bars.right, dockBottom)

    // Dots: just above the dock.
    val dotsH = t.dp(22f)
    val dotsTop = dockTop - t.dp(6f) - dotsH

    // Page grid.
    val gridTop = bars.top + t.dp(18f)
    val gridBottom = dotsTop - t.dp(4f)
    val rowH = max(1f, (gridBottom - gridTop) / rows)

    /** Left edge of the cell of column [c]. */
    fun cellLeft(c: Int) = outer + c * pitch - gap / 2

    fun cellTop(r: Int) = gridTop + r * rowH

    /** Where the icon sits inside a cell (the icon and label block is centred in the row). */
    fun iconTopInCell(labelH: Float) = max(0f, (rowH - icon - labelGap - labelH) / 2f)

    /** The cell index (row major) under a point on a page, clamped to the grid. */
    fun cellAt(x: Float, y: Float): Int {
        val c = ((x - cellLeft(0)) / pitch).toInt().coerceIn(0, cols - 1)
        val r = ((y - gridTop) / rowH).toInt().coerceIn(0, rows - 1)
        return r * cols + c
    }

    /** Left edge of slot [i] when the dock holds [n] icons: centred, one pitch apart. */
    fun dockSlotLeft(i: Int, n: Int): Float {
        val total = n * icon + (n - 1).coerceAtLeast(0) * gap
        return (w - total) / 2f + i * pitch
    }

    /** The dock slot under [x] when the dock would hold [n] icons. */
    fun dockSlotAt(x: Float, n: Int): Int {
        if (n <= 1) return 0
        val first = dockSlotLeft(0, n) - gap / 2
        return ((x - first) / pitch).toInt().coerceIn(0, n - 1)
    }
}
