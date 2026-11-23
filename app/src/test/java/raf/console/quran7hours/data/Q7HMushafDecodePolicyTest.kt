package raf.console.quran7hours.data

import org.junit.Assert.assertEquals
import org.junit.Test

class Q7HMushafDecodePolicyTest {
    @Test fun phoneAndUnmeasuredLayoutKeepFormerQuality() {
        assertEquals(1400, Q7HMushafDecodePolicy.targetWidth(0))
        assertEquals(2300, Q7HMushafDecodePolicy.targetHeight(0))
        assertEquals(1400, Q7HMushafDecodePolicy.targetWidth(1080))
        assertEquals(2400, Q7HMushafDecodePolicy.targetHeight(2400))
    }
    @Test fun tabletsDecodeForRealPhysicalPixels() {
        assertEquals(2560, Q7HMushafDecodePolicy.targetWidth(2560))
        assertEquals(3840, Q7HMushafDecodePolicy.targetHeight(3840))
        assertEquals(3200, Q7HMushafDecodePolicy.targetWidth(3200))
    }
    @Test fun abnormalRequestsStayBounded() {
        assertEquals(1400, Q7HMushafDecodePolicy.targetWidth(-1))
        assertEquals(2300, Q7HMushafDecodePolicy.targetHeight(-400))
        assertEquals(4096, Q7HMushafDecodePolicy.targetWidth(Int.MAX_VALUE))
        assertEquals(6144, Q7HMushafDecodePolicy.targetHeight(Int.MAX_VALUE))
    }
}
