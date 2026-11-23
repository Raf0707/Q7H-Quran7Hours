package raf.console.quran7hours.ui

/** Pure toolbar layout decisions: the ordinary navigation always starts at the bottom. */
internal object Q7HReaderToolbarPlan {
    val ordinaryActions = listOf("panel", "contents", "theme", "layers",
        "bookmark", "tajweed", "goto", "draw")

    // 8 x 48 dp + padding would clip on ordinary 360/393 dp phones.
    fun ordinaryRows(viewportWidthDp: Float): List<List<String>> =
        if (viewportWidthDp < 440f) ordinaryActions.chunked(4) else listOf(ordinaryActions)

    // Alternate full-width toolbar alone retains its explicit top/bottom preference.
    fun anchorsBottom(alternateEnabled: Boolean, layout: String, fullWidthTop: Boolean): Boolean =
        !alternateEnabled || layout != "full_width" || !fullWidthTop
}
