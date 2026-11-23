package raf.console.quran7hours.ui

import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.os.Environment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Screenshot smoke tests to execute on EACH configured AVD (compact / phone /
 * mini tablet / tablet) in portrait and landscape. They do not claim that a
 * screenshot is visually approved; inspect saved images for clipping and blur.
 */
@RunWith(AndroidJUnit4::class)
class Q7HScreenSmokeInstrumentationTest {
    @Test fun mainWindowRendersInBothOrientations() {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val context=instrumentation.targetContext
        val activity=instrumentation.startActivitySync(
            Intent(context,MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        try {
            instrumentation.waitForIdleSync()
            assertTrue(activity.window.decorView.width > 0)
            assertTrue(activity.window.decorView.height > 0)
            capture("portrait")
            instrumentation.runOnMainSync {
                activity.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            instrumentation.waitForIdleSync()
            assertTrue(activity.window.decorView.width > 0)
            capture("landscape")
        } finally {
            instrumentation.runOnMainSync {
                activity.requestedOrientation=ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                activity.finish()
            }
        }
    }

    private fun capture(orientation:String) {
        val instrumentation=InstrumentationRegistry.getInstrumentation()
        val output=instrumentation.targetContext
            .getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: return
        val screenshot=instrumentation.uiAutomation.takeScreenshot()
            ?: error("Emulator returned no screenshot")
        try {
            val size="${screenshot.width}x${screenshot.height}"
            val dest=File(output,"q7h_qa_${orientation}_${size}.png")
            dest.outputStream().use { stream ->
                check(screenshot.compress(Bitmap.CompressFormat.PNG,100,stream))
            }
        } finally { screenshot.recycle() }
    }
}
