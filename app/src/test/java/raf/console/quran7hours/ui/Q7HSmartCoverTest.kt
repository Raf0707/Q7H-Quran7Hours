package raf.console.quran7hours.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import raf.console.quran7hours.data.InkPoint
import raf.console.quran7hours.data.InkStroke

class Q7HSmartCoverTest {
    private fun mask(tag:String, y:Float=.3f) = InkStroke(Q7HSmartCover.TOOL,0L,.04f,
        listOf(InkPoint(.2f,y),InkPoint(.4f,y)),tag)
    private val pen=InkStroke("pen",0L,.01f,listOf(InkPoint(.5f,.5f)))
    private val oldCover=pen.copy(tool="cover")
    private val word=mask(Q7HSmartCover.wordTag(2,7,3,1))
    private val other=mask(Q7HSmartCover.wordTag(2,8,3,1))
    private val verse=listOf(mask(Q7HSmartCover.ayahTag(2,7,3)),mask(Q7HSmartCover.ayahTag(2,7,3),.4f))

    @Test fun wordToggleDoesNotTouchOtherInk() {
        val before=listOf(pen,oldCover,other)
        val hidden=Q7HSmartCover.toggleWord(before,word)
        assertEquals(before+word,hidden)
        assertEquals(before,Q7HSmartCover.toggleWord(hidden,word))
    }
    @Test fun wholeAyahReplacesOnlyItsWordMasksAndRevealsAllOfIt() {
        val before=listOf(pen,word,other,oldCover)
        val hidden=Q7HSmartCover.toggleAyah(before,verse,2,7,3,false)
        assertEquals(listOf(pen,other,oldCover)+verse,hidden)
        assertEquals(hidden,Q7HSmartCover.toggleWord(hidden,word))
        assertEquals(listOf(pen,other,oldCover),Q7HSmartCover.toggleAyah(hidden,verse,2,7,3,true))
    }
    @Test fun eraseOneLineOfAyahRemovesAllItsLinesOnThisPage() {
        val list=(listOf(pen,other,oldCover)+verse).toMutableList()
        q7hEraseInkAt(list,3)
        assertEquals(listOf(pen,other,oldCover),list)
    }
    @Test fun rectangleHitDoesNotExtendToRoundCaps() {
        assertEquals(true,q7hInkEraseHit(word,InkPoint(.3f,.3f),.5f,true))
        assertEquals(false,q7hInkEraseHit(word,InkPoint(.1f,.3f),.5f,true))
    }
    @Test fun differentPagesHaveDistinctMaskIds() {
        val second=mask(Q7HSmartCover.ayahTag(2,7,4))
        assertEquals(false,Q7HSmartCover.belongs(second,2,7,3))
        assertEquals(true,Q7HSmartCover.belongs(second,2,7,4))
    }
}
