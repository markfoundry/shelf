package com.markfoundry.shelf

import com.markfoundry.shelf.group.GroupingTable
import com.markfoundry.shelf.group.Overrides
import com.markfoundry.shelf.model.LaunchLog
import com.markfoundry.shelf.model.LayoutCodec
import java.io.File
import kotlin.random.Random
import org.junit.Assert.fail
import org.junit.Test

/**
 * Corrupt files must never crash Shelf: every decoder either returns a value or throws IllegalArgumentException
 * (the repository then renames the file to .bad and starts fresh). Garbage, truncation, binary and huge lines.
 */
class CorruptFilesTest {
    private val goodLayout = "v1\ngrid\t4\t6\nd\tcom.a/com.a.Main#0\nh\t0\tcom.b/com.b.Main#0\nh\t1\tcom.c/com.c.Main#10\n"
    private val goodOverrides = "v1\np\tcom.a\tsocial\np\tcom.b\tgames\n"
    private val goodLaunches = "v1\n1700000000000\tcom.a/com.a.Main#0\n1700000001000\tcom.b/com.b.Main#0\n"
    private val shippedTable = File("src/main/assets/grouping/table.txt").readText()

    private val decoders: List<Pair<String, (String) -> Any?>> = listOf(
        "layout" to { t: String -> LayoutCodec.decode(t) },
        "overrides" to { t: String -> Overrides.decode(t) },
        "launches" to { t: String -> LaunchLog.decode(t) },
        "table" to { t: String -> GroupingTable.parse(t) },
    )

    private fun inputs(): List<String> {
        val rnd = Random(7)
        val out = ArrayList<String>()
        val goods = listOf(goodLayout, goodOverrides, goodLaunches, shippedTable.take(4000))
        for (g in goods) {
            // Every truncation point of the short files, a sample for the table.
            val step = if (g.length > 400) 37 else 1
            for (n in 0..g.length step step) out += g.take(n)
            // Random byte flips.
            repeat(40) {
                val c = g.toCharArray()
                repeat(1 + rnd.nextInt(6)) { c[rnd.nextInt(c.size)] = rnd.nextInt(0, 0x2FFF).toChar() }
                out += String(c)
            }
            // Lines swapped and duplicated.
            out += g.lines().shuffled(rnd).joinToString("\n")
            out += g.lines().flatMap { listOf(it, it) }.joinToString("\n")
        }
        repeat(60) { out += String(CharArray(rnd.nextInt(0, 300)) { rnd.nextInt(0, 0xFFFF).toChar() }) }
        out += String(ByteArray(2048) { rnd.nextInt(256).toByte() }, Charsets.ISO_8859_1)
        out += "v1\n" + "x".repeat(200_000)
        out += "v1\nh\t99999999999999999999\tcom.a/com.a.Main#0\n"
        out += "v1\nd\tcom.a/com.a.Main#notanumber\nh\t-1\tcom.b/b#0\n"
        out += "v1\n" + "\t".repeat(50) + "\n" + "/#".repeat(100)
        out += "﻿v1\np\tcom.a\tsocial\n"
        out += "version 1\nk\nk finance\np\nx\n"
        return out
    }

    @Test fun decodersReturnOrThrowIllegalArgumentOnly() {
        val all = inputs()
        for ((name, decode) in decoders) {
            for (text in all) {
                try {
                    decode(text)
                } catch (e: IllegalArgumentException) {
                    // expected for a bad file
                } catch (e: Throwable) {
                    fail("$name threw ${e::class.simpleName} (${e.message}) on input of ${text.length} chars: ${text.take(80).replace("\n", "\\n")}")
                }
            }
        }
    }
}
