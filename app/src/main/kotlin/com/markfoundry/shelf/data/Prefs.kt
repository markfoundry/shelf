package com.markfoundry.shelf.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.markfoundry.shelf.group.Category

/** Settings and small caches in SharedPreferences ("shelf"). Values are read from memory after the first load. */
class Prefs(context: Context) {
    private val sp: SharedPreferences? = try {
        context.applicationContext.getSharedPreferences("shelf", Context.MODE_PRIVATE)
    } catch (e: RuntimeException) {
        Log.w("Shelf", "Prefs.init: failed", e)
        null
    }

    /** Swipe up on a home page opens the App Library. Default on. */
    var swipeUpLibrary: Boolean
        get() = sp?.getBoolean(SWIPE_UP, true) ?: true
        set(v) {
            sp?.edit()?.putBoolean(SWIPE_UP, v)?.apply()
        }

    /** Smallest folder: personal category tiles with fewer apps fold into Other. 1 to 5, default 2 (1 = off). */
    var minFolder: Int
        get() = (sp?.getInt(MIN_FOLDER, 2) ?: 2).coerceIn(1, 5)
        set(v) {
            sp?.edit()?.putInt(MIN_FOLDER, v.coerceIn(1, 5))?.apply()
        }

    /** New apps go to the Library only (false, default) or also to the end of the last home page (true). */
    var newAppsHome: Boolean
        get() = sp?.getBoolean(NEW_APPS_HOME, false) ?: false
        set(v) {
            sp?.edit()?.putBoolean(NEW_APPS_HOME, v)?.apply()
        }

    /** Category tiles ordered by use (default) or in the fixed order. */
    var orderByUse: Boolean
        get() = sp?.getBoolean(ORDER_BY_USE, true) ?: true
        set(v) {
            sp?.edit()?.putBoolean(ORDER_BY_USE, v)?.apply()
        }

    /** Finance apps shown inside one "Productivity & Finance" tile. Default off. */
    var mergeFinance: Boolean
        get() = sp?.getBoolean(MERGE_FINANCE, false) ?: false
        set(v) {
            sp?.edit()?.putBoolean(MERGE_FINANCE, v)?.apply()
        }

    /** Blur the wallpaper behind the standalone App Library (when the phone allows it). Default off. */
    var blurLibrary: Boolean
        get() = sp?.getBoolean(BLUR, false) ?: false
        set(v) {
            sp?.edit()?.putBoolean(BLUR, v)?.apply()
        }

    /** The cached "by use" category order and when it was computed (0 when absent). */
    fun categoryOrder(): Pair<List<Category>, Long> {
        val ids = sp?.getString(ORDER, null) ?: return emptyList<Category>() to 0L
        val at = sp.getLong(ORDER_AT, 0L)
        val order = ids.split(',').mapNotNull { Category.fromId(it.trim()) }.distinct()
        return if (order.isEmpty()) emptyList<Category>() to 0L else order to at
    }

    fun saveCategoryOrder(order: List<Category>, at: Long) {
        sp?.edit()?.putString(ORDER, order.joinToString(",") { it.id })?.putLong(ORDER_AT, at)?.apply()
    }

    private companion object {
        const val SWIPE_UP = "swipe_up_library"
        const val MIN_FOLDER = "min_folder"
        const val NEW_APPS_HOME = "new_apps_home"
        const val ORDER_BY_USE = "order_by_use"
        const val MERGE_FINANCE = "merge_finance"
        const val BLUR = "blur_library"
        const val ORDER = "category_order"
        const val ORDER_AT = "category_order_at"
    }
}
