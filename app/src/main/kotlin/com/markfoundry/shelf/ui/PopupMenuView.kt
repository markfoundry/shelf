package com.markfoundry.shelf.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.ShapeDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.max
import kotlin.math.min

/**
 * A context menu over a light dim: a rounded card of text rows next to the long-pressed icon (below it when there
 * is room, else above). Grows from the icon with a small overshoot. A tap outside or Back closes it.
 */
@SuppressLint("ViewConstructor")
class PopupMenuView(
    context: Context,
    private val theme: Theme,
    /** The long-pressed icon in screen pixels. */
    private val anchor: Rect,
    items: List<Item>,
    private val bars: Bars,
    private val onClosed: (PopupMenuView) -> Unit,
) : ViewGroup(context) {
    data class Item(
        val title: String,
        val enabled: Boolean = true,
        val destructive: Boolean = false,
        /** Drawn in the accent colour and bold, e.g. the current category. */
        val current: Boolean = false,
        val action: () -> Unit = {},
    )

    var closing = false
        private set
    private var progress = 0f
    private val dim = Paint().apply { color = theme.menuDim }
    private val dimAlpha = dim.alpha
    private val cardW = min(theme.dp(260f), theme.screenW - theme.dp(24f)).toInt()
    private val rows = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        showDividers = LinearLayout.SHOW_DIVIDER_MIDDLE
        dividerDrawable = ShapeDrawable().apply {
            paint.color = theme.separator
            intrinsicHeight = max(1, theme.dpi(0.5f))
        }
    }
    private val card = ScrollView(context).apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        background = GradientDrawable().apply {
            setColor(theme.menuFill)
            cornerRadius = theme.dp(14f)
        }
        clipToOutline = true
        elevation = theme.dp(12f)
        addView(rows, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    init {
        setWillNotDraw(false)
        isClickable = true
        contentDescription = "Menu"
        for (item in items) rows.addView(row(item), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        addView(card)
        card.alpha = 0f
    }

    private fun row(item: Item) = TextView(context).apply {
        text = item.title
        contentDescription = item.title
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
        typeface = if (item.current) theme.semibold else theme.regular
        setTextColor(
            when {
                !item.enabled -> theme.disabledText
                item.destructive -> theme.destructive
                item.current -> theme.accent
                else -> theme.text
            },
        )
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
        minHeight = theme.dpi(46f)
        setPadding(theme.dpi(16f), theme.dpi(11f), theme.dpi(16f), theme.dpi(11f))
        isEnabled = item.enabled
        if (item.enabled) {
            isClickable = true
            val tv = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
            if (tv.resourceId != 0) foreground = context.getDrawable(tv.resourceId)
            setOnClickListener { close(true) { item.action() } }
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        val maxH = (h - bars.top - bars.bottom - theme.dp(32f)).toInt().coerceAtLeast(theme.dpi(100f))
        card.measure(MeasureSpec.makeMeasureSpec(cardW, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST))
        setMeasuredDimension(w, h)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val loc = IntArray(2).also { getLocationOnScreen(it) }
        val a = Rect(anchor).apply { offset(-loc[0], -loc[1]) }
        val w = card.measuredWidth
        val h = card.measuredHeight
        val gap = theme.dpi(10f)
        val margin = theme.dpi(12f)
        val below = a.bottom + gap + h <= height - bars.bottom - margin
        val top = if (below) a.bottom + gap else max(bars.top + margin, a.top - gap - h)
        val left = (if (a.centerX() < width / 2) a.left else a.right - w).coerceIn(margin + bars.left, max(margin, width - w - margin - bars.right))
        card.layout(left, top, left + w, top + h)
        card.pivotX = (a.centerX() - left).toFloat().coerceIn(0f, w.toFloat())
        card.pivotY = if (below) 0f else h.toFloat()
    }

    fun show() {
        closing = false
        animateTo(1f, Motion.MENU_OPEN, OvershootInterpolator(1.4f), null)
    }

    fun close(animated: Boolean, then: (() -> Unit)? = null) {
        if (closing) return
        closing = true
        val done: () -> Unit = {
            onClosed(this)
            then?.invoke()
        }
        if (!animated || Motion.off(context)) {
            card.animate().cancel()
            done()
        } else {
            animateTo(0f, Motion.MENU_CLOSE, Motion.decelerate, done)
        }
    }

    private fun animateTo(target: Float, duration: Long, interp: android.animation.TimeInterpolator, end: (() -> Unit)?) {
        if (Motion.off(context)) {
            setProgress(target)
            end?.invoke()
            return
        }
        val from = progress
        card.animate().cancel()
        val anim = android.animation.ValueAnimator.ofFloat(from, target)
        anim.duration = duration
        anim.interpolator = interp
        anim.addUpdateListener { setProgress(it.animatedValue as Float) }
        anim.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                end?.invoke()
            }
        })
        anim.start()
    }

    private fun setProgress(p: Float) {
        progress = p
        val s = 0.6f + 0.4f * p
        card.scaleX = s
        card.scaleY = s
        card.alpha = p.coerceIn(0f, 1f)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        dim.alpha = (dimAlpha * progress.coerceIn(0f, 1f)).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dim)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        // Touches that miss the card close the menu.
        if (e.actionMasked == MotionEvent.ACTION_DOWN && !closing) close(true)
        return true
    }

    /** Row titles, for logs and checks. */
    fun titles(): List<String> = (0 until rows.childCount).map { (rows.getChildAt(it) as TextView).text.toString() }
}
