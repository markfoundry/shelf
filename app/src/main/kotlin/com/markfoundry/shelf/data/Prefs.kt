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
        const val ORDER = "category_order"
        const val ORDER_AT = "category_order_at"
    }
}
