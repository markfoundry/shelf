package com.markfoundry.shelf.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.text.TextPaint
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.OvershootInterpolator
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import com.markfoundry.shelf.ui.library.IconHolder
import kotlin.math.abs

/**
 * One home or dock icon: the bitmap and (on pages) a one-line label under it, drawn by hand. It handles tap,
 * press feedback, long-press (menu) and the move after a long-press that starts a drag.
 */
@SuppressLint("ViewConstructor")
class IconView(
    context: Context,
    private val theme: Theme,
    icons: IconCache,
    private val host: Host,
    private val label: TextPaint?,
) : View(context), IconHolder {
    interface Host {
        fun onIconTap(v: IconView)
        fun onIconLongPress(v: IconView)
        /**
         * The finger moved after a long-press: lift the icon. Screen coordinates: [rawX], [rawY] now, [downRawX],
         * [downRawY] where the finger first touched (the icon keeps that point under the finger).
         */
        fun onIconDragStart(v: IconView, rawX: Float, rawY: Float, downRawX: Float, downRawY: Float)
    }

    var app: AppEntry? = null
        set(value) {
            if (field == value) return
            field = value
            contentDescription = value?.let { if (it.isWork) "${it.label}, work" else it.label }
            text = null
            invalidate()
        }

    /** Icon size and its top inside the view; set by the parent's layout. */
    var iconSize = 0f
    var iconTop = 0f

    private val painter = IconPainter(icons, theme, this)
    private val iconRect = RectF()
    private var text: CharSequence? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var downRawX = 0f
    private var downRawY = 0f
    private var longPressed = false
    private val longPress = Runnable {
        longPressed = true
        parent?.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        release()
        host.onIconLongPress(this)
    }

    init {
        isClickable = true
        isLongClickable = true
        defaultFocusHighlightEnabled = false
    }

    override fun shows(key: AppKey?) = key == null || app?.key == key

    /** The icon in this view's pixels. */
    fun iconBounds(): Rect {
        layoutIcon()
        return Rect(iconRect.left.toInt(), iconRect.top.toInt(), iconRect.right.toInt(), iconRect.bottom.toInt())
    }

    /** The icon on screen. */
    fun iconOnScreen(): Rect {
        val loc = IntArray(2).also { getLocationOnScreen(it) }
        return iconBounds().apply { offset(loc[0], loc[1]) }
    }

    /** Icon and label on screen: a menu opens below the label, not over it. */
    fun menuAnchor(): Rect {
        val r = iconOnScreen()
        label?.let { p -> r.bottom += (theme.dp(5f) + p.fontMetrics.let { it.descent - it.ascent }).toInt() }
        return r
    }

    private fun layoutIcon() {
        val l = (width - iconSize) / 2f
        iconRect.set(l, iconTop, l + iconSize, iconTop + iconSize)
    }

    override fun onDraw(c: Canvas) {
        val a = app ?: return
        layoutIcon()
        painter.draw(c, a, iconRect)
        val p = label ?: return
        val t = text ?: TextUtils.ellipsize(a.label, p, width - theme.dp(4f), TextUtils.TruncateAt.END).also { text = it }
        val w = p.measureText(t, 0, t.length)
        val base = iconRect.bottom + theme.dp(5f) - p.fontMetrics.ascent
        c.drawText(t, 0, t.length, (width - w) / 2f, base, p)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x
                downY = e.y
                downRawX = e.rawX
                downRawY = e.rawY
                longPressed = false
                press()
                postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
            }
            MotionEvent.ACTION_MOVE -> {
                val moved = abs(e.x - downX) > slop || abs(e.y - downY) > slop
                if (moved && longPressed) {
                    longPressed = false
                    host.onIconDragStart(this, e.rawX, e.rawY, downRawX, downRawY)
                } else if (moved && !longPressed) {
                    removeCallbacks(longPress)
                    release()
                }
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                val tap = !longPressed && abs(e.x - downX) <= slop && abs(e.y - downY) <= slop
                release()
                longPressed = false
                if (tap) {
                    playSoundEffect(android.view.SoundEffectConstants.CLICK)
                    host.onIconTap(this)
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                longPressed = false
                release()
            }
        }
        return true
    }

    /** TalkBack and uiautomator. */
    override fun performClick(): Boolean {
        super.performClick()
        host.onIconTap(this)
        return true
    }

    override fun performLongClick(): Boolean {
        host.onIconLongPress(this)
        return true
    }

    private fun press() {
        pivotX = width / 2f
        pivotY = iconTop + iconSize / 2f
        animate().scaleX(PRESS).scaleY(PRESS).setDuration(80).setInterpolator(Motion.easeOut).start()
    }

    private fun release() {
        if (scaleX == 1f && scaleY == 1f) return
        animate().scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(spring).start()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPress)
        super.onDetachedFromWindow()
    }

    private companion object {
        const val PRESS = 0.92f
        val spring = OvershootInterpolator(2.2f)
    }
}
