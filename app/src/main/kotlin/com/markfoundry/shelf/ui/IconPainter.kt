package com.markfoundry.shelf.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.View
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.data.IconLoader
import com.markfoundry.shelf.model.AppEntry

/** Draws an app icon into a rect: a neutral plate until the bitmap arrives, then a 120 ms fade in. */
class IconPainter(private val icons: IconCache, theme: Theme, private val host: View) {
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val placeholderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.iconPlaceholder }
    private val placeholderAlpha = placeholderPaint.alpha

    fun draw(c: Canvas, e: AppEntry, r: RectF) {
        val b = icons.get(e)
        val age = if (b == null) 0L else SystemClock.uptimeMillis() - icons.arrivedAt(e.key)
        val shown = if (b == null) 0f else if (Motion.off) 1f else (age.toFloat() / Motion.ICON_FADE).coerceIn(0f, 1f)
        if (shown < 1f) {
            val rad = r.width() * IconLoader.CORNER
            placeholderPaint.alpha = (placeholderAlpha * (1f - shown)).toInt()
            c.drawRoundRect(r, rad, rad, placeholderPaint)
        }
        if (b != null) {
            bitmapPaint.alpha = (255 * shown).toInt()
            c.drawBitmap(b, null, r, bitmapPaint)
            if (shown < 1f) host.postInvalidateOnAnimation()
        }
    }
}
