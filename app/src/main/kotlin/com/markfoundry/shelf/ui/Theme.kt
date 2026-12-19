package com.markfoundry.shelf.ui

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.util.TypedValue
import kotlin.math.roundToInt

/**
 * Colours and sizes for one configuration (light or dark, one font scale). Rebuilt on every config change.
 * [wallDark]: the wallpaper is light enough for dark home labels and dark status bar icons (see WallpaperTone).
 */
class Theme(context: Context, val wallDark: Boolean = false) {
    val res = context.resources
    val night = Insets.isNight(res.configuration)
    val dp = res.displayMetrics.density
    val screenW = res.displayMetrics.widthPixels
    val screenH = res.displayMetrics.heightPixels

    fun dp(v: Float) = v * dp
    fun dpi(v: Float) = (v * dp).roundToInt()
    fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, res.displayMetrics)

    // ---- colours (ARGB) ----
    /** Library background over the wallpaper. Stronger than the plan's 30/35% so text stays readable on any wallpaper. */
    val scrim = when {
        // Dark mode over a light wallpaper: a little more black, so white text keeps its contrast.
        night && wallDark -> 0xBF000000.toInt()
        night -> 0xA6000000.toInt()
        else -> 0xB8F2F2F7.toInt()
    }
    val plate = if (night) 0x1FFFFFFF else 0x8CFFFFFF.toInt()
    val plateStroke = if (night) 0x14FFFFFF else 0x0D000000
    val text = if (night) 0xF2FFFFFF.toInt() else 0xE6000000.toInt()
    val textSecondary = if (night) 0x99EBEBF5.toInt() else 0x993C3C43.toInt()
    val pill = if (night) 0x29767680 else 0x1F767680
    val iconPlaceholder = if (night) 0x29FFFFFF else 0x1A000000
    val accent = if (night) 0xFF0A84FF.toInt() else 0xFF007AFF.toInt()
    /** Behind the A to Z list and the category panel. */
    val overlay = if (night) 0xD9000000.toInt() else 0xEBF2F2F7.toInt()
    /** Behind the category panel. No blur, so it has to hide most of the Library. */
    val dim = if (night) 0xD1000000.toInt() else 0xDEF2F2F7.toInt()
    val panel = if (night) 0xFF2C2C2E.toInt() else 0xFFE3E3E8.toInt()
    val separator = if (night) 0x33545458 else 0x333C3C43

    // ---- home (over the bare wallpaper) ----
    /** The dock pill. No blur, so a light frosting that reads on dark and light wallpapers. */
    val dockFill = if (night) 0x33FFFFFF else 0x4DFFFFFF
    val dockStroke = if (night) 0x1AFFFFFF else 0x33FFFFFF
    val menuFill = if (night) 0xF52C2C2E.toInt() else 0xF7F9F9FB.toInt()
    val menuDim = if (night) 0x59000000 else 0x33000000
    val destructive = if (night) 0xFFFF453A.toInt() else 0xFFFF3B30.toInt()
    val disabledText = if (night) 0x4DEBEBF5 else 0x4D3C3C43

    /** Home labels: white with a soft shadow, or near black with a light halo on a light wallpaper. */
    fun homeLabelPaint() =
        if (wallDark) textPaint(12f, regular, 0xFF1C1C1E.toInt()).apply { setShadowLayer(dp(2.5f), 0f, 0f, 0x99FFFFFF.toInt()) }
        else textPaint(12f, regular, 0xFFFFFFFF.toInt()).apply { setShadowLayer(dp(3f), 0f, dp(0.6f), 0xCC000000.toInt()) }

    /** Page dots over the wallpaper. */
    val homeDot = if (wallDark) 0xFF1C1C1E.toInt() else 0xFFFFFFFF.toInt()

    /**
     * Top of home when the wallpaper is not light enough for dark icons: a soft dark band behind the white status
     * bar icons, so they read over a light area at the top of a mostly dark wallpaper.
     */
    val topScrim = if (wallDark) 0 else 0x47000000

    // ---- type ----
    val medium: Typeface = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 500, false)
    val semibold: Typeface = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 600, false)
    val bold: Typeface = Typeface.create(Typeface.create("sans-serif", Typeface.NORMAL), 700, false)
    val regular: Typeface = Typeface.create("sans-serif", Typeface.NORMAL)

    fun textPaint(sizeSp: Float, face: Typeface, color: Int) = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = sp(sizeSp)
        typeface = face
        this.color = color
    }

    /** Size of every rendered icon bitmap: the larger of 60 dp and the tile's big icon, so nothing is upscaled. */
    fun iconBitmapPx(m: LibraryMetrics) = maxOf(dpi(60f), m.big.roundToInt())
}

/**
 * Library grid geometry, from the page width. Proportions follow the iOS App Library: two square tiles per row
 * (about 40% of the width each), 2x2 icon slots inside, the title under the tile.
 */
class LibraryMetrics(width: Int, t: Theme) {
    val side = (width * 0.068f).roundToInt().toFloat()
    val tile = ((width - 2 * side - width * 0.056f) / 2f).roundToInt().toFloat()
    val gapX = width - 2 * side - 2 * tile
    val corner = tile * 0.15f
    val pad = tile * 0.088f
    val inner = tile * 0.072f
    val big = (tile - 2 * pad - inner) / 2f
    val miniGap = big * 0.12f
    val mini = (big - miniGap) / 2f

    val titlePaint = t.textPaint(13f, t.medium, t.text)
    val titleGap = t.dp(7f)
    val titleH = run { val fm = titlePaint.fontMetrics; fm.descent - fm.ascent }
    /** Height of one tile view: plate, gap, one title line. */
    val cellH = tile + titleGap + titleH
    val rowGap = t.dp(16f)

    val pillH = t.dp(44f)
    val pillTop = t.dp(10f)
    val gridTop = t.dp(18f)
}
