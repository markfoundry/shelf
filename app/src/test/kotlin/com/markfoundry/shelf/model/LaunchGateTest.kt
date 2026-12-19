package com.markfoundry.shelf.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LaunchGateTest {
    @Test fun aSecondTapWithinHalfASecondIsDropped() {
        val g = LaunchGate()
        assertTrue(g.allow("com.a", "0", 1_000))
        assertFalse(g.allow("com.a", "0", 1_200))
        assertFalse(g.allow("com.a", "0", 1_499))
        // The window counts from the launch that went through.
        assertTrue(g.allow("com.a", "0", 1_500))
    }

    @Test fun otherAppsAndOtherProfilesAreNotBlocked() {
        val g = LaunchGate()
        assertTrue(g.allow("com.a", "0", 1_000))
        assertTrue(g.allow("com.b", "0", 1_010))
        assertTrue(g.allow("com.a", "10", 1_020))
    }

    @Test fun aClockThatWentBackDoesNotBlockForever() {
        val g = LaunchGate()
        assertTrue(g.allow("com.a", "0", 50_000))
        assertTrue(g.allow("com.a", "0", 10))
    }

    @Test fun manyAppsDoNotGrowWithoutBound() {
        val g = LaunchGate()
        for (i in 0 until 500) assertTrue(g.allow("com.app$i", "0", i * 1_000L))
        assertTrue(g.allow("com.app499", "0", 499_000L + 500))
    }
}
