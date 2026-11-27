package raf.console.quran7hours.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class Q7HSheetPolicyTest {
    @Test fun defaultsAndLastSection() {
        val order=Q7HSheetPolicy.order(null)
        assertEquals(listOf(SheetSection.AUDIO,SheetSection.TAFSIR,SheetSection.HAFIZ,
            SheetSection.TAJWEED,SheetSection.SETTINGS),order)
        for (section in order) assertEquals(section,Q7HSheetPolicy.opening(section,null,order,Q7HVisibleSections()))
    }
    @Test fun fixedAndHiddenFallback() {
        val order=Q7HSheetPolicy.order("TAJWEED,HAFIZ,SETTINGS,AUDIO,TAFSIR")
        assertEquals(SheetSection.TAFSIR,Q7HSheetPolicy.opening(SheetSection.AUDIO,SheetSection.TAFSIR,order,Q7HVisibleSections()))
        val visibility=Q7HVisibleSections(tafsir=false,tajweed=false)
        assertEquals(listOf(SheetSection.HAFIZ,SheetSection.SETTINGS,SheetSection.AUDIO),Q7HSheetPolicy.visible(order,visibility))
        assertEquals(SheetSection.HAFIZ,Q7HSheetPolicy.opening(SheetSection.TAJWEED,null,order,visibility))
        assertEquals(SheetSection.SETTINGS,Q7HSheetPolicy.opening(SheetSection.AUDIO,null,order,
            Q7HVisibleSections(false,false,false,false)))
    }
    @Test fun malformedOrderKeepsEverySectionExactlyOnce() {
        val order=Q7HSheetPolicy.order("TAFSIR,TAFSIR,INVALID,AUDIO")
        assertEquals(SheetSection.entries.size,order.size)
        assertEquals(SheetSection.entries.toSet(),order.toSet())
        assertEquals(SheetSection.TAFSIR,order.first())
    }
}
