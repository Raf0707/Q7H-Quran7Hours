package raf.console.quran7hours.data

import java.util.Locale

/** Only irreplaceable user data belongs in backup files, never downloaded assets. */
internal object Q7HBackupFilePolicy {
    fun allowed(name: String): Boolean {
        if (name.isBlank() || name.startsWith('/') || name.contains('\\') ||
            name.split('/').any { it == ".." || it == "." || it.isEmpty() }) return false
        if (name.startsWith("shared_prefs/")) {
            val file = name.removePrefix("shared_prefs/").lowercase(Locale.ROOT)
            return !file.contains('/') && file.endsWith(".xml") &&
                file != "q7h_install_flow.xml" &&
                !file.startsWith("androidx.work")
        }
        if (name.startsWith("databases/")) {
            val file = name.removePrefix("databases/").lowercase(Locale.ROOT)
            return !file.contains('/') && file.isNotBlank() &&
                !file.startsWith("androidx.work") && !file.startsWith("workdb") &&
                !file.endsWith("-wal") && !file.endsWith("-shm") && !file.endsWith("-journal")
        }
        if (name.startsWith("files/")) {
            val p = name.removePrefix("files/").lowercase(Locale.ROOT)
            // Release packs (604-page WebPs, MP3, tafsir and fonts) can total gigabytes.
            val generated = listOf(".q7h_", "q7h_auto_backups/", "q7h_asset",
                "q7h_resources/", "q7h_tafsir_fonts/", "q7h_night_qpc/",
                "quran/", "assets/", "qpc-v4/", "qpc-v2/", "mushaf/",
                "quran_", "tafsir_azan_ru/", "downloads/", "release_")
            // Do NOT filter by extension: a user's drawing, image attachment, or
            // handwritten annotation can be a PNG/JPEG/WebP and must survive restore.
            // Generated release assets are excluded by explicit directory prefix.
            if (p.isBlank() || generated.any { p.startsWith(it) }) return false
            // Performance audit logs can be regenerated; keep only calculated geometry.
            if (p.startsWith("q7h_smart_ayah_v7/audit_")) return false
            return true
        }
        return false
    }

    /** Older v1–v4 archives accidentally included generated resource-pack files.
     * Verify their hashes for integrity, but NEVER install them as user data. */
    fun legacyGenerated(name: String): Boolean {
        if (name.startsWith('/') || name.contains('\\') ||
            name.split('/').any { it == ".." || it == "." || it.isEmpty() }) return false
        return listOf("files/q7h_resources/", "files/q7h_tafsir_fonts/",
            "files/q7h_night_qpc/", "files/q7h_smart_ayah_v7/audit_")
            .any { name.startsWith(it) }
    }

}
