package raf.console.quran7hours.ui

import raf.console.quran7hours.data.InkStroke

/** Persisted as ordinary ink records; no DB migration or changes to the Mushaf. */
internal object Q7HSmartCover {
    const val TOOL = "smart_cover"
    fun wordTag(surah: Int, ayah: Int, page: Int, position: Int) =
        "cover:word:$surah:$ayah:$page:$position"
    fun ayahTag(surah: Int, ayah: Int, page: Int) = "cover:ayah:$surah:$ayah:$page"

    fun belongs(stroke: InkStroke, surah: Int, ayah: Int, page: Int): Boolean =
        stroke.tool == TOOL && (stroke.text == ayahTag(surah,ayah,page) ||
            stroke.text.startsWith("cover:word:$surah:$ayah:$page:"))

    fun toggleWord(before: List<InkStroke>, word: InkStroke): List<InkStroke> {
        val parts=word.text.split(':')
        if (word.tool!=TOOL || parts.size!=6 || parts[0]!="cover" || parts[1]!="word") return before
        val surah=parts[2].toIntOrNull() ?: return before
        val ayah=parts[3].toIntOrNull() ?: return before
        val page=parts[4].toIntOrNull() ?: return before
        if (before.any { it.tool==TOOL && it.text==ayahTag(surah,ayah,page) }) return before
        return if (before.any { it.tool==TOOL && it.text==word.text })
            before.filterNot { it.tool==TOOL && it.text==word.text }
        else before+word
    }

    /** Double tap replaces individual word masks with a whole-ayah mask;
     * repeating it reveals the ayah, including formerly hidden words. */
    fun toggleAyah(before: List<InkStroke>, masks: List<InkStroke>, surah: Int,
        ayah: Int, page: Int, reveal: Boolean): List<InkStroke> {
        if (masks.isEmpty()) return before
        val rest=before.filterNot { belongs(it,surah,ayah,page) }
        return if (reveal) rest else rest+masks
    }
}
