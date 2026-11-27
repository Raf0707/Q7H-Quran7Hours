package raf.console.quran7hours.data

import org.junit.Assert.assertEquals
import org.junit.Test

class Q7HReaderGesturePolicyTest {
    @Test fun defaultsAndInvalidPersistedValues() {
        assertEquals("toggle",Q7HReaderGesturePolicy.valid(null,"toggle"))
        assertEquals("menu",Q7HReaderGesturePolicy.valid("unknown","menu"))
        assertEquals("play",Q7HReaderGesturePolicy.valid("play","menu"))
    }
    @Test fun autoBookmarkOnlyOnHighlightDouble() {
        assertEquals("toggle",Q7HReaderGesturePolicy.doubleDispatch("toggle",false))
        assertEquals("toggle_bookmark",Q7HReaderGesturePolicy.doubleDispatch("toggle",true))
        assertEquals("bookmark",Q7HReaderGesturePolicy.doubleDispatch("select",true))
        assertEquals("cover_word",Q7HReaderGesturePolicy.doubleDispatch("cover_word",true))
        assertEquals("play",Q7HReaderGesturePolicy.doubleDispatch("play",true))
    }
    @Test fun immediateDefaultAndDeferredNonReversibleActions() {
        assertEquals(true,Q7HReaderGesturePolicy.immediateDouble("toggle","palette",false))
        assertEquals(false,Q7HReaderGesturePolicy.immediateDouble("toggle","palette",true))
        for (action in listOf("bookmark","play","menu","tafsir_play","cover_word","tool:pen")) {
            assertEquals(false,Q7HReaderGesturePolicy.immediateDouble(action,"palette",false))
            assertEquals(true,Q7HReaderGesturePolicy.immediateDouble(action,"off",false))
        }
        assertEquals(false,Q7HReaderGesturePolicy.immediateDouble("toggle","clear",false))
    }
    @Test fun popupOnlyShowsColorAndClearForMarkedAyahs() {
        val plain=listOf("select","bookmark","tafsir","play","tafsir_play","settings")
        assertEquals(plain,Q7HReaderGesturePolicy.popupActions(false))
        assertEquals(plain.dropLast(1)+listOf("palette","clear","settings"),Q7HReaderGesturePolicy.popupActions(true))
    }
    @Test fun timedHoldIsExclusiveAndCancellationIsSafe() {
        assertEquals("menu",Q7HReaderGesturePolicy.holdDispatch("menu","cover_ayah",true,false))
        assertEquals("cover_ayah",Q7HReaderGesturePolicy.holdDispatch("menu","cover_ayah",false,true))
        assertEquals(null,Q7HReaderGesturePolicy.holdDispatch("menu","cover_ayah",false,false))
        assertEquals(null,Q7HReaderGesturePolicy.holdDispatch("off","play",true,false))
        assertEquals(null,Q7HReaderGesturePolicy.holdDispatch("menu","off",false,true))
    }
    @Test fun everyPaletteToolAndLegacyTimerActionCanBeBound() {
        val p=Q7HReaderGesturePolicy
        val expected=setOf("marker_single","marker_ruler_single","smart_marker","pen","pen_ruler","cover","text","box","eraser")
        assertEquals(expected,p.toolIds)
        for (tool in expected) assertEquals("tool:$tool",p.valid("tool:$tool","off"))
        for (id in listOf("eraser","drawing","controls","navigation","cover_word","cover_ayah")) assertEquals(id,p.valid(id,"off"))
        assertEquals("off",p.valid("tool:marker","off"))
    }
}
