package raf.console.quran7hours.data

import android.content.Context
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipFile

/** Run on a disposable emulator, not a production profile with personal notes. */
@RunWith(AndroidJUnit4::class)
class Q7HBackupInstrumentationTest {
    @Test fun exportedBackupContainsSettingsAndExcludesDownloadedPacks() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="q7h_release_qa_probe"
        val prefs=context.getSharedPreferences(name,Context.MODE_PRIVATE)
        assertTrue(prefs.edit().putString("round_trip_key", "retained_value_123").commit())
        var uri:Uri?=null
        val temp=File(context.cacheDir,"q7h_release_qa_export.zip")
        try {
            uri=Q7HBackupManager.export(context,automatic=true,keepAutomatic=20)
            context.contentResolver.openInputStream(uri)?.use { source ->
                temp.outputStream().use { source.copyTo(it) }
            } ?: error("Unable to read exported backup")
            ZipFile(temp).use { zip ->
                val files=zip.entries().asSequence().map { it.name }.toSet()
                assertTrue(files.contains("manifest.json"))
                assertTrue(files.contains("shared_prefs/$name.xml"))
                assertFalse(files.any { it.startsWith("files/q7h_resources/") })
                assertFalse(files.any { it.startsWith("files/q7h_tafsir_fonts/") })
                assertTrue(zip.getInputStream(zip.getEntry("shared_prefs/$name.xml"))
                    .bufferedReader().use { it.readText() }.contains("retained_value_123"))
            }
            assertTrue(Q7HBackupManager.stageImport(context,Uri.fromFile(temp)) > 0)
            assertTrue(Q7HBackupManager.hasPendingImport(context))
        } finally {
            File(context.filesDir,".q7h_import_pending.zip").delete()
            prefs.edit().clear().commit()
            File(context.applicationInfo.dataDir,"shared_prefs/$name.xml").delete()
            temp.delete()
            uri?.let { saved ->
                if (saved.scheme=="file") saved.path?.let { File(it).delete() }
                else context.contentResolver.delete(saved,null,null)
            }
        }
    }
}
