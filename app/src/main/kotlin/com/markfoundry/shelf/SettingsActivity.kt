package com.markfoundry.shelf

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.graphics.Typeface
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.markfoundry.shelf.data.UsageSource
import com.markfoundry.shelf.ui.Insets

/** Shelf Settings. Run B: default home, usage access, swipe up, About, and a debug list. Run C fills in the rest. */
class SettingsActivity : Activity() {
    private lateinit var homeRow: TextView
    private lateinit var usageRow: TextView
    private lateinit var swipeRow: TextView
    private lateinit var folderRow: TextView
    private lateinit var list: LinearLayout
    private val shelf get() = ShelfApp.of(this)
    private val dp get() = resources.displayMetrics.density

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(list) }
        Insets.listen(scroll) { b -> list.setPadding(b.left, b.top, b.right, b.bottom) }

        list.addView(TextView(this).apply {
            text = "Shelf Settings"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 30f)
            typeface = Typeface.DEFAULT_BOLD
            setPadding((20 * dp).toInt(), (24 * dp).toInt(), (20 * dp).toInt(), (16 * dp).toInt())
        })
        homeRow = row("Set as default home app", "") { requestHome() }
        usageRow = row("Usage access", "") { UsageSource.openSettings(this) }
        swipeRow = row("Swipe up opens App Library", "") {
            shelf.repository.prefs.swipeUpLibrary = !shelf.repository.prefs.swipeUpLibrary
            updateRows()
        }
        folderRow = row("Smallest folder", "") { pickMinFolder() }
        val table = shelf.repository.tableVersion
        row("About", "Version ${versionName()}, grouping table v$table") {}
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            var shown = false
            row("Apps and categories (debug)", "Every app with its category and reason") {
                if (!shown) {
                    shown = true
                    debugList()
                }
            }
        }
        setContentView(scroll)
        Insets.applyBarAppearance(this, lightBackground = !Insets.isNight(resources.configuration))
    }

    override fun onResume() {
        super.onResume()
        updateRows()
    }

    private fun row(title: String, subtitle: String, onClick: () -> Unit): TextView {
        val v = TextView(this).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setPadding((20 * dp).toInt(), (14 * dp).toInt(), (20 * dp).toInt(), (14 * dp).toInt())
            isClickable = true
            isFocusable = true
            val tv = TypedValue()
            theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
            setBackgroundResource(tv.resourceId)
            setOnClickListener { onClick() }
        }
        setRowText(v, title, subtitle)
        list.addView(v)
        return v
    }

    private fun setRowText(v: TextView, title: String, subtitle: String) {
        v.text = if (subtitle.isEmpty()) title else "$title\n$subtitle"
        v.contentDescription = title
    }

    private fun updateRows() {
        setRowText(homeRow, "Set as default home app", if (isDefaultHome()) "Shelf is the default home app" else "Shelf is not the default home app")
        val usage = UsageSource(this).hasAccess()
        setRowText(
            usageRow, "Usage access",
            if (usage) "On: Suggestions use how often you open apps. Tap to change."
            else "Off: Suggestions use launches from Shelf only. Tap to turn on.",
        )
        setRowText(swipeRow, "Swipe up opens App Library", if (shelf.repository.prefs.swipeUpLibrary) "On" else "Off")
        setRowText(folderRow, "Smallest folder", folderText(shelf.repository.prefs.minFolder))
    }

    private fun folderText(n: Int) =
        if (n <= 1) "Smallest folder: 1 app. Every folder is shown." else "Smallest folder: $n apps. Folders with fewer apps move into Other."

    private fun pickMinFolder() {
        val choices = (1..5).map { if (it == 1) "1 app (off)" else "$it apps" }.toTypedArray()
        try {
            android.app.AlertDialog.Builder(this)
                .setTitle("Smallest folder")
                .setSingleChoiceItems(choices, shelf.repository.prefs.minFolder - 1) { d, which ->
                    shelf.repository.setMinFolder(which + 1)
                    folderRow.postDelayed({ updateRows() }, 150)
                    d.dismiss()
                }
                .setNegativeButton("Cancel", null)
                .show()
        } catch (e: RuntimeException) {
            Log.w("Shelf", "SettingsActivity.pickMinFolder: failed", e)
        }
    }

    /** Debug builds: every app with "category (reason)", as the old placeholder home page showed. */
    private fun debugList() {
        val apps = shelf.repository.snapshot.library.az
        for (a in apps) {
            list.addView(TextView(this).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                setPadding((20 * dp).toInt(), (4 * dp).toInt(), (20 * dp).toInt(), (4 * dp).toInt())
                text = "${a.label}${if (a.isWork) " (work)" else ""}\n${a.category.id} (${a.reason})"
            })
        }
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
        try {
            startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (e: RuntimeException) {
            Log.w("Shelf", "SettingsActivity.openHomeSettings: failed", e)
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
