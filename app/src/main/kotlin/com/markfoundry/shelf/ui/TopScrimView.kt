package com.markfoundry.shelf.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View

/**
 * A soft dark band at the top of home, behind white status bar icons, when the wallpaper is not light enough for
 * dark icons ([Theme.topScrim]; nothing on a light wallpaper). It fades out towards the first row of icons.
 */
@SuppressLint("ViewConstructor")
class TopScrimView(context: Context, private val theme: Theme) : View(context) {
    private val paint = Paint()
    private var shaderFor = -1

    /** Status bar height; the band is about twice as tall. */
    var barTop = 0
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    init {
        isClickable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        if (theme.topScrim == 0) visibility = GONE
    }

    private fun bandHeight() = (barTop * 2.2f).coerceAtLeast(theme.dp(48f))

    override fun onDraw(c: Canvas) {
        if (theme.topScrim == 0) return
        val h = bandHeight()
        if (shaderFor != h.toInt()) {
            shaderFor = h.toInt()
            paint.shader = LinearGradient(0f, 0f, 0f, h, theme.topScrim, theme.topScrim and 0x00FFFFFF, Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, width.toFloat(), h, paint)
    }
}
