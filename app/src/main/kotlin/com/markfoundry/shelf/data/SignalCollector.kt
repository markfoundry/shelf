package com.markfoundry.shelf.data

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Log

/**
 * Finds what installed apps can do (dial, browse, take photos...) by asking PackageManager which apps answer a
 * set of intents. Local only, owner profile only. Result: package name to signal names (see group.Signals).
 * With [onlyPackage] every query is limited to that package (a single install or update).
 */
object SignalCollector {
    fun collect(pm: PackageManager, onlyPackage: String? = null): Map<String, Set<String>> {
        val out = HashMap<String, MutableSet<String>>()
        fun add(signal: String, pkgs: Collection<String>) = pkgs.forEach { out.getOrPut(it) { HashSet() }.add(signal) }
        fun main(category: String) = Intent(Intent.ACTION_MAIN).addCategory(category)

        val activities = mutableListOf(
            "browser" to Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com/")).addCategory(Intent.CATEGORY_BROWSABLE),
            "dialer" to Intent(Intent.ACTION_DIAL, Uri.parse("tel:123")),
            "sms" to Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:123")),
            "contacts" to main(Intent.CATEGORY_APP_CONTACTS),
            "messaging" to main(Intent.CATEGORY_APP_MESSAGING),
            "email" to main(Intent.CATEGORY_APP_EMAIL),
            "calendar" to main(Intent.CATEGORY_APP_CALENDAR),
            "music" to main(Intent.CATEGORY_APP_MUSIC),
            "gallery" to main(Intent.CATEGORY_APP_GALLERY),
            "camera" to Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            "maps" to main(Intent.CATEGORY_APP_MAPS),
            "calculator" to main(Intent.CATEGORY_APP_CALCULATOR),
            "files" to main(Intent.CATEGORY_APP_FILES),
            "market" to main(Intent.CATEGORY_APP_MARKET),
            "home" to main(Intent.CATEGORY_HOME),
        )
        if (Build.VERSION.SDK_INT >= 31) activities += "weather" to main(Intent.CATEGORY_APP_WEATHER)
        if (Build.VERSION.SDK_INT >= 33) activities += "fitness" to main(Intent.CATEGORY_APP_FITNESS)
        fun only(i: Intent) = if (onlyPackage != null) i.setPackage(onlyPackage) else i
        for ((signal, intent) in activities) add(signal, query(pm, only(intent), services = false))
        add("ime", query(pm, only(Intent("android.view.InputMethod")), services = true))
        add("vpn", query(pm, only(Intent("android.net.VpnService")), services = true))
        return out
    }

    @Suppress("DEPRECATION")
    private fun query(pm: PackageManager, intent: Intent, services: Boolean): List<String> = try {
        val all = PackageManager.MATCH_ALL
        if (services) {
            val list = if (Build.VERSION.SDK_INT >= 33) pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(all.toLong()))
            else pm.queryIntentServices(intent, all)
            list.mapNotNull { it.serviceInfo?.packageName }
        } else {
            val list = if (Build.VERSION.SDK_INT >= 33) pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(all.toLong()))
            else pm.queryIntentActivities(intent, all)
            list.mapNotNull { it.activityInfo?.packageName }
        }
    } catch (e: RuntimeException) {
        Log.w("Shelf", "SignalCollector.query: failed for ${intent.action}", e)
        emptyList()
    }
}
