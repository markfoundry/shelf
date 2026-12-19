package com.markfoundry.shelf.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class LayoutCodecTest {
    private fun k(name: String, serial: Long = 0L) = AppKey("p.$name", "p.$name.Main", serial)

    private fun rejects(text: String) {
        try {
            LayoutCodec.decode(text)
            fail("should reject: $text")
        } catch (e: IllegalArgumentException) {
            // expected: the caller sets the file aside
        }
    }

    @Test fun roundTrip() {
        val l = HomeLayout(dock = listOf(k("d1"), k("d2")), pages = listOf(listOf(k("a"), k("b", 10)), listOf(k("c"))))
        val text = LayoutCodec.encode(l)
        assertEquals(
            "v1\ngrid\t4\t6\nd\tp.d1/p.d1.Main#0\nd\tp.d2/p.d2.Main#0\nh\t0\tp.a/p.a.Main#0\nh\t0\tp.b/p.b.Main#10\nh\t1\tp.c/p.c.Main#0\n",
            text,
        )
        assertEquals(l, LayoutCodec.decode(text))
    }

    @Test fun anEmptyPageOneSurvivesTheRoundTrip() {
        val l = HomeLayout(dock = listOf(k("d")), pages = listOf(emptyList()))
        assertEquals(l, LayoutCodec.decode(LayoutCodec.encode(l)))
    }

    @Test fun emptyFileMeansNoLayout() {
        assertNull(LayoutCodec.decode(""))
        assertNull(LayoutCodec.decode("\n \n"))
    }

    @Test fun unknownVersionIsRejected() {
        rejects("v2\ngrid\t4\t6\n")
        rejects("grid\t4\t6\nd\tp.a/p.a.Main#0\n")
    }

    @Test fun corruptLinesAreRejectedWithIllegalArgumentOnly() {
        rejects("v1\nq\tsomething\n")
        rejects("v1\nd\tnot-a-key\n")
        rejects("v1\nh\tx\tp.a/p.a.Main#0\n")
        rejects("v1\nh\t-1\tp.a/p.a.Main#0\n")
        rejects("v1\nh\t0\n")
        rejects("v1\nd\n")
        rejects("v1\ngrid\tfour\t6\n")
        rejects("v1\n\u0000\u0001garbage")
    }

    @Test fun sparsePagesAreCompactedAndDuplicatesKeepTheFirst() {
        val text = "v1\nh\t5\tp.c/p.c.Main#0\nh\t2\tp.a/p.a.Main#0\nh\t2\tp.b/p.b.Main#0\nh\t5\tp.a/p.a.Main#0\nd\tp.c/p.c.Main#0\n"
        val l = LayoutCodec.decode(text)!!
        assertEquals(listOf(k("c")), l.dock)
        assertEquals(listOf(listOf(k("a"), k("b"))), l.pages)
    }

    @Test fun overfullPagesAndDockAreRepaired() {
        val sb = StringBuilder("v1\n")
        for (i in 1..30) sb.append("h\t0\tp.a$i/p.a$i.Main#0\n")
        for (i in 1..5) sb.append("d\tp.d$i/p.d$i.Main#0\n")
        val l = LayoutCodec.decode(sb.toString())!!
        assertEquals(4, l.dock.size)
        assertEquals(24, l.pages[0].size)
        assertEquals(7, l.pages[1].size)
        assertEquals(k("d5"), l.pages[1].last())
    }
}
