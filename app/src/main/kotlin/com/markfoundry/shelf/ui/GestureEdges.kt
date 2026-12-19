package com.markfoundry.shelf.ui

import android.graphics.Rect

/**
 * System gesture exclusion. With gesture navigation a swipe that starts in the left or right edge zone is Back.
 * Shelf asks the system to leave some edge strips to it: the home pager's edges (page swipes, drag edge-hold) and
 * the A to Z strip. Android honours at most [LIMIT_DP] per edge for normal windows (the bottom-most part first);
 * the HOME window is exempt in AOSP. One UI is a phone check.
 */
object GestureEdges {
    const val LIMIT_DP = 200f

    /** Left and right strips as wide as the Back zones, from [top] to [bottom]. Empty with 3-button navigation. */
    fun strips(width: Int, top: Int, bottom: Int, bars: Bars): List<Rect> {
        if (width <= 0 || bottom <= top) return emptyList()
        val out = ArrayList<Rect>(2)
        if (bars.gestureLeft > 0) out += Rect(0, top, bars.gestureLeft, bottom)
        if (bars.gestureRight > 0) out += Rect(width - bars.gestureRight, top, width, bottom)
        return out
    }

    /** The part of [top] to [bottom] that fits the per-edge limit, centred: (top, bottom). */
    fun band(top: Int, bottom: Int, limit: Int): Pair<Int, Int> {
        val h = bottom - top
        if (h <= limit) return top to bottom
        val t = top + (h - limit) / 2
        return t to t + limit
    }
}
