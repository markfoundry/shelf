package com.markfoundry.shelf.ui

import com.markfoundry.shelf.group.Category
import com.markfoundry.shelf.model.AppEntry

/**
 * The "Change category" rows, the same on every surface (Library menus and the assignment screen): a header with
 * the app and how it is placed now, the 12 categories with the current one checked, and "Reset to automatic" when
 * the owner chose one. [pick] gets the new category, or null for automatic.
 */
object CategoryPicker {
    fun items(app: AppEntry, pick: (Category?) -> Unit): List<PopupMenuView.Item> {
        val items = ArrayList<PopupMenuView.Item>()
        items += PopupMenuView.Item(header(app), header = true)
        for (c in Category.entries) if (c != Category.OTHER) items += PopupMenuView.Item(c.title, current = c == app.category) { pick(c) }
        if (isOverride(app)) items += PopupMenuView.Item("Reset to automatic") { pick(null) }
        return items
    }

    fun isOverride(app: AppEntry) = app.reason == "override" || app.reason.startsWith("override:")

    /** "WhatsApp" then "Now in Social, your choice" or "Now in Other, automatic". Reasons are on the Categories screen. */
    fun header(app: AppEntry): String {
        val how = if (isOverride(app)) "your choice" else "automatic"
        return "${app.label}\nNow in ${app.category.title}, $how"
    }
}
