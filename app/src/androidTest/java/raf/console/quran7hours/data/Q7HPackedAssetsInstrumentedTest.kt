package raf.console.quran7hours.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Run after installing assets-v3; will skip if the install has not completed yet. */
@RunWith(AndroidJUnit4::class)
class Q7HPackedAssetsInstrumentedTest {
    @Test fun allFourModesAndTheQpcIndexAreReadable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue("Download assets-v3 first", AssetPackManager(context).ready())
        val resources = listOf(
            "Quran_Classic_Light/001.webp", "Quran_Tajweed_Light/001.webp",
            "quran/qpc-v4/fonts/v2/p1.ttf", "quran/qpc-v4/fonts/v4/p1.ttf",
            "quran/qpc-v4/verse_page_index_q7h.json",
            "tafsir_azan_ru/001.json", "word_by_word/001.json"
        )
        for (path in resources) {
            Q7HAssetIO.open(context, path).use { assertTrue("Empty resource $path", it.read() != -1) }
        }
        assertTrue(AssetPackManager.audioFile(context).isFile)
    }
}
