package raf.console.quran7hours.ui

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import raf.console.quran7hours.data.UserPreferences

/** Running this test does not touch annotations; it restores changed settings. */
@RunWith(AndroidJUnit4::class)
class Q7HReaderPreferencesTest {
    @Test fun smartColorAndPalettePositionPersistInSameBackupPreferences() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = UserPreferences(context)
        val oldColor = prefs.inkSmartDefaultColor
        val oldRgb = prefs.inkSmartCustomColor
        val oldY = prefs.readerQuickPaletteY
        val oldTool = prefs.inkDefaultTool
        try {
            prefs.inkSmartDefaultColor = 0xFF32A4E1L
            prefs.inkSmartCustomColor = 0xFF123456L
            prefs.readerQuickPaletteY = .23f
            prefs.inkDefaultTool = "smart_marker"
            val second = UserPreferences(context)
            assertEquals(0xFF32A4E1L, second.inkSmartDefaultColor)
            assertEquals(0xFF123456L, second.inkSmartCustomColor)
            assertEquals(.23f, second.readerQuickPaletteY, .0001f)
            assertEquals("smart_marker", second.inkDefaultTool)
        } finally {
            prefs.inkSmartDefaultColor = oldColor
            prefs.inkSmartCustomColor = oldRgb
            prefs.readerQuickPaletteY = oldY
            prefs.inkDefaultTool = oldTool
        }
    }
}
