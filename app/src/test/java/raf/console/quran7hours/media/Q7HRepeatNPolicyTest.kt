package raf.console.quran7hours.media

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class Q7HRepeatNPolicyTest {
    @Test fun countsExactlyNWithAndWithoutHandoff() {
        for (n in 1..1000) for (handoff in listOf(false, true)) {
            var completed = 0
            var total = 0
            var pending = handoff
            do {
                total++
                val replay = q7hRepeatNShouldReplay(completed, n, pending, false)
                if (!pending) completed++
                pending = false
                check(total <= 1001)
            } while (replay)
            assertEquals(n, completed)
            assertEquals(n + if (handoff) 1 else 0, total)
        }
    }
    @Test fun networkFailureDoesNotLoop() {
        for (n in 1..1000) for (handoff in listOf(false,true))
            assertFalse(q7hRepeatNShouldReplay(0, n, handoff, true))
    }
}
