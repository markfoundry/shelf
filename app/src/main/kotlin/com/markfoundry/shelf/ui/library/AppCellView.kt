package com.markfoundry.shelf.ui.library

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import com.markfoundry.shelf.ui.IconPainter
import com.markfoundry.shelf.ui.Theme

/** A view that draws app icons, so the controller can redraw it when an icon arrives. */
interface IconHolder {
    fun shows(key: AppKey?): Boolean
}

/** Icon with its label under it: one cell of the category panel. */
@SuppressLint("ViewConstructor")
class AppCellView(
    context: Context,
    private val theme: Theme,
    icons: IconCache,
    private val iconSize: Float,
    private val cellW: Int,
    private val cellH: Int,
    private val label: TextPaint,
) : View(context), IconHolder {
    var app: AppEntry? = null
        set(value) {
            field = value
            contentDescription = value?.let { if (it.isWork) "${it.label}, work" else it.label }
            text = null
            invalidate()
        }

    private val painter = IconPainter(icons, theme, this)
    private val iconRect = RectF()
    private var text: CharSequence? = null
    private val topPad = theme.dp(10f)
    private val labelGap = theme.dp(7f)
    private var down = false

    override fun shows(key: AppKey?) = key == null || app?.key == key

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) = setMeasuredDimension(cellW, cellH)

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        if (down != pressed) {
            down = pressed
            invalidate()
        }
    }

    /** The icon rect in view pixels (launch animation source). */
    fun iconBounds(): Rect {
        layoutIcon()
        return Rect(iconRect.left.toInt(), iconRect.top.toInt(), iconRect.right.toInt(), iconRect.bottom.toInt())
    }

    private fun layoutIcon() {
        val l = (width - iconSize) / 2f
        iconRect.set(l, topPad, l + iconSize, topPad + iconSize)
    }

    override fun onDraw(c: Canvas) {
        val a = app ?: return
        layoutIcon()
        if (down) iconRect.inset(iconSize * 0.05f, iconSize * 0.05f)
        painter.draw(c, a, iconRect)
        val t = text ?: TextUtils.ellipsize(a.label, label, width - theme.dp(6f), TextUtils.TruncateAt.END).also { text = it }
        val w = label.measureText(t, 0, t.length)
        val base = topPad + iconSize + labelGap - label.fontMetrics.ascent
        c.drawText(t, 0, t.length, (width - w) / 2f, base, label)
    }

    companion object {
        fun height(theme: Theme, iconSize: Float, label: Paint): Int {
            val fm = label.fontMetrics
            return (theme.dp(10f) + iconSize + theme.dp(7f) + (fm.descent - fm.ascent) + theme.dp(10f)).toInt()
        }
    }
}
