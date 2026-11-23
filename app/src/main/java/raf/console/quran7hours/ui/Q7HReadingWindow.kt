package raf.console.quran7hours.ui

/** Request only the current page and a bounded sliding window; cancel on jumps. */
internal object Q7HReadingWindow {
    fun radius(lowRam: Boolean): Int = if (lowRam) 2 else 5

    /** Current first, then nearest neighbours; never scan all 604 pages. */
    fun pages(current: Int, radius: Int): List<Int> {
        if (current !in 1..604) return emptyList()
        val result = ArrayList<Int>(radius * 2 + 1)
        result.add(current)
        for (step in 1..radius.coerceIn(0, 5)) {
            if (current + step <= 604) result.add(current + step)
            if (current - step >= 1) result.add(current - step)
        }
        return result
    }
}
