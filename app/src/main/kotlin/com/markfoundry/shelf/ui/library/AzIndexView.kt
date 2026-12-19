package com.markfoundry.shelf.ui.library

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import com.markfoundry.shelf.ui.GestureEdges
import com.markfoundry.shelf.ui.Theme
import kotlin.math.min

/**
 * The side index strip of the A to Z list: touch or drag maps y to a letter. [limitExclusion]: the window is not a
 * home window, so its gesture exclusion is capped to the system's per-edge limit (the middle of the strip).
 */
@SuppressLint("ViewConstructor")
class AzIndexView(
    context: Context,
    private val theme: Theme,
    private val limitExclusion: Boolean,
    private val onLetter: (String) -> Unit,
) : View(context) {
    private val paint = theme.textPaint(11f, theme.semibold, theme.accent)
    private val letterSize = paint.textSize
    private val maxStep = theme.dp(17f)
    private var last: String? = null

    init {
        contentDescription = "A to Z index"
    }

    private fun step() = min(maxStep, (height - paddingTop - paddingBottom) / LETTERS.size.toFloat())

    /** The strip sits on the right edge, inside the Back gesture zone: ask the system to leave it to us. */
    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (!changed) return
        // Large fonts: letters never grow past their step, so they cannot overlap.
        paint.textSize = min(letterSize, step() * 0.82f)
        val (t, b) = if (limitExclusion) GestureEdges.band(0, height, theme.dpi(GestureEdges.LIMIT_DP)) else 0 to height
        systemGestureExclusionRects = listOf(android.graphics.Rect(0, t, width, b))
    }

    private fun top() = paddingTop + (height - paddingTop - paddingBottom - step() * LETTERS.size) / 2f

    override fun onDraw(c: Canvas) {
        val s = step()
        var y = top() + s / 2f - (paint.descent() + paint.ascent()) / 2f
        for (l in LETTERS) {
            c.drawText(l, (width - paint.measureText(l)) / 2f, y, paint)
            y += s
        }
    }

    /** The letter at [y], or null outside the strip. */
    fun letterAt(y: Float): String? {
        val i = ((y - top()) / step()).toInt()
        return LETTERS.getOrNull(i.coerceIn(0, LETTERS.size - 1))
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val l = letterAt(e.y)
                if (l != null && l != last) {
                    last = l
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    onLetter(l)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> last = null
        }
        return true
    }

    companion object {
        val LETTERS = ('A'..'Z').map { it.toString() } + "#"
    }
}
