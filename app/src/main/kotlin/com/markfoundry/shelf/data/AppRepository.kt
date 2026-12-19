package com.markfoundry.shelf.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.os.UserManager
import android.provider.MediaStore
import android.provider.Telephony
import android.util.Log
import com.markfoundry.shelf.group.AppFacts
import com.markfoundry.shelf.group.Category
import com.markfoundry.shelf.group.GroupingEngine
import com.markfoundry.shelf.group.GroupingTable
import com.markfoundry.shelf.group.Overrides
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import com.markfoundry.shelf.model.HomeLayout
import com.markfoundry.shelf.model.Launch
import com.markfoundry.shelf.model.LaunchLog
import com.markfoundry.shelf.model.LayoutCodec
import com.markfoundry.shelf.model.LibraryBuilder
import com.markfoundry.shelf.model.LibraryOptions
import com.markfoundry.shelf.model.OwnApps
import com.markfoundry.shelf.model.Seeder
import com.markfoundry.shelf.model.Slot
import com.markfoundry.shelf.model.Snapshot
import com.markfoundry.shelf.model.UsageScorer
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Loads the launcher entries of every profile, groups them, keeps the home layout and builds the Library, all on
 * the "shelf-model" thread. Views get immutable [Snapshot]s on the main thread through [Listener].
 * [onIconsStale] is called with a package (null = any) and a profile serial (null = any) whose icons changed.
 */
class AppRepository(context: Context, private val onIconsStale: (String?, Long?) -> Unit = { _, _ -> }) {
    fun interface Listener {
        fun onSnapshot(snapshot: Snapshot)
    }

    private val app = context.applicationContext
    private val thread = HandlerThread("shelf-model").apply { start() }
    private val model = Handler(thread.looper)
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArrayList<Listener>()
    private val store = Store(app)
    private val profiles = Profiles(app)
    private val usage = UsageSource(app)
    val prefs = Prefs(app)
    private val launcherApps: LauncherApps? = app.getSystemService(LauncherApps::class.java)
    private val selfPkg = app.packageName

    /** Read by the icon threads; also the set of loaded keys. */
    private val infos = ConcurrentHashMap<AppKey, LauncherActivityInfo>()

    @Volatile var snapshot: Snapshot = Snapshot.EMPTY
        private set

    /** Version line of the loaded table.txt (0 until loaded or when it failed to parse). */
    @Volatile var tableVersion: Int = 0
        private set

    // Model-thread state.
    private var table: GroupingTable = GroupingTable.EMPTY
    private var overrides = Overrides()
    private var launches = ArrayList<Launch>()
    private var launchLines = 0
    private var seed: List<List<String>> = emptyList()
    private var apps: List<AppEntry> = emptyList()
    private var signals: Map<String, Set<String>> = emptyMap()
    private var options = LibraryOptions()
    private var layout: HomeLayout? = null
    private var suggestionKeys: List<AppKey> = emptyList()
    private var suggestionsAt = 0L
    private var forceSuggestions = false
    private var categoryOrder: List<Category> = emptyList()
    private var orderAt = 0L
    private var usageLaunches: List<Launch>? = null
    private var usageAt = 0L
    private var ownerSerial = 0L
    /** Profiles whose app list failed to load in the last full load: their home entries are never dropped. */
    private var failedSerials: Set<Long> = emptySet()
    private var loadedAt = 0L
    private var version = 0
    private var libraryOnScreen = false
    private var pendingForce = false

    private val debug = app.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val reloadRunnable = Runnable { safe("loadApps") { loadApps() } }
    private val publishRunnable = Runnable {
        safe("publish") {
            val force = pendingForce
            pendingForce = false
            publish(forceCaches = force && !libraryOnScreen)
        }
    }

    /** Per-package changes, delivered on the model thread. Each one rebuilds the snapshot (debounced). */
    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = safe("onPackageRemoved") { removePackage(packageName, user) }
        override fun onPackageAdded(packageName: String, user: UserHandle) = safe("onPackageAdded") { loadPackage(packageName, user) }
        override fun onPackageChanged(packageName: String, user: UserHandle) = safe("onPackageChanged") {
            // Icons re-render only after the new LauncherActivityInfo is in place (the old one points at the old APK).
            loadPackage(packageName, user)
            onIconsStale(packageName, profiles.serialOf(user))
        }
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            safe("onPackagesAvailable") { packageNames.forEach { loadPackage(it, user) } }
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) =
            safe("onPackagesUnavailable") { packageNames.forEach { loadPackage(it, user) } }
        override fun onPackagesSuspended(packageNames: Array<out String>, user: UserHandle) =
            safe("onPackagesSuspended") { packageNames.forEach { loadPackage(it, user) } }
        override fun onPackagesUnsuspended(packageNames: Array<out String>, user: UserHandle) =
            safe("onPackagesUnsuspended") { packageNames.forEach { loadPackage(it, user) } }
        // A paused or resumed work profile reports its packages as unavailable or available; the profile broadcast
        // that follows reloads everything.
    }

    /** Work profile added, removed, paused, resumed or unlocked, and locale changes: a full reload. */
    private val profileReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) = safe("onReceive") {
            Log.i(TAG, "AppRepository.onReceive: ${i.action}")
            if (i.action != Intent.ACTION_LOCALE_CHANGED) {
                @Suppress("DEPRECATION")
                val user = i.getParcelableExtra<UserHandle>(Intent.EXTRA_USER)
                onIconsStale(null, user?.let { profiles.serialOf(it) })
            }
            scheduleReload()
        }
    }

    init {
        post("init") {
            loadStatic()
            loadApps()
            try {
                launcherApps?.registerCallback(callback, model)
            } catch (e: RuntimeException) {
                Log.w(TAG, "AppRepository.init: registerCallback failed", e)
            }
            registerReceiver()
        }
    }

    fun addListener(l: Listener) {
        listeners += l
        val s = snapshot
        if (s.version > 0) main.post { if (l in listeners) deliver(l, s) }
    }

    fun removeListener(l: Listener) {
        listeners -= l
    }

    fun info(key: AppKey): LauncherActivityInfo? = infos[key]

    fun reload() {
        model.removeCallbacks(reloadRunnable)
        model.post(reloadRunnable)
    }

    /** Safety net for missed broadcasts: reload when the last load is older than 6 hours. */
    fun reloadIfStale() = post("reloadIfStale") {
        if (SystemClock.elapsedRealtime() - loadedAt > STALE_MS) loadApps()
    }

    /** Appends to launches.txt and rescoring. Caches (Suggestions, tile order) stay as they are. */
    fun recordLaunch(key: AppKey) = post("recordLaunch") {
        val l = Launch(System.currentTimeMillis(), key)
        launches += l
        launchLines++
        store.append(LAUNCHES, LaunchLog.line(l))
        if (LaunchLog.needsCompaction(launchLines)) {
            launches = ArrayList(LaunchLog.compact(launches))
            launchLines = launches.size
            store.write(LAUNCHES, LaunchLog.encode(launches))
        }
        publish()
    }

    /**
     * The Library starts to come on screen or has left it. Suggestions and the tile order refresh (when due) just
     * before it shows, and never while it is on screen.
     */
    fun setLibraryOnScreen(onScreen: Boolean) = post("setLibraryOnScreen") {
        if (onScreen == libraryOnScreen) return@post
        if (onScreen) publish()
        libraryOnScreen = onScreen
    }

    /** Settings: smallest folder (1 to 5). Tiles rebuild at once. */
    fun setMinFolder(n: Int) = post("setMinFolder") {
        prefs.minFolder = n
        options = options.copy(minFolder = prefs.minFolder)
        publish()
    }

    // ---- home edits: one op each, applied to the current layout on the model thread and written at once ----

    /** A drop: [shown] counts only the icons the views show (entries of a paused profile are hidden). */
    fun moveOnHome(key: AppKey, shown: Slot) = edit("moveOnHome") { l -> l.move(key, l.fullSlot(key, shown) { infos.containsKey(it) }) }

    fun addToHome(key: AppKey) = edit("addToHome") { l -> if (infos.containsKey(key) && !OwnApps.isOwn(key, selfPkg)) l.append(key) else l }

    fun removeFromHome(key: AppKey) = edit("removeFromHome") { l -> l.remove(key).cleanup() }

    /** Change category: an override for the package (every profile), or back to automatic with null. */
    fun setCategory(packageName: String, category: Category?) = post("setCategory") {
        overrides = if (category == null) overrides.without(packageName) else overrides.with(packageName, category)
        store.write(OVERRIDES, overrides.encode())
        apps = apps.map { if (it.key.packageName == packageName) regroup(it) else it }
        Log.i(TAG, "AppRepository.setCategory: $packageName -> ${category?.id ?: "automatic"}")
        publish()
    }

    /** Debug builds only: recompute Suggestions, usage and the tile order now (check 9 skips the 10 minutes). */
    fun debugRefreshCaches() = post("debugRefreshCaches") {
        if (!debug) return@post
        usageAt = 0L
        orderAt = 0L
        forceSuggestions = true
        Log.d(TAG, "AppRepository.debugRefreshCaches: libraryOnScreen=$libraryOnScreen")
        publish(forceCaches = true)
    }

    private fun edit(name: String, op: (HomeLayout) -> HomeLayout) = post(name) {
        val cur = layout ?: HomeLayout()
        val next = op(cur)
        if (next != cur) {
            layout = next
            writeLayout()
            if (next.dock != cur.dock) forceSuggestions = true
            if (debug) Log.d(TAG, "AppRepository.$name: dock=${next.dock.size} pages=${next.pages.map { it.size }}")
        }
        // Always publish, so a drag that changed nothing still gets a fresh snapshot to settle on.
        publish()
    }

    // ---- model thread ----

    private fun post(name: String, block: () -> Unit) {
        model.post { safe(name, block) }
    }

    /** A crash on the model thread would take Home down with it: log and carry on. */
    private inline fun safe(name: String, block: () -> Unit) {
        try {
            block()
        } catch (e: RuntimeException) {
            Log.e(TAG, "AppRepository.$name: failed", e)
        }
    }

    private fun scheduleReload() {
        model.removeCallbacks(reloadRunnable)
        model.postDelayed(reloadRunnable, 300)
    }

    private fun schedulePublish(force: Boolean) {
        pendingForce = pendingForce || force
        model.removeCallbacks(publishRunnable)
        model.postDelayed(publishRunnable, 120)
    }

    private fun registerReceiver() {
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_MANAGED_PROFILE_ADDED)
            addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED)
            addAction(Intent.ACTION_MANAGED_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_MANAGED_PROFILE_UNLOCKED)
            addAction(Intent.ACTION_PROFILE_AVAILABLE)
            addAction(Intent.ACTION_PROFILE_UNAVAILABLE)
            addAction(Intent.ACTION_LOCALE_CHANGED)
        }
        try {
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(profileReceiver, f, null, model, Context.RECEIVER_NOT_EXPORTED)
            else app.registerReceiver(profileReceiver, f, null, model)
        } catch (e: RuntimeException) {
            Log.w(TAG, "AppRepository.registerReceiver: failed", e)
        }
    }

    private fun loadStatic() {
        table = try {
            GroupingTable.parse(app.assets.open("grouping/table.txt").bufferedReader().use { it.readText() })
        } catch (e: Exception) {
            Log.e(TAG, "AppRepository.loadStatic: table.txt failed to parse", e)
            GroupingTable.EMPTY
        }
        tableVersion = table.version
        seed = try {
            app.assets.open("seed.txt").bufferedReader().use { it.readText() }.lines()
                .map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.map { it.split(Regex("\\s+")) }
        } catch (e: Exception) {
            Log.w(TAG, "AppRepository.loadStatic: seed.txt missing", e)
            emptyList()
        }
        overrides = readOrQuarantine(OVERRIDES, Overrides()) { Overrides.decode(it) }
        launches = ArrayList(readOrQuarantine(LAUNCHES, emptyList()) { LaunchLog.decode(it) })
        launchLines = launches.size
        if (store.read(LAUNCHES) == null) store.write(LAUNCHES, LaunchLog.encode(emptyList()))
        layout = readOrQuarantine<HomeLayout?>(LAYOUT, null) { LayoutCodec.decode(it) }
        val (order, at) = prefs.categoryOrder()
        categoryOrder = order
        orderAt = at
        ownerSerial = profiles.serialOf(Process.myUserHandle())
        options = options.copy(seed = seed, minFolder = prefs.minFolder)
    }

    private fun <T> readOrQuarantine(name: String, empty: T, decode: (String) -> T): T {
        val text = store.read(name) ?: return empty
        return try {
            decode(text)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "AppRepository.readOrQuarantine: $name is corrupt", e)
            store.quarantine(name)
            empty
        }
    }

    private fun loadApps() {
        val la = launcherApps ?: return
        signals = SignalCollector.collect(app.packageManager)
        val out = ArrayList<AppEntry>()
        val seen = HashMap<AppKey, LauncherActivityInfo>()
        val failed = HashSet<Long>()
        val users = try {
            la.profiles
        } catch (e: RuntimeException) {
            Log.w(TAG, "AppRepository.loadApps: getProfiles failed", e)
            listOf(Process.myUserHandle())
        }
        for (user in users) {
            val p = profileOf(user)
            val list = try {
                la.getActivityList(null, user) ?: emptyList()
            } catch (e: RuntimeException) {
                Log.w(TAG, "AppRepository.loadApps: getActivityList failed for serial=${p.serial}", e)
                failed += p.serial
                emptyList()
            }
            for (info in list) {
                val e = entryFor(info, p) ?: continue
                if (e.key in seen) continue
                seen[e.key] = info
                out += e
            }
        }
        // An app updated while Shelf missed the callback: its APK moved, so its icon must re-render.
        val updated = seen.filter { (k, info) -> infos[k]?.let { it.applicationInfo.sourceDir != info.applicationInfo.sourceDir } == true }.keys
        // Swap without a moment where info() returns null (a tap or an icon load then would be lost).
        infos.putAll(seen)
        infos.keys.retainAll(seen.keys)
        for (k in updated) onIconsStale(k.packageName, k.userSerial)
        apps = out
        failedSerials = failed
        loadedAt = SystemClock.elapsedRealtime()
        seedIfNeeded()
        pruneLayout()
        // A new app list may hold new apps: refresh caches unless the Library is on screen.
        publish(forceCaches = !libraryOnScreen)
    }

    /** One package in one profile changed: replace just its entries. */
    private fun loadPackage(pkg: String, user: UserHandle) {
        val la = launcherApps ?: return
        val p = profileOf(user)
        val list = try {
            la.getActivityList(pkg, user) ?: emptyList()
        } catch (e: RuntimeException) {
            Log.w(TAG, "AppRepository.loadPackage: getActivityList failed for $pkg serial=${p.serial}", e)
            return
        }
        if (list.isNotEmpty() && p.serial == ownerSerial) signals = signals - pkg + (pkg to (SignalCollector.collect(app.packageManager, pkg)[pkg] ?: emptySet()))
        val fresh = LinkedHashMap<AppKey, Pair<AppEntry, LauncherActivityInfo>>()
        for (info in list) entryFor(info, p)?.let { e -> fresh.putIfAbsent(e.key, e to info) }
        dropEntries(pkg, p.serial)
        for ((k, v) in fresh) infos[k] = v.second
        apps = apps + fresh.values.map { it.first }
        Log.i(TAG, "AppRepository.loadPackage: $pkg serial=${p.serial} entries=${fresh.size}")
        schedulePublish(force = true)
    }

    private fun removePackage(pkg: String, user: UserHandle) {
        val serial = profiles.serialOf(user)
        dropEntries(pkg, serial)
        onIconsStale(pkg, serial)
        val gone = isUninstalled(pkg, user)
        Log.i(TAG, "AppRepository.removePackage: $pkg serial=$serial uninstalled=$gone")
        val l = layout
        if (gone && l != null) {
            val next = l.removePackage(pkg, serial)
            if (next != l) {
                layout = next
                writeLayout()
            }
        }
        schedulePublish(force = true)
    }

    private fun dropEntries(pkg: String, serial: Long) {
        apps = apps.filter { !(it.key.packageName == pkg && it.key.userSerial == serial) }
        infos.keys.removeAll { it.packageName == pkg && it.userSerial == serial }
    }

    private class Profile(val user: UserHandle, val serial: Long, val isWork: Boolean, val paused: Boolean)

    private fun profileOf(user: UserHandle) = Profile(user, profiles.serialOf(user), profiles.isWork(user), profiles.isPaused(user))

    /** The entry for one launcher activity, or null for skipped ones (Shelf itself, synthesized "app details"). */
    private fun entryFor(info: LauncherActivityInfo, p: Profile): AppEntry? {
        val cn = info.componentName
        if (cn.packageName == selfPkg) return null
        if (cn.className == SYNTHESIZED_DETAILS) {
            if (debug) Log.d(TAG, "AppRepository.entryFor: skipped synthesized entry ${cn.packageName} serial=${p.serial}")
            return null
        }
        val key = AppKey(cn.packageName, cn.className, p.serial)
        val ai: ApplicationInfo = info.applicationInfo
        val isSystem = ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val label = info.label?.toString()?.trim().orEmpty().ifEmpty { cn.packageName }
        @Suppress("DEPRECATION")
        val facts = AppFacts(
            packageName = cn.packageName,
            label = label,
            platformCategory = ai.category,
            isGameFlag = ai.flags and ApplicationInfo.FLAG_IS_GAME != 0,
            isSystem = isSystem,
            signals = signals[cn.packageName] ?: emptySet(),
            installer = installerOf(cn.packageName),
        )
        val r = GroupingEngine.classify(facts, table, overrides)
        if (debug) Log.d(TAG, "AppRepository.entryFor: group ${cn.packageName} serial=${p.serial} -> ${r.category.id} (${r.reason})")
        val suspended = ai.flags and ApplicationInfo.FLAG_SUSPENDED != 0
        return AppEntry(key, label, facts, r.category, r.reason, info.firstInstallTime, isSystem, p.isWork, p.paused, suspended)
    }

    private fun regroup(e: AppEntry): AppEntry {
        val r = GroupingEngine.classify(e.facts, table, overrides)
        return e.copy(category = r.category, reason = r.reason)
    }

    private fun installerOf(pkg: String): String? = try {
        app.packageManager.getInstallSourceInfo(pkg).installingPackageName
    } catch (e: Exception) {
        null
    }

    // ---- home layout ----

    private fun writeLayout() {
        layout?.let { store.write(LAYOUT, LayoutCodec.encode(it)) }
    }

    /** First run: seed only from a real app list, and only when there is no layout.txt (or it was set aside). */
    private fun seedIfNeeded() {
        if (layout != null) return
        if (apps.none { !it.isWork }) return
        val dock = dockRoles()
        val pm = app.packageManager
        val mains = HashMap<String, String>()
        for (pkg in seed.flatten() + dock.filterNotNull()) {
            try {
                pm.getLaunchIntentForPackage(pkg)?.component?.className?.let { mains[pkg] = it }
            } catch (e: RuntimeException) {
                // not installed or not visible: the Seeder skips it
            }
        }
        val l = Seeder.seed(apps, dock, seed, mains)
        layout = l
        writeLayout()
        Log.i(TAG, "AppRepository.seedIfNeeded: roles=$dock dock=${l.dock.map { it.packageName }} page1=${l.pages[0].size}")
    }

    /** Dialer, SMS, browser and camera, in that order: the default app, else the first that has a launcher icon. */
    private fun dockRoles(): List<String?> {
        val launchable = apps.filter { !it.isWork }.map { it.key.packageName }.toSet()
        val sms = try {
            Telephony.Sms.getDefaultSmsPackage(app)?.takeIf { it in launchable }
        } catch (e: RuntimeException) {
            null
        }
        return listOf(
            defaultFor(Intent(Intent.ACTION_DIAL, Uri.parse("tel:")), launchable),
            sms ?: defaultFor(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")), launchable),
            defaultFor(Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE), launchable),
            defaultFor(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA), launchable),
        )
    }

    @Suppress("DEPRECATION")
    private fun defaultFor(i: Intent, launchable: Set<String>): String? = try {
        val pm = app.packageManager
        pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.takeIf { it in launchable }
            ?: pm.queryIntentActivities(i, PackageManager.MATCH_DEFAULT_ONLY).mapNotNull { it.activityInfo?.packageName }.firstOrNull { it in launchable }
    } catch (e: RuntimeException) {
        Log.w(TAG, "AppRepository.defaultFor: ${i.action} failed", e)
        null
    }

    /**
     * Drops home entries only when their app is really gone: the profile no longer exists, or the package is not
     * installed in an available profile. Paused, locked or failed profiles keep every entry. Shelf's own entries go.
     */
    private fun pruneLayout() {
        val l = layout ?: return
        val verdict = HashMap<Pair<String, Long>, Boolean>()
        val next = l.retain { k ->
            when {
                OwnApps.isOwn(k, selfPkg) -> false
                infos.containsKey(k) -> true
                else -> !verdict.getOrPut(k.packageName to k.userSerial) { isGone(k) }
            }
        }
        if (next != l) {
            Log.i(TAG, "AppRepository.pruneLayout: dropped ${l.keys.size - next.keys.size} entries")
            layout = next
            writeLayout()
        }
    }

    private fun isGone(k: AppKey): Boolean {
        if (k.userSerial in failedSerials) return false
        val user = try {
            app.getSystemService(UserManager::class.java)?.getUserForSerialNumber(k.userSerial)
        } catch (e: RuntimeException) {
            return false
        } ?: return true
        if (profiles.isPaused(user)) return false
        val unlocked = try {
            app.getSystemService(UserManager::class.java)?.isUserUnlocked(user) ?: false
        } catch (e: RuntimeException) {
            false
        }
        return unlocked && isUninstalled(k.packageName, user)
    }

    /** True only when the system says the package is not installed for [user]. Errors count as installed. */
    private fun isUninstalled(pkg: String, user: UserHandle): Boolean = try {
        launcherApps?.getApplicationInfo(pkg, 0, user)
        false
    } catch (e: PackageManager.NameNotFoundException) {
        true
    } catch (e: RuntimeException) {
        false
    }

    // ---- scores, caches, publish ----

    /** Usage events are read at most every 5 minutes, and not while the Library is on screen (after the first). */
    private fun refreshUsage(now: Long) {
        if (usageAt > 0L && (libraryOnScreen || (now >= usageAt && now - usageAt < USAGE_TTL_MS))) return
        val events = usage.events(now)
        usageAt = now
        usageLaunches = events?.let { ev ->
            val owner = apps.filter { !it.isWork }.groupBy { it.key.packageName }
            UsageScorer.launchesFromEvents(ev, selfPkg) { e ->
                val list = owner[e.packageName] ?: return@launchesFromEvents null
                (list.firstOrNull { it.key.className == e.className } ?: list.first()).key
            }
        }
        if (debug) Log.d(TAG, "AppRepository.refreshUsage: access=${events != null} events=${events?.size} launches=${usageLaunches?.size}")
    }

    private fun publish(forceCaches: Boolean = false) {
        val now = System.currentTimeMillis()
        val tz = TimeZone.getDefault()
        refreshUsage(now)
        val scores = UsageScorer.scores(UsageScorer.inputs(launches, usageLaunches, ownerSerial), now, tz)
        val l = layout ?: HomeLayout()
        options = options.copy(dock = l.dock.toSet())
        val canRefresh = !libraryOnScreen
        val present = infos.keys
        if (LibraryBuilder.suggestionsRefresh(libraryOnScreen, forceCaches || forceSuggestions, suggestionKeys, present, suggestionsAt, now)) {
            suggestionKeys = LibraryBuilder.suggestions(apps, scores, options)
            suggestionsAt = now
            forceSuggestions = false
        }
        if (categoryOrder.isEmpty() || (canRefresh && LibraryBuilder.orderDue(orderAt, now, tz))) {
            categoryOrder = LibraryBuilder.categoryOrder(apps, scores, options)
            orderAt = now
            prefs.saveCategoryOrder(categoryOrder, now)
        }
        val library = LibraryBuilder.build(apps, scores, options, suggestionKeys, categoryOrder)
        val snap = Snapshot(apps, library, scores, l, ++version, usageLaunches != null)
        if (debug) {
            for (t in library.tiles) Log.d(TAG, "AppRepository.publish: v$version tile ${t.id}: ${t.apps.joinToString(", ") { it.label }}")
            Log.d(TAG, "AppRepository.publish: v$version dock=${l.dock.size} pages=${l.pages.map { it.size }} usage=${snap.usageAccess}")
        }
        snapshot = snap
        main.post { for (li in listeners) deliver(li, snap) }
    }

    /** A view bug must not take Home down: log it and keep the last good screen. */
    private fun deliver(l: Listener, s: Snapshot) {
        try {
            l.onSnapshot(s)
        } catch (e: RuntimeException) {
            Log.e(TAG, "AppRepository.deliver: listener failed on v${s.version}", e)
        }
    }

    companion object {
        private const val TAG = "Shelf"
        const val OVERRIDES = "overrides.txt"
        const val LAUNCHES = "launches.txt"
        const val LAYOUT = "layout.txt"
        /** Class name of the "app details" entries Android adds for apps without a launcher activity. */
        const val SYNTHESIZED_DETAILS = "android.app.AppDetailsActivity"
        private const val STALE_MS = 6 * 3_600_000L
        private const val USAGE_TTL_MS = 5 * 60_000L
    }
}
