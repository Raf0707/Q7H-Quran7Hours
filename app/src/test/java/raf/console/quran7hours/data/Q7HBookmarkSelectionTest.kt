package raf.console.quran7hours.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Q7HBookmarkSelectionTest {
    private val red = BookmarkType(1,"Красный","",1,"bookmark",false)
    private val dua = BookmarkType(2,"Дуа из Корана","",2,"dua_hands",false)
    private val custom = BookmarkType(3,"Моя","",3,"star",true)
    private val marks = listOf(LearningBookmark(11,537,1,red),LearningBookmark(12,537,2,dua),
        LearningBookmark(13,544,3,custom),LearningBookmark(14,568,2,dua))
    @Test fun oneRowForEachPage() {
        assertEquals(listOf(537,544,568),q7hPageBookmarkGroups(marks,emptySet(),false).map{it.first().page})
    }
    @Test fun filteringRetainsAllMarksOfMatchingPage() {
        assertEquals(listOf(listOf(11L,12L),listOf(14L)),
            q7hPageBookmarkGroups(marks,setOf(2),false).map{it.map{m->m.id}})
        assertEquals(listOf(544,537),q7hPageBookmarkGroups(marks,setOf(1,3),true).map{it.first().page})
        assertTrue(q7hPageBookmarkGroups(marks,setOf(99),false).isEmpty())
    }
    @Test fun stablePrimaryAndFallback() {
        assertEquals(2L,q7hPrimaryBookmarkId(listOf(2,1),2))
        assertEquals(1L,q7hPrimaryBookmarkId(listOf(2,1),9))
        assertEquals(null,q7hPrimaryBookmarkId(emptyList(),9))
    }
    @Test fun legacyUntypedBookmarksAreVisibleOnlyWithoutFilter() {
        assertTrue(q7hMatchesBookmarkFilter(emptyList(),emptySet()))
        assertFalse(q7hMatchesBookmarkFilter(emptyList(),setOf(2)))
    }
}
