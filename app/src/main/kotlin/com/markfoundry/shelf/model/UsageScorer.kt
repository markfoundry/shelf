package com.markfoundry.shelf.model

import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.pow

/** One ACTIVITY_RESUMED event from UsageStatsManager, as plain data. */
data class UsageEvent(val time: Long, val packageName: String, val className: String?)

/**
 * Score of an app at [now]: the sum over its launches in the last 14 days of 0.5 ^ (ageDays / 3) * tod,
 * where tod is 2 when the launch's time of day is within 90 minutes of now's, else 1.
 */
object UsageScorer {
    const val WINDOW_DAYS = 14
    const val HALF_LIFE_DAYS = 3.0
    const val TOD_WINDOW_MIN = 90
    private const val DAY_MS = 86_400_000L
    private const val MIN_MS = 60_000L

    fun scores(launches: List<Launch>, now: Long, tz: TimeZone): Map<AppKey, Double> {
        val out = HashMap<AppKey, Double>()
        val nowMin = minuteOfDay(now, tz)
        for (l in launches) {
            val age = now - l.time
            if (age < 0 || age > WINDOW_DAYS * DAY_MS) continue
            val decay = 0.5.pow((age.toDouble() / DAY_MS) / HALF_LIFE_DAYS)
            out[l.key] = (out[l.key] ?: 0.0) + decay * tod(minuteOfDay(l.time, tz), nowMin)
        }
        return out
    }

    /**
     * What the scorer reads. Without usage access ([usage] null) it is the launch log. With it, the owner profile
     * comes from usage events and other profiles from the launch log (UsageStatsManager only sees its own user).
     */
    fun inputs(log: List<Launch>, usage: List<Launch>?, ownerSerial: Long): List<Launch> =
        if (usage == null) log else usage.filter { it.key.userSerial == ownerSerial } + log.filter { it.key.userSerial != ownerSerial }

    /**
     * The usage events kept between reads: [old] (null after no read or a full read) plus the [fresh] events read
     * since, both in time order, without those before [keepFrom]. Only new events are read each time; a 7-day read
     * is slow on a phone with a long history.
     */
    fun mergeEvents(old: List<UsageEvent>?, fresh: List<UsageEvent>, keepFrom: Long): List<UsageEvent> =
        ((old ?: emptyList()) + fresh).dropWhile { it.time < keepFrom }

    /**
     * Turns ACTIVITY_RESUMED events (in time order) into launches: consecutive events of one package count once,
     * then Shelf itself and packages without a launcher entry ([keyOf] returns null) are dropped.
     */
    fun launchesFromEvents(events: List<UsageEvent>, selfPackage: String, keyOf: (UsageEvent) -> AppKey?): List<Launch> {
        val out = ArrayList<Launch>()
        var last: String? = null
        for (e in events) {
            if (e.packageName == last) continue
            last = e.packageName
            if (e.packageName == selfPackage) continue
            val key = keyOf(e) ?: continue
            out += Launch(e.time, key)
        }
        return out
    }

    /** 2.0 when the two minutes of day are within 90 minutes of each other, across midnight too. */
    fun tod(a: Int, b: Int): Double {
        val d = abs(a - b)
        return if (min(d, 1440 - d) <= TOD_WINDOW_MIN) 2.0 else 1.0
    }

    fun minuteOfDay(t: Long, tz: TimeZone): Int {
        val local = t + tz.getOffset(t)
        return (((local % DAY_MS) + DAY_MS) % DAY_MS / MIN_MS).toInt()
    }
}
