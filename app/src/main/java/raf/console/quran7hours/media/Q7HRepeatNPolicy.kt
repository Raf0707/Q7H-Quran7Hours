package raf.console.quran7hours.media

/** The handoff reading is outside the N series. Count only natural ends of
 * recordings started as part of the series; a failed stream terminates N. */
internal fun q7hRepeatNShouldReplay(completedBeforeEnd: Int, target: Int,
    handoff: Boolean, failed: Boolean): Boolean =
    !failed && (handoff || completedBeforeEnd + 1 < target.coerceIn(1, 1000))
