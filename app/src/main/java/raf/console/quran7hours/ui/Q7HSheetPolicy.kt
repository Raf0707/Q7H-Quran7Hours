package raf.console.quran7hours.ui

enum class SheetSection { AUDIO, TAFSIR, HAFIZ, TAJWEED, SETTINGS }

internal fun SheetSection.title(): String = when(this) {
    SheetSection.AUDIO -> "Аудио"
    SheetSection.TAFSIR -> "Тафсир"
    SheetSection.HAFIZ -> "Дневник хафиза"
    SheetSection.TAJWEED -> "Таджвид"
    SheetSection.SETTINGS -> "Настройки"
}

internal data class Q7HVisibleSections(val audio:Boolean=true,val tafsir:Boolean=true,
    val hafiz:Boolean=true,val tajweed:Boolean=true) {
    fun includes(section: SheetSection):Boolean = when(section) {
        SheetSection.AUDIO -> audio
        SheetSection.TAFSIR -> tafsir
        SheetSection.HAFIZ -> hafiz
        SheetSection.TAJWEED -> tajweed
        SheetSection.SETTINGS -> true
    }
}

internal object Q7HSheetPolicy {
    fun order(saved: String?): List<SheetSection> {
        val known=saved.orEmpty().split(',').mapNotNull { name ->
            SheetSection.entries.firstOrNull { it.name==name }
        }.distinct()
        return known + SheetSection.entries.filterNot { it in known }
    }
    fun visible(order: List<SheetSection>, visibility: Q7HVisibleSections): List<SheetSection> =
        order.filter(visibility::includes)
    fun opening(last: SheetSection, fixed: SheetSection?, order: List<SheetSection>,
        visibility: Q7HVisibleSections): SheetSection =
        (fixed ?: last).takeIf(visibility::includes) ?: visible(order,visibility).firstOrNull()
            ?: SheetSection.SETTINGS
}
