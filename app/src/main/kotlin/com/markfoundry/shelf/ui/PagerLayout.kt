package com.markfoundry.shelf.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.OverScroller
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Horizontal pages (N home pages, then the Library). Snaps to a page, 30% rubber band at both ends.
 * Touch arbitration, after touch slop: mostly horizontal is a page scroll. On a home page (not the last page),
 * mostly vertical and downward, starting below the status bar, pulls the search down; mostly vertical and upward,
 * starting above the gesture bar, asks for the Library. On the Library vertical moves stay with its ScrollView.
 * A long-pressed icon blocks interception, and a drag is routed by the DragLayer above this.
 */
class PagerLayout(context: Context) : ViewGroup(context) {
    interface Listener {
        /** [position] is the scroll in pages (1.5 = halfway between page 1 and page 2). */
        fun onPageScroll(position: Float)
        fun onPageSettled(page: Int)
        /** Swipe down on a home page: [phase] START, MOVE or END; [dy] is the pull in pixels, [vy] the end velocity. */
        fun onPull(phase: Int, dy: Float, vy: Float) {}
        /** Swipe up on a home page. */
        fun onSwipeUp() {}
    }

    var listener: Listener? = null
    var currentPage = 0
        private set

    /** Vertical gestures start only below [topGuard] and above height - [bottomGuard] (status bar, gesture bar). */
    var topGuard = 0
    var bottomGuard = 0
    var swipeUpEnabled = true
    /** 1 while a pull-down runs, -1 after a swipe up (the rest of that gesture is eaten), else 0. */
    private var vertical = 0
    private var settlingAtDown = false
    private var pointer = 0
    private var downRawY = 0f

    private val vc = ViewConfiguration.get(context)
    private val slop = vc.scaledPagingTouchSlop
    private val minFling = vc.scaledMinimumFlingVelocity * 3
    private val maxFling = vc.scaledMaximumFlingVelocity
    private val scroller = OverScroller(context, Motion.decelerate)
    private var tracker: VelocityTracker? = null
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var dragging = false
    private var settled = true

    val pageCount get() = childCount

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val cw = MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY)
        val ch = MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY)
        for (i in 0 until childCount) getChildAt(i).measure(cw, ch)
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val w = r - l
        for (i in 0 until childCount) getChildAt(i).layout(i * w, 0, (i + 1) * w, b - t)
        if (changed && scroller.isFinished) scrollTo(currentPage * w, 0)
    }

    /** Only pages that overlap the screen are drawn. */
    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (child.right <= scrollX || child.left >= scrollX + width) return false
        return super.drawChild(canvas, child, drawingTime)
    }

    fun snapTo(page: Int, animate: Boolean = true) {
        val p = page.coerceIn(0, (childCount - 1).coerceAtLeast(0))
        currentPage = p
        val target = p * width
        if (!animate || width == 0 || Motion.off(context)) {
            scroller.forceFinished(true)
            scrollTo(target, 0)
            settle()
            return
        }
        val dx = target - scrollX
        settled = false
        scroller.startScroll(scrollX, 0, dx, 0, Motion.PAGE_SNAP)
        postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            scrollTo(scroller.currX, 0)
            postInvalidateOnAnimation()
        } else if (!settled && !dragging) {
            settle()
        }
    }

    private fun settle() {
        settled = true
        listener?.onPageSettled(currentPage)
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        if (width > 0) listener?.onPageScroll(l / width.toFloat())
    }

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                downRawY = e.y
                lastX = e.x
                pointer = e.getPointerId(0)
                vertical = 0
                settlingAtDown = !scroller.isFinished
                dragging = settlingAtDown
                if (dragging) scroller.forceFinished(true)
                track(e, reset = true)
            }
            MotionEvent.ACTION_MOVE -> {
                track(e)
                val dx = abs(e.x - downX)
                val dy = e.y - downY
                if (!dragging && vertical == 0) {
                    if (dx > slop && dx > abs(dy) * 1.2f) {
                        dragging = true
                        lastX = e.x
                        parent?.requestDisallowInterceptTouchEvent(true)
                    } else if (onHomePage() && !settlingAtDown && abs(dy) > slop && abs(dy) > dx * 1.2f) {
                        if (dy > 0 && downY > topGuard) {
                            vertical = 1
                            downRawY = e.y
                            listener?.onPull(PULL_START, 0f, 0f)
                        } else if (dy < 0 && swipeUpEnabled && downY < height - bottomGuard) {
                            vertical = -1
                            listener?.onSwipeUp()
                        }
                        if (vertical != 0) parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (!dragging && vertical == 0) recycle()
        }
        return dragging || vertical != 0
    }

    private fun onHomePage() = currentPage < childCount - 1

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        track(e)
        if (vertical != 0) {
            verticalTouch(e)
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                lastX = e.x
                pointer = e.getPointerId(0)
            }
            // A second finger takes over smoothly: follow whichever finger is the active one.
            MotionEvent.ACTION_POINTER_DOWN -> {
                pointer = e.getPointerId(e.actionIndex)
                lastX = e.getX(e.actionIndex)
            }
            MotionEvent.ACTION_POINTER_UP -> if (e.getPointerId(e.actionIndex) == pointer) {
                val other = if (e.actionIndex == 0) 1 else 0
                pointer = e.getPointerId(other)
                lastX = e.getX(other)
            }
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(pointer).coerceAtLeast(0)
                val x = e.getX(i)
                // Touches nobody took: still only a mostly horizontal move pages.
                if (!dragging && abs(x - downX) > slop && abs(x - downX) > abs(e.getY(i) - downY) * 1.2f) {
                    dragging = true
                    lastX = x
                }
                if (dragging) {
                    val delta = lastX - x
                    lastX = x
                    val max = (childCount - 1) * width
                    val next = scrollX + delta
                    // Rubber band past either end: the page moves 30% of the finger.
                    val step = if (next < 0 || next > max) delta * 0.3f else delta
                    scrollTo((scrollX + step).roundToInt(), 0)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    val t = tracker
                    t?.computeCurrentVelocity(1000, maxFling.toFloat())
                    val vx = t?.xVelocity ?: 0f
                    val pos = scrollX / width.toFloat()
                    val target = when {
                        vx < -minFling -> kotlin.math.floor(pos).toInt() + 1
                        vx > minFling -> kotlin.math.ceil(pos).toInt() - 1
                        else -> pos.roundToInt()
                    }
                    dragging = false
                    snapTo(target)
                }
                recycle()
            }
            MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    snapTo((scrollX / width.toFloat()).roundToInt())
                }
                recycle()
            }
        }
        return true
    }

    private fun verticalTouch(e: MotionEvent) {
        val pull = vertical == 1
        when (e.actionMasked) {
            MotionEvent.ACTION_MOVE -> if (pull) listener?.onPull(PULL_MOVE, e.y - downRawY, 0f)
            MotionEvent.ACTION_UP -> {
                if (pull) {
                    val t = tracker
                    t?.computeCurrentVelocity(1000, maxFling.toFloat())
                    listener?.onPull(PULL_END, e.y - downRawY, t?.yVelocity ?: 0f)
                }
                vertical = 0
                recycle()
            }
            MotionEvent.ACTION_CANCEL -> {
                if (pull) listener?.onPull(PULL_END, 0f, 0f)
                vertical = 0
                recycle()
            }
        }
    }

    /** Minimum fling speed (px/s) that commits a pull. */
    val flingVelocity: Int get() = minFling

    private fun track(e: MotionEvent, reset: Boolean = false) {
        if (reset) recycle()
        // The pager's own events are not shifted by its scroll, so these are steady finger positions.
        (tracker ?: VelocityTracker.obtain().also { tracker = it }).addMovement(e)
    }

    private fun recycle() {
        tracker?.recycle()
        tracker = null
    }

    companion object {
        const val PULL_START = 0
        const val PULL_MOVE = 1
        const val PULL_END = 2
    }
}
