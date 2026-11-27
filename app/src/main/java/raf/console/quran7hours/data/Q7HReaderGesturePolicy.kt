package raf.console.quran7hours.data

/** Reader actions are persisted by stable IDs; never use display labels as keys. */
internal object Q7HReaderGesturePolicy {
    val toolIds = setOf("marker_single", "marker_ruler_single", "pen", "pen_ruler", "smart_marker", "cover", "text", "box", "eraser")
    val actions = setOf("off", "menu", "toggle", "select", "bookmark", "tafsir", "play", "tafsir_play", "palette", "clear", "settings", "cover_word", "cover_ayah", "eraser", "drawing", "controls", "navigation") + toolIds.map { "tool:$it" }
    fun valid(saved: String?, fallback: String) = saved?.takeIf { it in actions } ?: fallback
    fun doubleDispatch(action: String, autoBookmark: Boolean) = if (autoBookmark && action in setOf("toggle", "select")) {
        if (action == "toggle") "toggle_bookmark" else "bookmark"
    } else action
    // Only the original highlight + palette pair has a safe optimistic rollback.
    fun immediateDouble(double: String, triple: String, autoBookmark: Boolean) =
        (double == "toggle" && triple == "palette" && !autoBookmark) || triple == "off"
    // A canceled hold never fires either action; a completed timer supersedes long press.
    fun holdDispatch(long: String, timed: String, released: Boolean, expired: Boolean): String? = when {
        expired && timed != "off" -> timed
        released -> long
        else -> null
    }?.takeUnless { it == "off" }
    fun popupActions(highlighted: Boolean) = listOf("select", "bookmark", "tafsir", "play", "tafsir_play") +
        (if (highlighted) listOf("palette", "clear") else emptyList()) + "settings"
}
