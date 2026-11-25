package raf.console.quran7hours.media

import org.junit.Assert.assertEquals
import org.junit.Test

class Q7HPersonEntryTest {
    @Test fun completedFirstReciterIsNotRepeated() {
        assertEquals(1, q7hPersonEntryStartIndex(listOf("first", "second"), "first", false))
    }
    @Test fun otherReciterDoesNotSkipAnySelectedVoice() {
        assertEquals(0, q7hPersonEntryStartIndex(listOf("first", "second", "shatri"), "shatri", false))
        assertEquals(0, q7hPersonEntryStartIndex(listOf("first", "second"), "not_selected", false))
    }
    @Test fun singleMatchingReciterCompletesTheQueue() {
        val order = listOf("first")
        assertEquals(null, order.getOrNull(q7hPersonEntryStartIndex(order, "first", false)))
    }
    @Test fun emptyQueueHasNoNextReciter() {
        val order = emptyList<String>()
        assertEquals(null, order.getOrNull(q7hPersonEntryStartIndex(order, "first", false)))
    }
    @Test fun failedReadingDoesNotCountAsCompletedFirstReciter() {
        assertEquals(0, q7hPersonEntryStartIndex(listOf("first", "second"), "first", true))
    }
}
