package raf.console.quran7hours.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Q7HReaderToolbarPlanTest {
    @Test fun ordinaryPhoneShowsEveryActionAndTheTafsirButton() {
        val rows = Q7HReaderToolbarPlan.ordinaryRows(360f)
        assertEquals(2, rows.size)
        assertEquals(4, rows[0].size)
        assertEquals(Q7HReaderToolbarPlan.ordinaryActions, rows.flatten())
        assertEquals("panel", rows.flatten().first())
    }

    @Test fun tabletOrdinaryToolbarUsesOneRow() {
        assertEquals(1, Q7HReaderToolbarPlan.ordinaryRows(700f).size)
    }

    @Test fun ordinaryToolbarIsAlwaysBottomAnchored() {
        assertTrue(Q7HReaderToolbarPlan.anchorsBottom(false, "legacy_top", true))
        assertTrue(Q7HReaderToolbarPlan.anchorsBottom(true, "two_rows", true))
        assertTrue(Q7HReaderToolbarPlan.anchorsBottom(true, "full_width", false))
        assertFalse(Q7HReaderToolbarPlan.anchorsBottom(true, "full_width", true))
    }
}
