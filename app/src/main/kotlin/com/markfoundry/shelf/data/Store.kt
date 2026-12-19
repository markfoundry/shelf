package com.markfoundry.shelf.data

import android.content.Context
import android.util.AtomicFile
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/** Small text files in filesDir, written whole through AtomicFile. Model thread only. */
class Store(context: Context) {
    private val dir: File = context.filesDir

    fun exists(name: String): Boolean = File(dir, name).exists()

    /** Null when the file does not exist. A read error throws, so the caller can tell it from "no file". */
    @Throws(IOException::class)
    fun read(name: String): String? {
        val f = File(dir, name)
        if (!f.exists()) return null
        return AtomicFile(f).readFully().toString(Charsets.UTF_8)
    }

    fun write(name: String, text: String) {
        val af = AtomicFile(File(dir, name))
        var out: FileOutputStream? = null
        try {
            out = af.startWrite()
            out.write(text.toByteArray(Charsets.UTF_8))
            af.finishWrite(out)
        } catch (e: IOException) {
            Log.w(TAG, "Store.write: failed for $name", e)
            if (out != null) af.failWrite(out)
        }
    }

    /** Appends one line without rewriting the file (the launch log). */
    fun append(name: String, line: String) {
        try {
            FileOutputStream(File(dir, name), true).use { it.write((line + "\n").toByteArray(Charsets.UTF_8)) }
        } catch (e: IOException) {
            Log.w(TAG, "Store.append: failed for $name", e)
        }
    }

    /**
     * A corrupt or unreadable file is renamed to name.bad (name.bad.<time> when that exists) so the app can start
     * fresh without losing it.
     */
    fun quarantine(name: String) {
        val f = File(dir, name)
        var to = File(dir, "$name.bad")
        if (to.exists()) to = File(dir, "$name.bad.${System.currentTimeMillis()}")
        val ok = f.renameTo(to)
        Log.w(TAG, "Store.quarantine: $name set aside as ${to.name} ok=$ok")
    }

    private companion object {
        const val TAG = "Shelf"
    }
}
