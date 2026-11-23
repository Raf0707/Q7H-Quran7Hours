package raf.console.quran7hours.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Q7HReadingWindowTest {
    @Test fun startsAtSelectedPageAndLimitsWork() {
        assertEquals(listOf(250,251,249,252,248,253,247,254,246,255,245),
            Q7HReadingWindow.pages(250,5))
        assertEquals(11, Q7HReadingWindow.pages(250,5).size)
        assertEquals(2, Q7HReadingWindow.radius(true))
    }
    @Test fun clampsToTheMushafEdges() {
        assertEquals(listOf(1,2,3,4,5,6),Q7HReadingWindow.pages(1,5))
        assertEquals(listOf(604,603,602,601,600,599),Q7HReadingWindow.pages(604,5))
        assertTrue(Q7HReadingWindow.pages(605,5).isEmpty())
    }
    @Test fun neverPreparesMoreThanElevenPages() {
        for (page in 1..604) {
            val result = Q7HReadingWindow.pages(page,5)
            assertEquals(page,result.first())
            assertEquals(result.size,result.distinct().size)
            assertTrue(result.all { it in 1..604 })
            assertTrue(result.size <= 11)
        }
    }
}
