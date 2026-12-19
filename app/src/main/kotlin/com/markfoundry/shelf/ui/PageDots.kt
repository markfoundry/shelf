package com.markfoundry.shelf.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import kotlin.math.abs

/**
 * Page dots above the dock: one per home page, and a small 2 x 2 grid glyph last for the App Library.
 * The active dot follows the pager's scroll position, cross-fading between neighbours.
 */
@SuppressLint("ViewConstructor")
class PageDots(context: Context, private val theme: Theme) : View(context) {
    var geometry: HomeGeometry? = null
        set(value) {
            field = value
            invalidate()
        }

    /** Home pages; the Library glyph comes after them. */
    var homePages = 1
        set(value) {
            if (field == value) return
            field = value
            contentDescription = "Page dots, $value home pages and the App Library"
            invalidate()
        }

    /** Pager position in pages (1.5 = halfway between the second and third page). */
    var position = 0f
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = theme.homeDot
        if (!theme.wallDark) setShadowLayer(theme.dp(1.5f), 0f, theme.dp(0.3f), 0x66000000)
    }
    private val dot = theme.dp(7f)
    private val step = theme.dp(16f)
    private val r = RectF()

    init {
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun onDraw(c: Canvas) {
        val g = geometry ?: return
        val n = homePages + 1
        val cy = g.dotsTop + g.dotsH / 2f
        val left = (width - (n - 1) * step) / 2f
        for (i in 0 until n) {
            val on = (1f - abs(position - i)).coerceIn(0f, 1f)
            paint.alpha = (255 * (INACTIVE + (1f - INACTIVE) * on)).toInt()
            val cx = left + i * step
            // The active dot is a little larger, cross-fading with the scroll.
            val d = dot * (1f + GROW * on)
            if (i < homePages) {
                c.drawCircle(cx, cy, d / 2f, paint)
            } else {
                // The Library: four small rounded squares.
                val s = d * 0.46f
                val gap = d - 2 * s
                for (k in 0 until 4) {
                    val x = cx - d / 2f + (k % 2) * (s + gap)
                    val y = cy - d / 2f + (k / 2) * (s + gap)
                    r.set(x, y, x + s, y + s)
                    c.drawRoundRect(r, s * 0.3f, s * 0.3f, paint)
                }
            }
        }
    }

    private companion object {
        const val INACTIVE = 0.4f
        const val GROW = 0.15f
    }
}
