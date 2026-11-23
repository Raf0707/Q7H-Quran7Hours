package raf.console.quran7hours.ui

import org.junit.Assert.*
import org.junit.Test

class BookTurnMathRegressionTest {
    @Test fun pageNeverMirrorsOrFoldsThroughItself() {
        for (unfolding in listOf(false,true)) for (step in 0..100) {
            val page=BookTurnMath.profile(step/100f,unfolding)
            assertEquals(BookTurnMath.COLUMNS+1,page.x.size)
            assertTrue("progress=$step unfolding=$unfolding",
                page.x.toList().zipWithNext().all { (left,right) -> right >= left })
        }
    }
    @Test fun invalidProgressCannotMakeMeshNaN() {
        assertEquals(0f,BookTurnMath.safe(Float.NaN),0f)
        assertEquals(0f,BookTurnMath.safe(Float.NEGATIVE_INFINITY),0f)
        assertEquals(1f,BookTurnMath.safe(2f),0f)
        assertEquals(0f,BookTurnMath.safe(-2f),0f)
    }
}
