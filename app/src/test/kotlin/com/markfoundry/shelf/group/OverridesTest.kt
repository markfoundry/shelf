package com.markfoundry.shelf.group

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class OverridesTest {
    @Test fun roundTripIsSortedAndTabSeparated() {
        val o = Overrides().with("com.z.app", Category.GAMES).with("com.a.app", Category.FINANCE)
        val text = o.encode()
        assertEquals("v1\np\tcom.a.app\tfinance\np\tcom.z.app\tgames\n", text)
        assertEquals(o, Overrides.decode(text))
    }

    @Test fun withReplacesAndResetRemoves() {
        val o = Overrides().with("com.a", Category.SOCIAL).with("com.a", Category.TRAVEL)
        assertEquals(Category.TRAVEL, o["com.a"])
        val reset = o.without("com.a")
        assertNull(reset["com.a"])
        assertEquals("v1\n", reset.encode())
        // The original is unchanged (immutable).
        assertEquals(Category.TRAVEL, o["com.a"])
    }

    @Test fun emptyTextIsNoOverridesAndSpacesAreAccepted() {
        assertEquals(Overrides(), Overrides.decode(""))
        assertEquals(Category.SOCIAL, Overrides.decode("v1\np com.a social\n\n")["com.a"])
    }

    @Test fun unknownVersionOrBadLineThrows() {
        for (bad in listOf("v2\np\tcom.a\tsocial", "v1\np\tcom.a\tnope", "v1\nx\tcom.a\tsocial", "v1\np\tcom.a")) {
            try {
                Overrides.decode(bad)
                fail("should reject: $bad")
            } catch (e: IllegalArgumentException) {
                // expected
            }
        }
    }
}
