package com.markfoundry.shelf.model

/** One launcher entry in one profile. [userSerial] comes from UserManager.getSerialNumberForUser (stable across reboots). */
data class AppKey(val packageName: String, val className: String, val userSerial: Long) {
    /** Flat form "pkg/cls#serial", used in the text files. */
    fun flat(): String = "$packageName/$className#$userSerial"

    companion object {
        fun parse(s: String): AppKey? {
            val slash = s.indexOf('/')
            val hash = s.lastIndexOf('#')
            if (slash <= 0 || hash <= slash + 1 || hash == s.length - 1) return null
            val serial = s.substring(hash + 1).toLongOrNull() ?: return null
            return AppKey(s.substring(0, slash), s.substring(slash + 1, hash), serial)
        }
    }
}
