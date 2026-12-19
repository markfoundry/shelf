package com.markfoundry.shelf.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.util.Log
import android.view.MotionEvent
import android.widget.FrameLayout

/**
 * The root of every Shelf screen. A bug while measuring, laying out, drawing or touching the views below (for
 * example on data the view code did not expect) is caught here instead of crashing the app: [onFault] gets it and
 * the host shows its last good snapshot. [onDrawn] runs after each frame drawn without a fault.
 */
@SuppressLint("ViewConstructor")
open class GuardLayout(
    context: Context,
    private val onDrawn: () -> Unit = {},
    private val onFault: (Throwable) -> Unit,
) : FrameLayout(context) {
    private var faulted = false

    private fun fault(where: String, e: Throwable) {
        Log.e("Shelf", "GuardLayout.$where: view fault", e)
        faulted = true
        try {
            onFault(e)
        } catch (e2: RuntimeException) {
            Log.e("Shelf", "GuardLayout.$where: fault handler failed", e2)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        try {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        } catch (e: RuntimeException) {
            fault("onMeasure", e)
            setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec))
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        try {
            super.onLayout(changed, left, top, right, bottom)
        } catch (e: RuntimeException) {
            fault("onLayout", e)
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        val save = canvas.save()
        faulted = false
        try {
            super.dispatchDraw(canvas)
        } catch (e: RuntimeException) {
            fault("dispatchDraw", e)
        } finally {
            canvas.restoreToCount(save)
        }
        if (!faulted) onDrawn()
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean = try {
        super.dispatchTouchEvent(e)
    } catch (ex: RuntimeException) {
        fault("dispatchTouchEvent", ex)
        true
    }
}
