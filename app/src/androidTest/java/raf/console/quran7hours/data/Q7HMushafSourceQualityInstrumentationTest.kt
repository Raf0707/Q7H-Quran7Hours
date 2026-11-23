package raf.console.quran7hours.data

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Real source-pixel audit. Run after all four Mushaf packs have been installed. */
@RunWith(AndroidJUnit4::class)
class Q7HMushafSourceQualityInstrumentationTest {
    @Test fun sourceAndDecodedPixelsForSmallAndLargeScreens() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val source=MushafStore(context)
        val pages=listOf(1,120,304,604)
        val expectedWidth=2560
        val expectedHeight=3840
        var verified=0
        for (variant in MushafStore.Variant.entries) {
            for (page in pages) {
                val bitmap=source.load(page,variant,expectedWidth,expectedHeight)
                    ?: continue // Uninstalled packs cannot be evaluated offline.
                val frame=source.imageFrame(bitmap)
                assertNotNull("No source dimensions for $variant $page",frame)
                frame!!
                assertTrue(frame.sourceWidth>0 && frame.sourceHeight>0)
                assertTrue(frame.decodedWidth>=minOf(frame.sourceWidth,expectedWidth))
                assertTrue(frame.decodedHeight>=minOf(frame.sourceHeight,expectedHeight))
                Log.i("Q7HQualityAudit", "$variant/$page: source=" +
                    "${frame.sourceWidth}x${frame.sourceHeight}, " +
                    "decoded=${frame.decodedWidth}x${frame.decodedHeight}")
                if (frame.sourceWidth<expectedWidth || frame.sourceHeight<expectedHeight) {
                    Log.w("Q7HQualityAudit", "$variant/$page has fewer source pixels " +
                        "than a 2560x3840 viewport; inspect the actual WebP")
                }
                verified++
            }
        }
        assumeTrue("No Mushaf packs available; install assets before image-quality QA",verified>0)
    }
}
