package com.markfoundry.shelf.data

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import com.markfoundry.shelf.model.AppEntry
import com.markfoundry.shelf.model.AppKey
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Rendered icons, keyed by AppKey, 48 MB cap. Loads on two background threads in request order.
 * Main thread API. Views draw a neutral plate until [get] returns a bitmap, then fade it in.
 * Each bitmap remembers whether it was drawn greyed: when an app is paused, suspended or resumed, or its package
 * changed ([invalidate]), the old bitmap stays on screen until the new one is ready.
 */
class IconCache(context: Context, private val repo: () -> AppRepository) {
    fun interface Listener {
        /** [key] arrived; null means icons were dropped and every view should redraw. */
        fun onIcon(key: AppKey?)
    }

    private class Icon(val bitmap: Bitmap, val greyed: Boolean)

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val lru = object : LruCache<AppKey, Icon>(MAX_BYTES) {
        override fun sizeOf(key: AppKey, value: Icon) = value.bitmap.allocationByteCount
    }
    private val pending = HashSet<AppKey>()
    private val stale = HashSet<AppKey>()
    private val arrived = HashMap<AppKey, Long>()
    private val listeners = ArrayList<Listener>()
    private val generation = AtomicInteger()
    private val threadNo = AtomicInteger()
    private val exec = Executors.newFixedThreadPool(2) { r ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            r.run()
        }, "shelf-icons-${threadNo.incrementAndGet()}")
    }

    /** Pixel size of every rendered icon; set by the UI from its metrics. Changing it or [night] clears the cache. */
    var sizePx = 0
        private set
    var night = false
        private set

    fun configure(sizePx: Int, night: Boolean) {
        if (sizePx == this.sizePx && night == this.night) return
        this.sizePx = sizePx
        this.night = night
        clear()
    }

    fun addListener(l: Listener) {
        listeners += l
    }

    fun removeListener(l: Listener) {
        listeners -= l
    }

    /** The bitmap (possibly an outdated one while its replacement renders), or null after queueing a load. */
    fun get(e: AppEntry): Bitmap? {
        val icon = lru.get(e.key)
        if (icon == null || icon.greyed != e.greyed || e.key in stale) request(e)
        return icon?.bitmap
    }

    /** When the bitmap of [key] first arrived (uptime ms), for the 120 ms fade-in. 0 when unknown. */
    fun arrivedAt(key: AppKey): Long = arrived[key] ?: 0L

    /** Loads in the given order (callers pass the dock and page first, then Suggestions and Recently Added). */
    fun prefetch(entries: List<AppEntry>) = entries.forEach { if (lru.get(it.key) == null) request(it) }

    /** Marks the icons of a package (null = any) in a profile (null = any) for re-rendering. Any thread. */
    fun invalidate(pkg: String?, serial: Long?) = main.post {
        for (k in lru.snapshot().keys) if ((pkg == null || k.packageName == pkg) && (serial == null || k.userSerial == serial)) stale += k
        for (l in listeners.toList()) l.onIcon(null)
    }

    fun clear() {
        generation.incrementAndGet()
        lru.evictAll()
        pending.clear()
        stale.clear()
        arrived.clear()
    }

    private fun request(e: AppEntry) {
        if (sizePx <= 0 || !pending.add(e.key)) return
        val gen = generation.get()
        val size = sizePx
        val dark = night
        exec.execute {
            val bmp = try {
                repo().info(e.key)?.let { IconLoader.render(app, it, size, dark, it.user, e.isWork, e.greyed) }
            } catch (t: Exception) {
                Log.w("Shelf", "IconCache.request: render failed for ${e.key.packageName}", t)
                null
            } catch (t: OutOfMemoryError) {
                // One oversized icon must not take Home down: show the plate instead.
                Log.w("Shelf", "IconCache.request: out of memory for ${e.key.packageName}", t)
                null
            }
            main.post {
                if (gen != generation.get()) return@post
                pending.remove(e.key)
                if (bmp == null) return@post
                stale.remove(e.key)
                lru.put(e.key, Icon(bmp, e.greyed))
                arrived.putIfAbsent(e.key, SystemClock.uptimeMillis())
                for (l in listeners.toList()) l.onIcon(e.key)
            }
        }
    }

    private companion object {
        const val MAX_BYTES = 48 * 1024 * 1024
    }
}
