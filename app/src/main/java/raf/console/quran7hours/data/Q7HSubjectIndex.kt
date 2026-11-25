package raf.console.quran7hours.data

/** References only; never copy translations or an unverified thematic attribution. */
internal data class SubjectAyah(val surah: Int, val ayah: Int)
internal data class SubjectTopic(val source: String, val title: String, val verses: List<SubjectAyah>)

internal object Q7HSubjectIndex {
    const val MAX_BYTES = 2 * 1024 * 1024
    private const val MAX_REFERENCES = 150_000
    private val token = Regex("""([0-9]{1,3}):([0-9]{1,3})(?:[-–—]([0-9]{1,3}))?""")

    /** One reference or an inclusive range within a surah. All numbers are checked. */
    fun references(input: String): List<SubjectAyah> {
        val parts = input.trim().split(Regex("[,;\\s]+"))
        require(parts.isNotEmpty() && parts.all { it.isNotBlank() }) { "Укажите ссылку в формате 2:255 или 2:255–257" }
        val result = LinkedHashSet<SubjectAyah>()
        for (part in parts) {
            val m = token.matchEntire(part) ?: error("Неверная ссылка: $part")
            val s = m.groupValues[1].toInt()
            val first = m.groupValues[2].toInt()
            val last = m.groupValues[3].toIntOrNull() ?: first
            require(first <= last && QuranCatalog.isValidAyah(s, first) && QuranCatalog.isValidAyah(s, last)) {
                "Недопустимый диапазон: $part"
            }
            for (a in first..last) result.add(SubjectAyah(s, a))
        }
        return result.toList()
    }

    /** UTF-8 TSV: source<TAB>topic<TAB>references. Comments start with #. */
    fun parse(input: String): List<SubjectTopic> {
        val groups = LinkedHashMap<Pair<String, String>, LinkedHashSet<SubjectAyah>>()
        var referenceCount = 0
        input.removePrefix("\uFEFF").lineSequence().forEachIndexed { index, raw ->
            val line = raw.trimEnd('\r')
            if (line.isBlank() || line.trimStart().startsWith('#')) return@forEachIndexed
            val cells = line.split('\t', limit = 3)
            require(cells.size == 3 && cells[0].isNotBlank() && cells[1].isNotBlank()) {
                "Строка ${index + 1}: требуются источник, тема и ссылки (через TAB)"
            }
            val refs = try { references(cells[2]) } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("Строка ${index + 1}: ${e.message}", e)
            } catch (e: IllegalStateException) {
                throw IllegalArgumentException("Строка ${index + 1}: ${e.message}", e)
            }
            referenceCount += refs.size
            require(referenceCount <= MAX_REFERENCES) { "Слишком много ссылок в файле" }
            groups.getOrPut(cells[0].trim() to cells[1].trim()) { LinkedHashSet() }.addAll(refs)
        }
        require(groups.isNotEmpty()) { "Файл не содержит тем" }
        return groups.map { (key, refs) -> SubjectTopic(key.first, key.second, refs.toList()) }
    }
}
