package com.markfoundry.shelf.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import kotlin.math.abs

/**
 * One home page: icons in a 4 x 6 flow grid, in reading order, no gaps. Icon views are reused by AppKey across
 * snapshots. During a drag the page shows a preview (the lifted icon hidden, a gap where it would land) by
 * moving icons with 150 ms translations; the next layout makes those positions real.
 */
@SuppressLint("ViewConstructor")
class HomePageView(
    context: Context,
    private val theme: Theme,
    private val icons: IconCache,
    private val host: IconView.Host,
    private val onEmptyLongPress: (HomePageView, Float, Float) -> Unit,
) : ViewGroup(context) {
    var geometry: HomeGeometry? = null
        set(value) {
            field = value
            requestLayout()
        }

    private val labelPaint = theme.homeLabelPaint()
    private val labelH = labelPaint.fontMetrics.let { it.descent - it.ascent }
    private val views = LinkedHashMap<AppKey, IconView>()
    var apps: List<AppEntry> = emptyList()
        private set
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private val longPress = Runnable {
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onEmptyLongPress(this, downX, downY)
    }

    init {
        contentDescription = "Home page"
    }

    fun setApps(list: List<AppEntry>) {
        apps = list
        val keep = list.map { it.key }.toSet()
        val it = views.entries.iterator()
        while (it.hasNext()) {
            val e = it.next()
            if (e.key !in keep) {
                removeView(e.value)
                it.remove()
            }
        }
        for (a in list) {
            val v = views.getOrPut(a.key) { IconView(context, theme, icons, host, labelPaint).also { addView(it) } }
            v.app = a
        }
        clearPreview()
        requestLayout()
    }

    fun viewFor(key: AppKey): IconView? = views[key]

    val iconViews: Collection<IconView> get() = views.values

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val g = geometry
        if (g != null) {
            val cw = MeasureSpec.makeMeasureSpec(g.pitch.toInt(), MeasureSpec.EXACTLY)
            val ch = MeasureSpec.makeMeasureSpec(g.rowH.toInt(), MeasureSpec.EXACTLY)
            for (i in 0 until childCount) getChildAt(i).measure(cw, ch)
        }
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val g = geometry ?: return
        for ((i, a) in apps.withIndex()) {
            val v = views[a.key] ?: continue
            if (i >= g.cols * g.rows) {
                v.layout(0, 0, 0, 0)
                continue
            }
            v.iconSize = g.icon
            v.iconTop = g.iconTopInCell(labelH)
            val x = g.cellLeft(i % g.cols).toInt()
            val y = g.cellTop(i / g.cols).toInt()
            v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
        }
    }

    /** The insert position under a point on this page, counting icons without [hidden]. */
    fun slotAt(x: Float, y: Float, hidden: AppKey?): Int {
        val g = geometry ?: return 0
        val count = apps.count { it.key != hidden }
        return g.cellAt(x, y).coerceAtMost(count)
    }

    /**
     * Drag preview: [hidden] is the lifted icon (not drawn), [gap] the free slot in the list without it, or null.
     * Icons pushed past the last cell fade out (they move to the next page on drop).
     */
    fun preview(hidden: AppKey?, gap: Int?) {
        val g = geometry ?: return
        var j = 0
        for (a in apps) {
            val v = views[a.key] ?: continue
            if (a.key == hidden) {
                v.alpha = 0f
                continue
            }
            val slot = if (gap != null && j >= gap) j + 1 else j
            j++
            val tx = g.cellLeft(slot % g.cols) - v.left
            val ty = g.cellTop(slot / g.cols) - v.top
            val out = slot >= g.cols * g.rows
            v.animate().translationX(if (out) v.translationX else tx).translationY(if (out) v.translationY else ty)
                .alpha(if (out) 0f else 1f).setDuration(Motion.DRAG_SHIFT).setInterpolator(Motion.easeOut).start()
        }
    }

    /** Back to the real layout, no animation. */
    fun clearPreview() {
        for (v in views.values) {
            v.animate().cancel()
            v.translationX = 0f
            v.translationY = 0f
            v.alpha = 1f
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        // Only touches on empty space get here (icons take their own): long-press opens the home menu.
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> if (abs(e.x - downX) > slop || abs(e.y - downY) > slop) removeCallbacks(longPress)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(longPress)
        }
        return true
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPress)
        super.onDetachedFromWindow()
    }
}
