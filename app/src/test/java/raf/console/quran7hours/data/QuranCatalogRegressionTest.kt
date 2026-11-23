package raf.console.quran7hours.data

import org.junit.Assert.*
import org.junit.Test

class QuranCatalogRegressionTest {
    @Test fun countsAndOrdering() {
        assertEquals(114,QuranCatalog.surahNames.size)
        assertEquals(114,QuranCatalog.ayahCounts.size)
        assertEquals(114,QuranCatalog.surahPages.size)
        assertEquals(6236,QuranCatalog.ayahCounts.sum())
        val expected=mapOf(
            QuranCatalog.Segment.PAGE to 604,
            QuranCatalog.Segment.SURAH to 114,
            QuranCatalog.Segment.JUZ to 30,
            QuranCatalog.Segment.HIZB to 60,
            QuranCatalog.Segment.MANZIL to 7
        )
        expected.forEach { (segment,count) ->
            val starts=QuranCatalog.startPages(segment).toList()
            assertEquals(segment.title,count,starts.size)
            assertEquals(segment.title,1,starts.first())
            assertTrue(segment.title,starts.all { it in 1..604 })
            assertTrue(segment.title,starts.zipWithNext().all { (a,b) -> b>=a })
            assertEquals(segment.title,count,QuranCatalog.segmentForPage(segment,604))
        }
    }
    @Test fun versesAcrossSurahBorders() {
        assertTrue(QuranCatalog.isValidAyah(1,7))
        assertFalse(QuranCatalog.isValidAyah(1,8))
        assertEquals(2 to 1,QuranCatalog.nextAyah(1,7))
        assertEquals(114 to 6,QuranCatalog.nextAyah(114,5))
        assertNull(QuranCatalog.nextAyah(114,6))
    }
}
