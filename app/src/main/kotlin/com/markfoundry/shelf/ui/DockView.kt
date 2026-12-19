package com.markfoundry.shelf.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import kotlin.math.abs

/**
 * The dock: a frosted pill with up to 4 icons and no labels, centred like iOS. Full screen size; it only takes
 * touches inside the pill. A swipe up that starts on it opens the Library (when [onSwipeUp] is set).
 */
@SuppressLint("ViewConstructor")
class DockView(
    context: Context,
    private val theme: Theme,
    private val icons: IconCache,
    private val host: IconView.Host,
) : ViewGroup(context) {
    var geometry: HomeGeometry? = null
        set(value) {
            field = value
            requestLayout()
            invalidate()
        }

    /** Called for an upward swipe on the dock; null turns the gesture off. */
    var onSwipeUp: (() -> Unit)? = null

    private val views = LinkedHashMap<AppKey, IconView>()
    var apps: List<AppEntry> = emptyList()
        private set
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.dockFill }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = theme.dp(0.75f)
        color = theme.dockStroke
    }
    private val slop = ViewConfiguration.get(context).scaledPagingTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var swiped = false

    init {
        setWillNotDraw(false)
        contentDescription = "Dock"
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
        for (a in list) views.getOrPut(a.key) { IconView(context, theme, icons, host, null).also { addView(it) } }.app = a
        clearPreview()
        requestLayout()
    }

    fun viewFor(key: AppKey): IconView? = views[key]

    val iconViews: Collection<IconView> get() = views.values

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val g = geometry
        if (g != null) {
            val s = MeasureSpec.makeMeasureSpec(g.icon.toInt(), MeasureSpec.EXACTLY)
            for (i in 0 until childCount) getChildAt(i).measure(s, s)
        }
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val g = geometry ?: return
        val n = apps.size
        for ((i, a) in apps.withIndex()) {
            val v = views[a.key] ?: continue
            v.iconSize = g.icon
            v.iconTop = 0f
            val x = g.dockSlotLeft(i, n).toInt()
            val y = (g.dockTop + g.dockPad).toInt()
            v.layout(x, y, x + v.measuredWidth, y + v.measuredHeight)
        }
    }

    override fun onDraw(c: Canvas) {
        val g = geometry ?: return
        val r = g.dockH * 0.36f
        c.drawRoundRect(g.dockRect, r, r, fill)
        c.drawRoundRect(g.dockRect, r, r, stroke)
    }

    /** True when a drag at screen-relative [y] is over the dock (a little above the pill counts too). */
    fun isOver(y: Float): Boolean {
        val g = geometry ?: return false
        return y >= g.dockTop - theme.dp(12f)
    }

    /** The insert position under [x] when [hidden] is lifted; null when the dock is full without it. */
    fun slotAt(x: Float, hidden: AppKey?): Int? {
        val g = geometry ?: return null
        val count = apps.count { it.key != hidden }
        if (count >= com.markfoundry.shelf.model.HomeLayout.DOCK_MAX) return null
        return g.dockSlotAt(x, count + 1)
    }

    /** Drag preview, like [HomePageView.preview]: icons re-centre around the gap. */
    fun preview(hidden: AppKey?, gap: Int?) {
        val g = geometry ?: return
        val shown = apps.filter { it.key != hidden }
        val n = shown.size + if (gap != null) 1 else 0
        views[hidden]?.alpha = 0f
        for ((j, a) in shown.withIndex()) {
            val v = views[a.key] ?: continue
            val slot = if (gap != null && j >= gap) j + 1 else j
            v.animate().translationX(g.dockSlotLeft(slot, n) - v.left).alpha(1f)
                .setDuration(Motion.DRAG_SHIFT).setInterpolator(Motion.easeOut).start()
        }
    }

    fun clearPreview() {
        for (v in views.values) {
            v.animate().cancel()
            v.translationX = 0f
            v.translationY = 0f
            v.alpha = 1f
        }
    }

    // Only touches inside the pill belong to the dock; the rest of the screen goes to the pager below.
    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val g = geometry ?: return false
        if (e.actionMasked == MotionEvent.ACTION_DOWN && (e.y < g.dockTop || e.y > g.dockBottom || alpha < 0.5f)) return false
        return super.dispatchTouchEvent(e)
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean = swipeCheck(e)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        swipeCheck(e)
        return true
    }

    private fun swipeCheck(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                swiped = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = e.y - downY
                if (!swiped && onSwipeUp != null && -dy > slop && -dy > abs(e.x - downX) * 1.2f) {
                    swiped = true
                    onSwipeUp?.invoke()
                }
            }
        }
        return swiped
    }
}
