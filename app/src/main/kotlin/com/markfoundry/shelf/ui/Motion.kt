package com.markfoundry.shelf.ui

import android.animation.ValueAnimator
import android.content.Context
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator

/** Durations and curves. ValueAnimator already honours "remove animations"; [off] covers the hand-run ones. */
object Motion {
    const val PANEL_OPEN = 250L
    const val PANEL_CLOSE = 200L
    const val ICON_FADE = 120L
    const val SEARCH_OPEN = 220L
    const val PAGE_SNAP = 320
    const val DRAG_SHIFT = 150L
    const val DROP = 160L
    const val EDGE_HOLD = 600L
    const val MENU_OPEN = 150L
    const val MENU_CLOSE = 110L

    val decelerate = DecelerateInterpolator(2f)
    /** iOS-like ease out. */
    val easeOut = PathInterpolator(0.2f, 0.9f, 0.3f, 1f)

    /** True when "Remove animations" (animator duration scale 0) is on: hand-run motion jumps to its end. */
    @Suppress("UNUSED_PARAMETER")
    fun off(context: Context): Boolean = off

    /** Cheap enough for draw paths: the framework caches the scale. */
    val off: Boolean get() = !ValueAnimator.areAnimatorsEnabled()
}
