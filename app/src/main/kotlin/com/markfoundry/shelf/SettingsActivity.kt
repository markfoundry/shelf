package com.markfoundry.shelf

import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.markfoundry.shelf.data.AppRepository
import com.markfoundry.shelf.data.UsageSource
import com.markfoundry.shelf.group.Category
import com.markfoundry.shelf.group.Layer
import com.markfoundry.shelf.model.Snapshot
import com.markfoundry.shelf.ui.Insets

/**
 * Shelf Settings. The App Library settings first, then the category screens, then the optional home screen
 * (Shelf works without being the default home), then About with the grouping counts.
 */
class SettingsActivity : Activity() {
    private class Row(val view: View, val title: TextView, val subtitle: TextView, val toggle: Switch?)

    private lateinit var list: LinearLayout
    private lateinit var usageRow: Row
    private lateinit var orderRow: Row
    private lateinit var financeRow: Row
    private lateinit var folderRow: Row
    private lateinit var blurRow: Row
    private lateinit var otherRow: Row
    private lateinit var allRow: Row
    private lateinit var homeRow: Row
    private lateinit var swipeRow: Row
    private lateinit var newAppsRow: Row
    private lateinit var aboutRow: Row
    private val shelf get() = ShelfApp.of(this)
    private val prefs get() = shelf.repository.prefs
    private val dp get() = resources.displayMetrics.density
    private val listener = AppRepository.Listener { updateCounts(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        // Content scrolls under nothing: the scroll view itself stops below the status bar.
        val scroll = ScrollView(this).apply {
            clipToPadding = true
            addView(list)
        }
        Insets.listen(scroll) { b ->
            scroll.setPadding(0, b.top, 0, 0)
            list.setPadding(b.left, 0, b.right, b.bottom + px(16f))
        }

        list.addView(TextView(this).apply {
            text = "Shelf Settings"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.DEFAULT_BOLD
            color(android.R.attr.textColorPrimary)?.let { setTextColor(it) }
            setPadding(px(20f), px(24f), px(20f), px(8f))
        })

        section("App Library")
        usageRow = row("Usage access", "") { UsageSource.openSettings(this) }
        orderRow = row("Category order", "") { pickOrder() }
        financeRow = row("Combine Finance with Productivity", "Finance apps share one \"Productivity & Finance\" folder.", toggle = true) {
            shelf.repository.setMergeFinance(!prefs.mergeFinance)
            later()
        }
        folderRow = row("Smallest folder", "") { pickMinFolder() }
        blurRow = row("Blur the wallpaper", "Behind the App Library, when the phone allows it (not in battery saver). Uses a little more battery.", toggle = true) {
            prefs.blurLibrary = !prefs.blurLibrary
            updateRows()
        }

        section("Categories")
        otherRow = row("Uncategorised apps", "") { openAssign(AssignActivity.TAB_OTHER) }
        allRow = row("All apps and categories", "Every app with its category and the reason. Export lists to improve the grouping.") {
            openAssign(AssignActivity.TAB_ALL)
        }

        section("Home screen (optional)")
        homeRow = row("Default home app", "") { requestHome() }
        swipeRow = row("Swipe up opens App Library", "On Shelf's home screen.", toggle = true) {
            prefs.swipeUpLibrary = !prefs.swipeUpLibrary
            updateRows()
        }
        newAppsRow = row("New apps go to", "") { pickNewApps() }
        row("Add all apps to Home", "Every personal app not on Shelf's home screen yet goes to the end, A to Z.") {
            confirm("Add all apps to Home?", "Work apps stay in the Work folder of the App Library.", "Add") { shelf.repository.addAllToHome() }
        }
        row("Reset home layout", "Shelf's home screen goes back to the first-run dock and page.") {
            confirm("Reset home layout?", "The dock and page 1 are set up again. The App Library does not change.", "Reset") { shelf.repository.resetHome() }
        }

        section("About")
        aboutRow = row("Shelf ${versionName()}", "") {}
        setContentView(scroll)
        Insets.applyBarAppearance(this, lightBackground = !Insets.isNight(resources.configuration))
    }

    override fun onStart() {
        super.onStart()
        shelf.repository.addListener(listener)
        updateCounts(shelf.repository.snapshot)
    }

    override fun onStop() {
        super.onStop()
        shelf.repository.removeListener(listener)
    }

    override fun onResume() {
        super.onResume()
        updateRows()
    }

    private fun px(v: Float) = (v * dp).toInt()

    private fun secondary(): ColorStateList? = color(android.R.attr.textColorSecondary)

    /** A text colour of the system theme (light or dark). */
    private fun color(attr: Int): ColorStateList? {
        val tv = TypedValue()
        if (!theme.resolveAttribute(attr, tv, true) || tv.resourceId == 0) return null
        return try {
            getColorStateList(tv.resourceId)
        } catch (e: RuntimeException) {
            null
        }
    }

    private fun section(title: String) {
        list.addView(TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            secondary()?.let { setTextColor(it) }
            setPadding(px(20f), px(22f), px(20f), px(6f))
            isFocusable = false
        })
    }

    private fun row(title: String, subtitle: String, toggle: Boolean = false, onClick: () -> Unit): Row {
        val t = TextView(this).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            color(android.R.attr.textColorPrimary)?.let { setTextColor(it) }
        }
        val s = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            secondary()?.let { setTextColor(it) }
            setPadding(0, px(2f), 0, 0)
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(t)
            addView(s)
        }
        val sw = if (toggle) Switch(this).apply {
            // The row handles the tap; the switch only shows the state.
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        } else null
        val v = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = px(56f)
            setPadding(px(20f), px(12f), px(16f), px(12f))
            isClickable = true
            isFocusable = true
            val tv = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
            setBackgroundResource(tv.resourceId)
            addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (sw != null) addView(sw, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = px(12f) })
            setOnClickListener { onClick() }
        }
        list.addView(v)
        val r = Row(v, t, s, sw)
        setSubtitle(r, subtitle)
        return r
    }

    private fun setSubtitle(r: Row, text: String) {
        r.subtitle.text = text
        r.subtitle.visibility = if (text.isEmpty()) View.GONE else View.VISIBLE
        r.view.contentDescription = if (text.isEmpty()) r.title.text else "${r.title.text}. $text"
    }

    private fun setToggle(r: Row, on: Boolean) {
        r.toggle?.isChecked = on
        r.view.stateDescription = if (on) "On" else "Off"
    }

    /** The model thread applies a change and then publishes; read the new state a moment later. */
    private fun later() = list.postDelayed({ updateRows() }, 150)

    private fun updateRows() {
        val usage = UsageSource(this).hasAccess()
        setSubtitle(
            usageRow,
            if (usage) "On: Suggestions use how often you open apps. Tap to change."
            else "Off: Suggestions use launches from Shelf only. Tap to turn on.",
        )
        setSubtitle(orderRow, if (prefs.orderByUse) "By use: the folders you use most come first (sorted once a day)." else "Fixed: always the same order.")
        setToggle(financeRow, prefs.mergeFinance)
        setSubtitle(folderRow, folderText(prefs.minFolder))
        setToggle(blurRow, prefs.blurLibrary)
        setSubtitle(
            homeRow,
            if (isDefaultHome()) "Shelf is the default home. To go back: Settings > Apps > Choose default apps > Home app."
            else "Optional. The App Library works without it. Tap to choose a home app.",
        )
        setToggle(swipeRow, prefs.swipeUpLibrary)
        setSubtitle(newAppsRow, if (prefs.newAppsHome) "App Library and the end of Shelf's home screen." else "App Library only.")
    }

    /** Counts from the latest snapshot: Other, and About (table version, apps per grouping layer). */
    private fun updateCounts(s: Snapshot) {
        val other = s.apps.count { it.category == Category.OTHER }
        setSubtitle(otherRow, if (s.version == 0) "Loading" else if (other == 0) "Every app has a category." else "$other ${if (other == 1) "app is" else "apps are"} in Other. Pick a category for them.")
        if (s.version == 0) {
            setSubtitle(aboutRow, "Loading")
            return
        }
        val work = s.apps.count { it.isWork }
        val layers = Snapshot.layerCounts(s.apps).joinToString(", ") { (l, n) -> "${layerName(l)} $n" }
        setSubtitle(
            aboutRow,
            "Grouping table v${s.tableVersion}\n${s.apps.size} apps (${s.apps.size - work} personal, $work work)\nPlaced by: $layers",
        )
    }

    private fun layerName(l: Layer) = when (l) {
        Layer.OVERRIDE -> "your choice"
        Layer.TABLE -> "table"
        Layer.PREFIX -> "prefix"
        Layer.PLATFORM -> "app category"
        Layer.SIGNAL -> "app abilities"
        Layer.KEYWORD -> "keywords"
        Layer.SYSTEM -> "system app"
        Layer.OTHER -> "none (Other)"
    }

    private fun folderText(n: Int) =
        if (n <= 1) "1 app: every folder is shown." else "$n apps. Folders with fewer apps move into Other."

    private fun openAssign(tab: Int) {
        try {
            startActivity(Intent(this, AssignActivity::class.java).putExtra(AssignActivity.EXTRA_TAB, tab))
        } catch (e: RuntimeException) {
            Log.w("Shelf", "SettingsActivity.openAssign: failed", e)
        }
    }

    private fun choose(title: String, choices: Array<String>, current: Int, pick: (Int) -> Unit) {
        try {
            AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(choices, current) { d, which ->
                    pick(which)
                    later()
                    d.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        } catch (e: RuntimeException) {
            Log.w("Shelf", "SettingsActivity.choose: failed", e)
        }
    }

    private fun confirm(title: String, message: String, action: String, ok: () -> Unit) {
        try {
            AlertDialog.Builder(this)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(action) { _, _ -> ok() }
                .setNegativeButton("Cancel", null)
                .show()
        } catch (e: RuntimeException) {
            Log.w("Shelf", "SettingsActivity.confirm: failed", e)
        }
    }

    private fun pickMinFolder() = choose(
        "Smallest folder", (1..5).map { if (it == 1) "1 app (show every folder)" else "$it apps" }.toTypedArray(), prefs.minFolder - 1,
    ) { shelf.repository.setMinFolder(it + 1) }

    private fun pickOrder() = choose("Category order", arrayOf("By use", "Fixed"), if (prefs.orderByUse) 0 else 1) {
        shelf.repository.setOrderByUse(it == 0)
    }

    private fun pickNewApps() = choose("New apps go to", arrayOf("App Library only", "Home and App Library"), if (prefs.newAppsHome) 1 else 0) {
        prefs.newAppsHome = it == 1
    }

    private fun roleManager(): RoleManager? = try {
        getSystemService(RoleManager::class.java)
    } catch (e: RuntimeException) {
        null
    }

    private fun isDefaultHome(): Boolean = try {
        roleManager()?.isRoleHeld(RoleManager.ROLE_HOME) == true
    } catch (e: RuntimeException) {
        false
    }

    /** Shelf as home: the role dialog. When Shelf already holds it (or no dialog), the system's Home app page. */
    private fun requestHome() {
        val rm = roleManager()
        try {
            if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME) && !rm.isRoleHeld(RoleManager.ROLE_HOME)) {
                @Suppress("DEPRECATION")
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_HOME), REQ_HOME)
                return
            }
        } catch (e: RuntimeException) {
            Log.w("Shelf", "SettingsActivity.requestHome: role request failed", e)
        }
        openHomeSettings()
    }

    @Deprecated("Activity result API without AndroidX")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_HOME && resultCode != RESULT_OK && !isDefaultHome()) openHomeSettings()
        updateRows()
    }

    private fun openHomeSettings() {
        for (action in listOf(Settings.ACTION_HOME_SETTINGS, Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) {
            try {
                startActivity(Intent(action))
                return
            } catch (e: RuntimeException) {
                Log.w("Shelf", "SettingsActivity.openHomeSettings: $action failed", e)
            }
        }
    }

    private fun versionName(): String = try {
        packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
    } catch (e: Exception) {
        "?"
    }

    private companion object {
        const val REQ_HOME = 1
    }
}
