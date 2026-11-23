package raf.console.quran7hours.ui

/** Pixel geometry shared by the reader's independent floating overlays. No Android dependency. */
internal object Q7HOverlayPlacement {
    data class Rect(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left
        val height get() = bottom - top
        fun overlapsX(other: Rect): Boolean = left < other.right && right > other.left
        fun overlapsY(other: Rect, clearance: Int): Boolean =
            top < other.bottom + clearance && bottom > other.top - clearance
    }

    /** Stay within viewport; on collision use the closest feasible side of the player. */
    fun paletteY(hostHeight: Int, paletteHeight: Int, preferredFraction: Float,
                 paletteX: Int, paletteWidth: Int, player: Rect?, gap: Int = 8): Int {
        val travel = (hostHeight - paletteHeight).coerceAtLeast(0)
        val desired = (travel * preferredFraction.coerceIn(0f, 1f)).toInt().coerceIn(0, travel)
        if (player == null || paletteHeight <= 0 || paletteWidth <= 0) return desired
        val palette = Rect(paletteX, desired, paletteX + paletteWidth, desired + paletteHeight)
        if (!palette.overlapsX(player) || !palette.overlapsY(player, gap)) return desired
        val upper = player.top - gap - paletteHeight
        val lower = player.bottom + gap
        val candidates = listOf(upper, lower).filter { it in 0..travel }
        if (candidates.isEmpty()) {
            // Both panels cannot fit simultaneously. Keep the palette inside the
            // viewport; a compact player mode can free space for it.
            return desired
        }
        return candidates.minByOrNull { kotlin.math.abs(it - desired) } ?: desired
    }
}
