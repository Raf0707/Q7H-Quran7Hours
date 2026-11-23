package raf.console.quran7hours.media

import org.junit.Assert.assertEquals
import org.junit.Test

class HadrSeekPolicyRegressionTest {
    @Test fun neverSeeksToEndOfMp3() {
        assertEquals(999L,HadrSeekPolicy.fromFraction(1f,1000))
        assertEquals(999L,HadrSeekPolicy.step(900,300,1000))
        assertEquals(0L,HadrSeekPolicy.step(100,-200,1000))
        assertEquals(0L,HadrSeekPolicy.clampMs(100,-1))
    }
    @Test fun rejectsInvalidFractionsAndOverflow() {
        assertEquals(0L,HadrSeekPolicy.fromFraction(Float.NaN,1000))
        assertEquals(0L,HadrSeekPolicy.fromFraction(Float.POSITIVE_INFINITY,1000))
        assertEquals(0L,HadrSeekPolicy.fromFraction(.5f,0))
        assertEquals(999L,HadrSeekPolicy.step(Long.MAX_VALUE,100,1000))
        assertEquals(0L,HadrSeekPolicy.step(Long.MIN_VALUE,-100,1000))
    }
}
