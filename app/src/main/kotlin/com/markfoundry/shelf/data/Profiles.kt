package com.markfoundry.shelf.data

import android.content.Context
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.util.Log

/** User profiles: serial numbers for AppKey, owner or work, paused state. All guarded. */
class Profiles(context: Context) {
    private val um: UserManager = context.getSystemService(UserManager::class.java)
    private val owner: UserHandle = Process.myUserHandle()

    fun serialOf(user: UserHandle): Long = try {
        um.getSerialNumberForUser(user)
    } catch (e: RuntimeException) {
        Log.w("Shelf", "Profiles.serialOf: failed", e)
        -1L
    }

    fun userOf(serial: Long): UserHandle? = try {
        um.getUserForSerialNumber(serial)
    } catch (e: RuntimeException) {
        null
    }

    fun isWork(user: UserHandle): Boolean = user != owner

    fun isPaused(user: UserHandle): Boolean = try {
        user != owner && um.isQuietModeEnabled(user)
    } catch (e: RuntimeException) {
        false
    }
}
