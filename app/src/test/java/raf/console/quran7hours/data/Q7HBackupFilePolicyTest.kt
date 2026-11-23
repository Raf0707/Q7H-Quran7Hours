package raf.console.quran7hours.data

import org.junit.Assert.*
import org.junit.Test

class Q7HBackupFilePolicyTest {
    @Test fun staticReleaseAssetsAreNotBackedUp() {
        assertFalse(Q7HBackupFilePolicy.allowed("files/q7h_resources/assets-v3/.q7h_packs/fonts.q7p"))
        assertFalse(Q7HBackupFilePolicy.allowed("files/q7h_resources/assets-v3/quran/quran_7_hours.mp3"))
        assertFalse(Q7HBackupFilePolicy.allowed("files/q7h_tafsir_fonts/extra.ttf"))
    }
    @Test fun legitimateNotesAndSettingsRemainBackedUp() {
        assertTrue(Q7HBackupFilePolicy.allowed("files/user_ink/page-001.webp"))
        assertTrue(Q7HBackupFilePolicy.allowed("files/drawings/ayah-7.png"))
        assertTrue(Q7HBackupFilePolicy.allowed("shared_prefs/q7h_user_preferences.xml"))
        assertTrue(Q7HBackupFilePolicy.allowed("databases/q7h_learning_room.db"))
    }
    @Test fun traversalAndAutomationFilesAreExcluded() {
        assertFalse(Q7HBackupFilePolicy.allowed("files/../user_ink/001.webp"))
        assertFalse(Q7HBackupFilePolicy.allowed("shared_prefs/q7h_install_flow.xml"))
        assertFalse(Q7HBackupFilePolicy.allowed("databases/androidx.work.workdb"))
    }
}
