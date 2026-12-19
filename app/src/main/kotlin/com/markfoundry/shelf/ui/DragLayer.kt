package com.markfoundry.shelf.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.widget.FrameLayout
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.HomeLayout
import com.markfoundry.shelf.model.Slot

/**
 * The root of HomeActivity. While a drag runs it takes every touch event (children get one CANCEL) and draws the
 * lifted icon above everything. Routing happens in dispatchTouchEvent because a long-pressed icon has already
 * asked its parents not to intercept.
 */
class DragLayer(context: Context) : FrameLayout(context) {
    var drag: DragController? = null
    private var childrenCancelled = false

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        val d = drag
        if (d != null && d.busy) {
            if (!childrenCancelled) {
                childrenCancelled = true
                val c = MotionEvent.obtain(e)
                c.action = MotionEvent.ACTION_CANCEL
                super.dispatchTouchEvent(c)
                c.recycle()
            }
            if (d.active) d.onTouch(e)
            return true
        }
        childrenCancelled = false
        return super.dispatchTouchEvent(e)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        drag?.draw(canvas)
    }
}

/**
 * Drag on home: the lifted icon follows the finger at 1.1x, the page or dock under it opens a gap (150 ms shifts),
 * holding at a screen edge for 600 ms turns the page (a new empty page past the last one), the drop commits one
 * layout edit and the icon flies into its slot. Cancel flies it home and restores the snapshot.
 */
class DragController(
    private val layer: DragLayer,
    private val theme: Theme,
    private val icons: IconCache,
    private val host: Host,
) {
    interface Host {
        val pager: PagerLayout
        val dock: DockView
        val geometry: HomeGeometry?
        /** Home pages in pager order (the Library is not one of them). */
        fun homePages(): List<HomePageView>
        /** Adds an empty page after the last one for this drag. True when added. */
        fun addDragPage(): Boolean
        /** Commit: one layout edit. [to] counts shown icons without the dragged one. */
        fun onDrop(app: AppEntry, to: Slot)
        /** The drop or cancel animation finished: show the real layout again. */
        fun onDragEnded()
    }

    /** The finger is down and dragging. */
    var active = false
        private set
    /** Dragging or the drop animation is still running. */
    val busy: Boolean get() = active || flying

    private var flying = false
    private var app: AppEntry? = null
    private var source: Slot? = null
    private var x = 0f
    private var y = 0f
    private var offX = 0f
    private var offY = 0f
    private var size = 0f
    private var target: Slot? = null
    private var shownTarget: Any? = null
    private var shownPage = -1
    private var edgeDir = 0
    private val edgeRunnable = Runnable { edgeFire() }
    private val rect = RectF()
    private val flyFrom = RectF()
    private val flyTo = RectF()
    private var fly: ValueAnimator? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val plate = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.iconPlaceholder }

    val dragging: AppEntry? get() = if (busy) app else null

    fun start(v: IconView, entry: AppEntry, from: Slot, rawX: Float, rawY: Float, downRawX: Float, downRawY: Float) {
        if (busy) return
        val loc = IntArray(2).also { layer.getLocationOnScreen(it) }
        val r = v.iconOnScreen()
        x = rawX - loc[0]
        y = rawY - loc[1]
        // The point first touched stays under the finger.
        offX = r.left - downRawX
        offY = r.top - downRawY
        size = r.width().toFloat()
        app = entry
        source = from
        target = from
        shownTarget = null
        shownPage = -1
        active = true
        layer.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        update()
        layer.invalidate()
    }

    fun onTouch(e: MotionEvent) {
        x = e.x
        y = e.y
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> update()
            MotionEvent.ACTION_UP -> drop()
            MotionEvent.ACTION_CANCEL -> cancel()
        }
        layer.invalidate()
    }

    /** Back, HOME or the activity stopping: put the icon back where it was. */
    fun cancel() {
        if (!active) return
        active = false
        layer.removeCallbacks(edgeRunnable)
        target = null
        flyHome(null)
    }

    private fun update() {
        val a = app ?: return
        val pages = host.homePages()
        val page = host.pager.currentPage
        val dock = host.dock
        var t: Slot? = null
        if (dock.isOver(y)) {
            dock.slotAt(x, a.key)?.let { t = Slot.Dock(it) }
        } else if (page in pages.indices) {
            t = Slot.Page(page, pages[page].slotAt(x, y, a.key))
        }
        target = t
        // Re-run the shift animations only when the gap moves.
        val key: Any? = t ?: "none"
        if (key != shownTarget || page != shownPage) {
            shownTarget = key
            shownPage = page
            for ((i, p) in pages.withIndex()) p.preview(a.key, (t as? Slot.Page)?.takeIf { it.page == i }?.index)
            dock.preview(a.key, (t as? Slot.Dock)?.index)
        }
        val edge = layer.width * EDGE
        val dir = when {
            dock.isOver(y) -> 0
            x < edge -> -1
            x > layer.width - edge -> 1
            else -> 0
        }
        if (dir != edgeDir) {
            edgeDir = dir
            layer.removeCallbacks(edgeRunnable)
            if (dir != 0) layer.postDelayed(edgeRunnable, Motion.EDGE_HOLD)
        }
    }

    private fun edgeFire() {
        val a = app ?: return
        if (!active || edgeDir == 0) return
        val pages = host.homePages()
        var next = host.pager.currentPage + edgeDir
        if (next < 0) return
        if (next >= pages.size) {
            // Past the last page: a new empty page, unless the last one is already empty without this icon.
            if (pages.lastOrNull()?.apps?.any { it.key != a.key } != true) return
            if (!host.addDragPage()) return
            next = host.homePages().size - 1
        }
        host.pager.snapTo(next)
        shownTarget = null
        update()
        layer.postDelayed(edgeRunnable, Motion.EDGE_HOLD)
    }

    private fun drop() {
        val a = app ?: return
        active = false
        layer.removeCallbacks(edgeRunnable)
        edgeDir = 0
        val t = target
        if (t == null) {
            flyHome(null)
            return
        }
        host.onDrop(a, t)
        flyTo(slotRect(t, a), null)
    }

    /** Back to the source slot (the layout did not change). */
    private fun flyHome(done: (() -> Unit)?) {
        val a = app ?: return
        val s = source ?: return
        // Reset the previews first so the source slot is where it was.
        for (p in host.homePages()) p.preview(a.key, null)
        host.dock.preview(a.key, null)
        val pages = host.homePages()
        if (s is Slot.Page && s.page != host.pager.currentPage && s.page in pages.indices) host.pager.snapTo(s.page)
        flyTo(slotRect(s, a, original = true), done)
    }

    /** The icon rect of a slot on screen; [original] means the slot in the unchanged layout. */
    private fun slotRect(s: Slot, a: AppEntry, original: Boolean = false): RectF {
        val g = host.geometry ?: return RectF(rect)
        return when (s) {
            is Slot.Dock -> {
                val others = host.dock.apps.count { it.key != a.key }
                val n = if (original) host.dock.apps.size else (others + 1).coerceAtMost(HomeLayout.DOCK_MAX)
                val l = g.dockSlotLeft(s.index, n)
                val t = g.dockTop + g.dockPad
                RectF(l, t, l + g.icon, t + g.icon)
            }
            is Slot.Page -> {
                val i = s.index.coerceAtMost(g.cols * g.rows - 1)
                val label = theme.homeLabelPaint().fontMetrics.let { it.descent - it.ascent }
                val l = g.cellLeft(i % g.cols) + (g.pitch - g.icon) / 2f
                val t = g.cellTop(i / g.cols) + g.iconTopInCell(label)
                RectF(l, t, l + g.icon, t + g.icon)
            }
        }
    }

    private fun flyTo(to: RectF, done: (() -> Unit)?) {
        current(flyFrom)
        flyTo.set(to)
        flying = true
        fly?.cancel()
        val finish: () -> Unit = {
            flying = false
            fly = null
            layer.invalidate()
            host.onDragEnded()
            done?.invoke()
        }
        if (Motion.off(layer.context)) {
            finish()
            return
        }
        fly = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = Motion.DROP
            interpolator = Motion.easeOut
            addUpdateListener {
                val f = it.animatedValue as Float
                rect.set(
                    flyFrom.left + (flyTo.left - flyFrom.left) * f, flyFrom.top + (flyTo.top - flyFrom.top) * f,
                    flyFrom.right + (flyTo.right - flyFrom.right) * f, flyFrom.bottom + (flyTo.bottom - flyFrom.bottom) * f,
                )
                layer.invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) = finish()
            })
            start()
        }
    }

    /** The lifted icon under the finger: 1.1x around its centre. */
    private fun current(out: RectF) {
        val cx = x + offX + size / 2f
        val cy = y + offY + size / 2f
        val half = size * LIFT / 2f
        out.set(cx - half, cy - half, cx + half, cy + half)
    }

    fun draw(c: Canvas) {
        val a = app ?: return
        if (!busy) return
        if (active) current(rect)
        val b = icons.get(a)
        if (b != null) c.drawBitmap(b, null, rect, paint)
        else c.drawRoundRect(rect, rect.width() * 0.225f, rect.width() * 0.225f, plate)
    }

    private companion object {
        const val LIFT = 1.1f
        /** Edge zone for turning pages, as a share of the width. */
        const val EDGE = 0.1f
    }
}
