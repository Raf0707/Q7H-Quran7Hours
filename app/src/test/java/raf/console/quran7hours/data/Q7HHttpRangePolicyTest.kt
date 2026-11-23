package raf.console.quran7hours.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Q7HHttpRangePolicyTest {
    @Test fun acceptsOnlyMatchingStartEndAndTotal() {
        assertTrue(Q7HHttpRangePolicy.validPartial(1048576L, 2000000L, "bytes 1048576-1999999/2000000"))
        assertFalse(Q7HHttpRangePolicy.validPartial(1048576L, 2000000L, "bytes 0-1999999/2000000"))
        assertFalse(Q7HHttpRangePolicy.validPartial(1048576L, 2000000L, "bytes 1048576-2000000/2000000"))
        assertFalse(Q7HHttpRangePolicy.validPartial(1048576L, 2000000L, "bytes 1048576-1999999/1999999"))
        assertFalse(Q7HHttpRangePolicy.validPartial(1048576L, 2000000L, "bytes */2000000"))
    }

    @Test fun safeRestartWhenServerIgnoresResumeOrReturns416() {
        assertTrue(Q7HHttpRangePolicy.shouldDiscardPartial(200, 4096))
        assertTrue(Q7HHttpRangePolicy.shouldDiscardPartial(416, 4096))
        assertFalse(Q7HHttpRangePolicy.shouldDiscardPartial(206, 4096))
        assertFalse(Q7HHttpRangePolicy.shouldDiscardPartial(200, 0))
    }
}
