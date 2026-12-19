package com.markfoundry.shelf.model

import com.markfoundry.shelf.ui.GestureEdges
import org.junit.Assert.assertEquals
import org.junit.Test

/** The A to Z strip in the standalone Library: its gesture exclusion must fit the per-edge limit. */
class GestureBandTest {
    @Test fun aShortStripIsExcludedWhole() {
        assertEquals(100 to 400, GestureEdges.band(100, 400, 525))
    }

    @Test fun aTallStripKeepsItsMiddle() {
        assertEquals(700 to 1225, GestureEdges.band(0, 1925, 525))
        val (t, b) = GestureEdges.band(10, 2011, 525)
        assertEquals(525, b - t)
        assertEquals(((10 + 2011) / 2).toDouble(), ((t + b) / 2).toDouble(), 1.0)
    }
}
