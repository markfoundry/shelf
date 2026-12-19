package com.markfoundry.shelf.ui.library

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.text.TextUtils
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.markfoundry.shelf.data.IconCache
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import com.markfoundry.shelf.model.Tile
import com.markfoundry.shelf.ui.FaultInjector
import com.markfoundry.shelf.ui.IconPainter
import com.markfoundry.shelf.ui.LibraryMetrics
import com.markfoundry.shelf.ui.Theme
import kotlin.math.abs

/**
 * One Library tile, drawn by hand: a rounded plate with a 2x2 slot grid (3 or 4 big icons, and a mini cluster of
 * the next 4 apps in slot 4), the title under the plate. Hit testing is done here too.
 */
@SuppressLint("ViewConstructor")
class CategoryTileView(
    context: Context,
    private val theme: Theme,
    private val m: LibraryMetrics,
    icons: IconCache,
    private val host: Host,
) : View(context), IconHolder {
    interface Host {
        /** A big icon was tapped. [rect] is the icon in this view's pixels. */
        fun onLaunch(app: AppEntry, view: View, rect: Rect)
        /** The mini cluster, the plate or the title was tapped. */
        fun onOpenTile(tile: Tile, view: View)
        /** A big icon was long-pressed. */
        fun onLongPressApp(app: AppEntry, view: View, rect: Rect)
    }

    var tile: Tile? = null
        set(value) {
            // An unchanged tile (most publishes) is not redrawn.
            if (field == value) return
            field = value
            contentDescription = value?.let { describe(it) }
            title = null
            invalidate()
        }

    private val painter = IconPainter(icons, theme, this)
    private val platePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.plate }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = theme.dp(0.75f)
        color = theme.plateStroke
    }
    private val pressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (theme.night) 0x1FFFFFFF else 0x14000000 }
    private val titlePaint = android.text.TextPaint(m.titlePaint)
    private val plateRect = RectF()
    private val slot = RectF()
    private val tmp = RectF()
    private var title: CharSequence? = null
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private sealed interface Hit {
        data class Big(val index: Int) : Hit
        data object Cluster : Hit
        data object Plate : Hit
    }

    private var pressed: Hit? = null
    private var downX = 0f
    private var downY = 0f
    private var longFired = false
    private val longPress = Runnable {
        val h = pressed as? Hit.Big ?: return@Runnable
        val app = tile?.big?.getOrNull(h.index) ?: return@Runnable
        longFired = true
        clearPress()
        parent?.requestDisallowInterceptTouchEvent(true)
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        slotRect(h.index, tmp)
        host.onLongPressApp(app, this, Rect(tmp.left.toInt(), tmp.top.toInt(), tmp.right.toInt(), tmp.bottom.toInt()))
    }

    init {
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        // A key event (Back) leaves touch mode; no grey focus box on the tile then.
        defaultFocusHighlightEnabled = false
    }

    override fun shows(key: AppKey?): Boolean {
        val t = tile ?: return false
        return key == null || t.big.any { it.key == key } || t.cluster.any { it.key == key }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(m.tile.toInt(), kotlin.math.ceil(m.cellH).toInt())
    }

    private fun slotRect(i: Int, out: RectF): RectF {
        val col = i % 2
        val row = i / 2
        val l = m.pad + col * (m.big + m.inner)
        val t = m.pad + row * (m.big + m.inner)
        out.set(l, t, l + m.big, t + m.big)
        return out
    }

    override fun onDraw(c: Canvas) {
        val t = tile ?: return
        FaultInjector.check()
        plateRect.set(0f, 0f, m.tile, m.tile)
        c.drawRoundRect(plateRect, m.corner, m.corner, platePaint)
        c.drawRoundRect(plateRect, m.corner, m.corner, strokePaint)
        if (pressed == Hit.Plate) c.drawRoundRect(plateRect, m.corner, m.corner, pressPaint)

        val big = t.big
        for (i in big.indices) {
            slotRect(i, slot)
            if (pressed == Hit.Big(i)) scale(slot, 0.9f)
            painter.draw(c, big[i], slot)
        }
        val cluster = t.cluster
        if (cluster.isNotEmpty()) {
            slotRect(3, slot)
            if (pressed == Hit.Cluster) scale(slot, 0.92f)
            val s = slot.width() / m.big
            val mini = m.mini * s
            val gap = m.miniGap * s
            for (j in cluster.indices) {
                val l = slot.left + (j % 2) * (mini + gap)
                val top = slot.top + (j / 2) * (mini + gap)
                tmp.set(l, top, l + mini, top + mini)
                painter.draw(c, cluster[j], tmp)
            }
        }

        val label = title ?: fitTitle(t.title).also { title = it }
        val w = titlePaint.measureText(label, 0, label.length)
        val baseline = m.tile + m.titleGap - m.titlePaint.fontMetrics.ascent
        c.drawText(label, 0, label.length, (m.tile - w) / 2f, baseline, titlePaint)
    }

    /** A long title first shrinks to 85% of the size, then ellipsizes. */
    private fun fitTitle(text: String): CharSequence {
        val avail = m.tile - theme.dp(4f)
        titlePaint.set(m.titlePaint)
        val w = titlePaint.measureText(text)
        if (w > avail) titlePaint.textSize = m.titlePaint.textSize * maxOf(0.85f, avail / w)
        return TextUtils.ellipsize(text, titlePaint, avail, TextUtils.TruncateAt.END)
    }

    private fun scale(r: RectF, f: Float) {
        val dx = r.width() * (1 - f) / 2
        val dy = r.height() * (1 - f) / 2
        r.inset(dx, dy)
    }

    private fun hitTest(x: Float, y: Float): Hit? {
        val t = tile ?: return null
        if (x < 0 || x > m.tile || y < 0 || y > height) return null
        if (y <= m.tile) {
            for (i in t.big.indices) if (slotRect(i, tmp).contains(x, y)) return Hit.Big(i)
            if (t.cluster.isNotEmpty() && slotRect(3, tmp).contains(x, y)) return Hit.Cluster
        }
        return if (t.expandable) Hit.Plate else null
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressed = hitTest(e.x, e.y) ?: return false
                downX = e.x
                downY = e.y
                longFired = false
                if (pressed is Hit.Big) postDelayed(longPress, ViewConfiguration.getLongPressTimeout().toLong())
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> if (pressed != null && (abs(e.x - downX) > slop || abs(e.y - downY) > slop)) {
                removeCallbacks(longPress)
                clearPress()
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPress)
                val p = pressed
                clearPress()
                if (p != null && !longFired && hitTest(e.x, e.y) == p) perform(p)
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPress)
                clearPress()
            }
        }
        return true
    }

    private fun clearPress() {
        if (pressed != null) {
            pressed = null
            invalidate()
        }
    }

    private fun perform(h: Hit) {
        val t = tile ?: return
        when (h) {
            is Hit.Big -> {
                val app = t.big.getOrNull(h.index) ?: return
                slotRect(h.index, tmp)
                host.onLaunch(app, this, Rect(tmp.left.toInt(), tmp.top.toInt(), tmp.right.toInt(), tmp.bottom.toInt()))
            }
            Hit.Cluster, Hit.Plate -> {
                performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                host.onOpenTile(t, this)
            }
        }
    }

    /** TalkBack and uiautomator: a tap opens the tile (Suggestions has no panel). */
    override fun performClick(): Boolean {
        super.performClick()
        tile?.takeIf { it.expandable }?.let { host.onOpenTile(it, this) }
        return true
    }

    private fun describe(t: Tile): String {
        val names = t.apps.take(4).joinToString(", ") { it.label }
        val more = t.apps.size - 4
        return if (more > 0) "${t.title}: $names and $more more" else "${t.title}: $names"
    }
}
