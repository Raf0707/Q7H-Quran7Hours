package raf.console.quran7hours.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Q7HSubjectIndexTest {
    @Test fun referencesAreValidatedAndExpanded() {
        assertEquals(listOf(SubjectAyah(1,6), SubjectAyah(1,7), SubjectAyah(2,255)),
            Q7HSubjectIndex.references("1:6–7; 2:255; 1:7"))
        listOf("0:1", "115:1", "1:8", "2:256-255", "114:0", "2:1-287", "1", "2:1.5", "").forEach {
            assertTrue(runCatching { Q7HSubjectIndex.references(it) }.isFailure)
        }
    }
    @Test fun everyCanonicalAyahCanBeImported() {
        var count = 0
        for (surah in 1..114) {
            val refs = Q7HSubjectIndex.references("$surah:1-${QuranCatalog.ayahCounts[surah-1]}")
            assertEquals(QuranCatalog.ayahCounts[surah-1], refs.size)
            assertEquals(SubjectAyah(surah,1), refs.first())
            count += refs.size
        }
        assertEquals(6236,count)
    }
    @Test fun sameSourceAndTopicMergeWithoutLosingOtherSources() {
        val parsed = Q7HSubjectIndex.parse("\uFEFF# Header\nA\tТема\t1:1–2\nA\tТема\t1:2; 2:1\nB\tТема\t3:1")
        assertEquals(2,parsed.size)
        assertEquals(listOf(SubjectAyah(1,1),SubjectAyah(1,2),SubjectAyah(2,1)), parsed[0].verses)
        assertEquals("B",parsed[1].source)
        assertTrue(runCatching { Q7HSubjectIndex.parse("A\tТема\t114:7") }.isFailure)
        assertTrue(runCatching { Q7HSubjectIndex.parse("A\tТема") }.isFailure)
    }
    @Test fun colorsBeforeAllFunctionalTypesEvenWithLateIds() {
        fun type(id: Long, icon: String) = BookmarkType(id,"$id","",0,icon,false)
        val input = listOf(type(1,"bookmark"),type(2,"star"),type(3,"bookmark"),type(4,"dua_hands"),type(5,"bookmark"))
        assertEquals(listOf(1L,3L,5L,2L,4L),q7hOrderedBookmarkTypes(input).map { it.id })
        for (i in 0..100) {
            val shuffled = input.shuffled(kotlin.random.Random(i))
            assertEquals(listOf(1L,3L,5L,2L,4L),q7hOrderedBookmarkTypes(shuffled).map { it.id })
        }
    }
}
