package com.markfoundry.shelf.data

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.UserHandle
import android.util.Log

/** Renders one app icon into a square ARGB bitmap with Shelf's single rounded-square shape. Any thread. */
object IconLoader {
    /** Corner radius as a share of the side (iOS-like). */
    const val CORNER = 0.225f
    private const val LEGACY_SCALE = 0.82f
    private const val PLATE_LIGHT = 0xFFF2F2F7.toInt()
    private const val PLATE_DARK = 0xFF2C2C2E.toInt()

    fun render(context: Context, info: LauncherActivityInfo, size: Int, night: Boolean, user: UserHandle, isWork: Boolean, paused: Boolean): Bitmap {
        val d = try {
            info.getIcon(context.resources.displayMetrics.densityDpi)
        } catch (e: RuntimeException) {
            Log.w("Shelf", "IconLoader.render: getIcon failed for ${info.componentName.packageName}", e)
            null
        } ?: context.packageManager.defaultActivityIcon
        var out = shape(fill(d, size, night), size)
        if (isWork) out = badge(context, out, user)
        if (paused) out = greyed(out)
        out.setHasMipMap(true)
        out.prepareToDraw()
        return out
    }

    /** The unmasked square content: adaptive layers scaled so the 72/108 safe zone fills it, or a legacy icon. */
    private fun fill(d: Drawable, size: Int, night: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        if (d is AdaptiveIconDrawable) {
            // Not d.draw(): that applies the device mask (a circle on Pixel). Draw the layers ourselves, 25% bleed per side.
            val e = size / 4
            for (layer in listOf(d.background, d.foreground)) {
                layer ?: continue
                layer.setBounds(-e, -e, size + e, size + e)
                layer.draw(c)
            }
            return bmp
        }
        d.setBounds(0, 0, size, size)
        d.draw(c)
        if (opaqueCorners(bmp)) return bmp
        // A shaped legacy icon: put it on a plate at 82%.
        bmp.eraseColor(if (night) PLATE_DARK else PLATE_LIGHT)
        val inset = ((1 - LEGACY_SCALE) * size / 2).toInt()
        d.setBounds(inset, inset, size - inset, size - inset)
        d.draw(c)
        return bmp
    }

    private fun opaqueCorners(b: Bitmap): Boolean {
        val m = b.width - 2
        return listOf(1 to 1, m to 1, 1 to m, m to m).all { (x, y) -> Color.alpha(b.getPixel(x, y)) >= 250 }
    }

    /** Masks with an anti-aliased rounded square (clipPath would leave jagged edges on a software canvas). */
    private fun shape(src: Bitmap, size: Int): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { shader = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
        Canvas(out).drawPath(roundedSquare(size.toFloat()), p)
        src.recycle()
        return out
    }

    fun roundedSquare(size: Float, left: Float = 0f, top: Float = 0f): Path = Path().apply {
        val r = size * CORNER
        addRoundRect(RectF(left, top, left + size, top + size), r, r, Path.Direction.CW)
    }

    /** The system work badge, drawn by PackageManager onto the finished icon. */
    private fun badge(context: Context, src: Bitmap, user: UserHandle): Bitmap = try {
        val badged = context.packageManager.getUserBadgedIcon(BitmapDrawable(context.resources, src), user)
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        badged.setBounds(0, 0, src.width, src.height)
        badged.draw(Canvas(out))
        out
    } catch (e: RuntimeException) {
        Log.w("Shelf", "IconLoader.badge: failed", e)
        src
    }

    private fun greyed(src: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            alpha = (255 * 0.6f).toInt()
        }
        Canvas(out).drawBitmap(src, 0f, 0f, p)
        return out
    }
}
