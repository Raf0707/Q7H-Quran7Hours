package raf.console.quran7hours.data

/** Keep print sharp on high-density tablets while avoiding needlessly huge phone decodes. */
internal object Q7HMushafDecodePolicy {
    private const val MIN_WIDTH = 1400
    private const val MIN_HEIGHT = 2300
    fun targetWidth(viewportPixels: Int): Int = viewportPixels.coerceIn(MIN_WIDTH,4096)
    fun targetHeight(viewportPixels: Int): Int = viewportPixels.coerceIn(MIN_HEIGHT,6144)
}
