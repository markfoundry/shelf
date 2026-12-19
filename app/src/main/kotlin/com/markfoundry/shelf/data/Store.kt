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

    fun read(name: String): String? {
        val f = File(dir, name)
        if (!f.exists()) return null
        return try {
            AtomicFile(f).readFully().toString(Charsets.UTF_8)
        } catch (e: IOException) {
            Log.w(TAG, "Store.read: failed for $name", e)
            null
        }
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

    /** A corrupt file is renamed to name.bad so the app can start fresh without losing it. */
    fun quarantine(name: String) {
        val f = File(dir, name)
        val ok = f.renameTo(File(dir, "$name.bad"))
        Log.w(TAG, "Store.quarantine: $name set aside ok=$ok")
    }

    private companion object {
        const val TAG = "Shelf"
    }
}
