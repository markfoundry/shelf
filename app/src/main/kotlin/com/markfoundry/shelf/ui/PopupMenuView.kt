package com.markfoundry.shelf.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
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
 * The long-pressed icon ([lift]) is drawn again above the dim, slightly larger, so it stays bright.
 */
@SuppressLint("ViewConstructor")
class PopupMenuView(
    context: Context,
    private val theme: Theme,
    /** The long-pressed icon in screen pixels. */
    private val anchor: Rect,
    items: List<Item>,
    private val bars: Bars,
    private val lift: Lift?,
    private val onClosed: (PopupMenuView) -> Unit,
) : ViewGroup(context) {
    data class Item(
        val title: String,
        val enabled: Boolean = true,
        val destructive: Boolean = false,
        /** Drawn in the accent colour and bold with a check mark, e.g. the current category. */
        val current: Boolean = false,
        /** A small grey line on top that names what the menu is for. Not tappable. */
        val header: Boolean = false,
        val action: () -> Unit = {},
    )

    /** The long-pressed icon: its bitmap and where it is on screen. */
    class Lift(val bitmap: Bitmap, val rect: Rect)

    var closing = false
        private set
    private var progress = 0f
    private val dim = Paint().apply { color = theme.menuDim }
    private val dimAlpha = dim.alpha
    private val liftPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val liftRect = RectF()
    private var liftHidden = false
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

    private fun row(item: Item): TextView = if (item.header) headerRow(item) else TextView(context).apply {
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
        if (item.current) {
            setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, CheckMark(theme), null)
            compoundDrawablePadding = theme.dpi(8f)
        }
        if (item.enabled) {
            isClickable = true
            val tv = TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
            if (tv.resourceId != 0) foreground = context.getDrawable(tv.resourceId)
            setOnClickListener { close(true) { item.action() } }
        }
    }

    private fun headerRow(item: Item) = TextView(context).apply {
        // First line (the app) in the main text colour, the rest in grey.
        val nl = item.title.indexOf('\n')
        text = if (nl < 0) item.title else android.text.SpannableString(item.title).apply {
            setSpan(android.text.style.ForegroundColorSpan(theme.text), 0, nl, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, nl, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        typeface = theme.regular
        setTextColor(theme.textSecondary)
        maxLines = 2
        ellipsize = TextUtils.TruncateAt.END
        setPadding(theme.dpi(16f), theme.dpi(10f), theme.dpi(16f), theme.dpi(8f))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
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
        // Clamped bounds: a narrow window (pop-up view, split screen) must not throw inside layout.
        val lo = margin + bars.left
        val left = (if (a.centerX() < width / 2) a.left else a.right - w).coerceIn(lo, max(lo, width - w - margin - bars.right))
        card.layout(left, top, left + w, top + h)
        // A tall menu (the category picker) may have to cover the icon: then it is not lifted at all.
        liftHidden = lift != null && Rect.intersects(Rect(left, top, left + w, top + h), a)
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
        val p = progress.coerceIn(0f, 1f)
        dim.alpha = (dimAlpha * p).toInt()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), dim)
        val l = lift ?: return
        if (liftHidden) return
        // Above the dim and under the card: the icon the menu belongs to stays bright, lifted by 6%.
        val loc = IntArray(2).also { getLocationOnScreen(it) }
        liftRect.set(l.rect)
        liftRect.offset(-loc[0].toFloat(), -loc[1].toFloat())
        val grow = liftRect.width() * LIFT_GROW * progress / 2f
        liftRect.inset(-grow, -grow)
        canvas.drawBitmap(l.bitmap, null, liftRect, liftPaint)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        // Touches that miss the card close the menu.
        if (e.actionMasked == MotionEvent.ACTION_DOWN && !closing) close(true)
        return true
    }

    /** Row titles, for logs and checks. */
    fun titles(): List<String> = (0 until rows.childCount).map { (rows.getChildAt(it) as TextView).text.toString() }

    private companion object {
        const val LIFT_GROW = 0.06f
    }
}

/** A small check mark in the accent colour, at the end of the current row. */
private class CheckMark(theme: Theme) : android.graphics.drawable.Drawable() {
    private val size = theme.dpi(16f)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = theme.dp(2f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = theme.accent
    }
    private val path = android.graphics.Path()

    override fun getIntrinsicWidth() = size
    override fun getIntrinsicHeight() = size

    override fun draw(c: Canvas) {
        val b = bounds
        val s = b.width().toFloat()
        path.reset()
        path.moveTo(b.left + s * 0.15f, b.top + s * 0.52f)
        path.lineTo(b.left + s * 0.4f, b.top + s * 0.76f)
        path.lineTo(b.left + s * 0.86f, b.top + s * 0.26f)
        c.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
        paint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
}
