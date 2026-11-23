package raf.console.quran7hours.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import raf.console.quran7hours.data.UserPreferences
import raf.console.quran7hours.data.WordByWordStore

/** Tests preference persistence and verified QPC word mapping. Restores all prior settings. */
@RunWith(AndroidJUnit4::class)
class Q7HPatch9SettingsTest {
    @Test fun threeGestureAssignmentsSurviveRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val p = UserPreferences(context)
        val old = listOf(p.readerDoubleAction, p.readerTripleAction, p.readerLongAction)
        try {
            p.readerDoubleAction = "palette"
            p.readerTripleAction = "toggle"
            p.readerLongAction = "play"
            val after = UserPreferences(context)
            assertEquals("palette", after.readerDoubleAction)
            assertEquals("toggle", after.readerTripleAction)
            assertEquals("play", after.readerLongAction)
        } finally {
            p.readerDoubleAction = old[0]
            p.readerTripleAction = old[1]
            p.readerLongAction = old[2]
        }
    }

    @Test fun dictionaryFontPreferencesSurviveRecreation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val tafsir = TafsirDisplayPreferences(context)
        val diary = HafizDisplayPreferences(context)
        val beforeTafsir = tafsir.value
        val beforeDiary = diary.value
        try {
            tafsir.change { it.copy(dictionarySp=32f,dictionaryTranslationSp=21f,dictionaryLinked=false) }
            diary.change { it.copy(dictionarySp=30f,dictionaryTranslationSp=20f,dictionaryLinked=true) }
            assertEquals(32f,TafsirDisplayPreferences(context).value.dictionarySp,0.001f)
            assertEquals(21f,TafsirDisplayPreferences(context).value.dictionaryTranslationSp,0.001f)
            assertFalse(TafsirDisplayPreferences(context).value.dictionaryLinked)
            assertEquals(30f,HafizDisplayPreferences(context).value.dictionarySp,0.001f)
            assertEquals(20f,HafizDisplayPreferences(context).value.dictionaryTranslationSp,0.001f)
            assertTrue(HafizDisplayPreferences(context).value.dictionaryLinked)
        } finally {
            tafsir.change { beforeTafsir }
            diary.change { beforeDiary }
        }
    }

    @Test fun dictionaryUsesOnlySourceMatchedQpcGlyphs() {
        val word=OriginalQpcPart(1,"\uFC45")
        val ayah=OriginalQpcAyah(listOf(word), listOf(OriginalQpcWordGlyph("الْحَمْدُ",word)))
        val valid=listOf(WordByWordStore.Word(1,"الحمد","хвала"))
        assertEquals(listOf(word),q7hVerifiedDictionaryGlyphs(ayah,valid))
        val invalid=listOf(WordByWordStore.Word(1,"الرحمن","Милостивый"))
        assertNull(q7hVerifiedDictionaryGlyphs(ayah,invalid))
    }
}
