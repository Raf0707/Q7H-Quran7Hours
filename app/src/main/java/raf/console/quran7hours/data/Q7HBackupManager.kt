package raf.console.quran7hours.data

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Back up USER data, not the static Mushaf/fonts/reciter MP3 asset packs. */
internal object Q7HBackupManager {
    private const val TAG = "Q7HBackup"
    private const val VERSION = 6
    private const val MAX_MANIFEST_BYTES = 2L * 1024L * 1024L
    private const val MAX_SINGLE_ENTRY = 64L * 1024L * 1024L
    private const val MAX_TOTAL = 256L * 1024L * 1024L

    private const val MAX_ARCHIVE_BYTES = MAX_TOTAL + 8L * 1024L * 1024L
    private const val PENDING = ".q7h_import_pending.zip"
    private const val ROLLBACK = ".q7h_backup_rollback"
    private fun root(context: Context) = File(context.applicationInfo.dataDir)

    /** Process death may leave cache-only export staging. Active exports are never touched:
     * only files older than 24 hours with known private temporary prefixes are removed.
     * Neither reserve_copy.json in Downloads nor pending/rollback restore journals are touched.
     */
    fun cleanupAbandonedExportCache(context: Context) {
        val cutoff = System.currentTimeMillis() - 24L * 60L * 60L * 1000L
        context.cacheDir.listFiles()?.forEach { file ->
            if ((file.name.startsWith("q7h_export_") || file.name.startsWith("q7h_reserve_")) &&
                file.lastModified() > 0 && file.lastModified() < cutoff) {
                runCatching { file.deleteRecursively() }
            }
        }
    }
    private fun sha(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256")
        .digest(bytes).joinToString("") { "%02x".format(it) }
    private fun sha(file: File): String = MessageDigest.getInstance("SHA-256").let { digest ->
        FileInputStream(file).use { input ->
            val buffer=ByteArray(16*1024)
            while(true) { val n=input.read(buffer);if(n<0)break;digest.update(buffer,0,n) }
        }
        digest.digest().joinToString("") { "%02x".format(it) }
    }
    private fun allowed(name: String) = Q7HBackupFilePolicy.allowed(name)
    private fun walk(dir: File): Sequence<File> = sequence {
        dir.listFiles()?.forEach { file ->
            if(file.isDirectory) yieldAll(walk(file)) else if(file.isFile) yield(file)
        }
    }
    /** Snapshot one database into stable staging. The API 27-29 SQLite engine cannot
     * execute VACUUM INTO (it needs SQLite 3.27+), so older devices copy the main DB
     * AND its WAL under an exclusive transaction to prevent concurrent writers.
     */
    private fun dbSnapshot(source:File,out:File) {
        if(!source.exists()) return
        out.parentFile?.mkdirs()
        val header=source.inputStream().use { input ->
            val bytes=ByteArray(16)
            input.read(bytes)==16 && String(bytes,Charsets.US_ASCII).startsWith("SQLite format 3")
        }
        if(!header) {source.copyTo(out,overwrite=true);return}
        val probe=SQLiteDatabase.openDatabase(source.absolutePath,null,SQLiteDatabase.OPEN_READONLY)
        val supportsVacuum=try {
            probe.rawQuery("SELECT sqlite_version()",null).use { c ->
                if (!c.moveToFirst()) false else {
                    val parts=c.getString(0).split('.').mapNotNull(String::toIntOrNull)
                    parts.size>=2 && (parts[0]>3 || parts[0]==3 && parts[1]>=27)
                }
            }
        } finally {probe.close()}
        if(supportsVacuum) {
            // The engine's own backup command includes committed WAL data.
            out.delete()
            val sqlPath=out.absolutePath.replace("'","''")
            val db=SQLiteDatabase.openDatabase(source.absolutePath,null,SQLiteDatabase.OPEN_READONLY)
            try {db.execSQL("VACUUM INTO '$sqlPath'")} finally {db.close()}
        } else {
            // BEGIN EXCLUSIVE/SQLite's write lock blocks other writers during both copies.
            // On WAL databases a .db file WITHOUT the matching -wal is NOT a complete snapshot.
            val db=SQLiteDatabase.openDatabase(source.absolutePath,null,SQLiteDatabase.OPEN_READWRITE)
            db.beginTransaction()
            try {
                source.copyTo(out,overwrite=true)
                val wal=File(source.absolutePath+"-wal")
                val outWal=File(out.absolutePath+"-wal")
                if (wal.isFile && wal.length()>0) wal.copyTo(outWal,overwrite=true)
                else outWal.delete()
            } finally {db.endTransaction();db.close()}
        }
    }
    /** WAL copies are accepted only when created inside a verified v6 snapshot. */
    private fun safeSnapshotWal(name:String):Boolean =
        name.startsWith("databases/") && name.endsWith("-wal") &&
            allowed(name.removeSuffix("-wal"))
    private fun sourceFiles(context:Context, stage:File): List<Pair<String,File>> {
        val app=root(context)
        val collected=mutableListOf<Pair<String,File>>()
        for(category in listOf("shared_prefs","databases","files")) {
            val folder=File(app,category)
            for(file in walk(folder)) {
                val relative="$category/${file.relativeTo(folder).invariantSeparatorsPath}"
                if(!allowed(relative))continue
                if(file.length()>MAX_SINGLE_ENTRY) throw IllegalStateException("Слишком большой пользовательский файл: $relative")
                val snapshot=File(stage,relative)
                snapshot.parentFile?.mkdirs()
                if(category=="shared_prefs") {
                    // .apply() writes asynchronously; an explicit commit drains the
                    // preferences' current in-memory generation before copying XML.
                    val name=file.name.removeSuffix(".xml")
                    check(context.getSharedPreferences(name,Context.MODE_PRIVATE)
                        .edit().commit()) { "Не удалось сохранить настройки: $name" }
                }
                if(category=="databases") dbSnapshot(file,snapshot)
                else file.copyTo(snapshot,overwrite=true)
                if (snapshot.length()>MAX_SINGLE_ENTRY) throw IllegalStateException("Снимок базы слишком большой: $relative")
                // Every ZIP entry uses its own frozen snapshot, never a live prefs XML.
                collected.add(relative to snapshot)
                if(category=="databases") {
                    val copiedWal=File(snapshot.absolutePath+"-wal")
                    if(copiedWal.isFile && copiedWal.length()>0) {
                        if(copiedWal.length()>MAX_SINGLE_ENTRY) throw IllegalStateException("Журнал базы слишком большой: $relative-wal")
                        collected.add("$relative-wal" to copiedWal)
                    }
                }
            }
        }
        return collected
    }
    @Synchronized
    fun export(context:Context, automatic:Boolean = false, keepAutomatic:Int = 5): Uri {
        val stage=File(context.cacheDir,"q7h_export_${System.nanoTime()}").apply{mkdirs()}
        try {
            val entries=sourceFiles(context,stage)
            if(entries.sumOf { it.second.length() }>MAX_TOTAL)
                error("Объём пользовательских данных превышает допустимый размер копии")
            val temp=File(stage,"backup.zip")
            val manifest=JSONObject().put("format","Quran7Hours-user-backup")
                .put("version",VERSION).put("created_at",System.currentTimeMillis())
                .put("snapshot_mode", "complete")
                // The actual data is stored in verified Room DB and SharedPreferences
                // snapshots. These keys document exactly which newer settings are
                // recovered without duplicating secrets or user notes in the manifest.
                .put("features", JSONArray().apply {
                    listOf("colored_page_bookmarks", "custom_functional_bookmark_icons",
                        "ayah_bookmark_categories", "ayah_bookmark_destination",
                        "tafsir_and_hafiz_notes", "tafsir_display_settings",
                        "qpc_and_tajweed_settings", "player_modes_and_range_settings",
                        "separate_audio_player", "hadr_settings", "page_ink_annotations",
                        "backup_automation_preferences", "reader_navigation_preferences",
                        "bottom_navigation_enabled_layout_alignment_and_button_orders",
                        "ink_palette_room_v2_custom_colors_purposes_and_positions",
                        "tajweed_pinned_palette_row",
                        "ink_ruler_tools_default_tool_and_tool_order",
                        "ink_stroke_selection_and_size",
                        "mushaf_floating_toolbar_x_y_and_full_width_edge",
                        "ink_toolbar_collapse_state_presets_and_movable_square",
                        "ink_double_tap_square_and_long_press_compact_preferences",
                        "smart_ayah_marker_and_tap_preference",
                        "ink_draft_autosave_and_back_exit_prompt",
                        "smart_marker_radius_and_border_style",
                        "smart_marker_independent_add_remove_gestures",
                        "smart_marker_hold_countdown_seconds_and_position",
                        "ink_palette_compact_tajweed_neutral_and_user_colors",
                        "smart_ayah_annotation_identity_for_selective_erasing",
                        "person_selected_reciters_and_custom_playback_order")
                        .forEach { put(it) }
                })
            val files=JSONArray()
            ZipOutputStream(FileOutputStream(temp)).use { output ->
                for((path,file) in entries) {
                    val hash=sha(file)
                    files.put(JSONObject().put("path",path).put("bytes",file.length()).put("sha256",hash))
                    output.putNextEntry(ZipEntry(path))
                    FileInputStream(file).use { it.copyTo(output) }
                    output.closeEntry()
                }
                output.putNextEntry(ZipEntry("manifest.json"))
                output.write(manifest.put("files",files).toString(2).toByteArray(Charsets.UTF_8))
                output.closeEntry()
            }
            return Q7HReserveCopy.write(context,temp)
        } finally { stage.deleteRecursively() }
    }

    /** Rotate only app-generated automatic files; never delete manual backups. */
    private fun pruneAutoBackups(context: Context, limit: Int) {
        if (Build.VERSION.SDK_INT < 29) return
        try {
            val resolver=context.contentResolver
            val items=mutableListOf<Triple<Long,Long,String>>()
            val columns=arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DATE_ADDED,
                MediaStore.Downloads.DISPLAY_NAME)
            resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, columns,
                "${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                arrayOf("Quran7Hours_Auto_%.zip", "%Quran7Hours%"),null)?.use { cursor ->
                val idCol=cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val dateCol=cursor.getColumnIndexOrThrow(MediaStore.Downloads.DATE_ADDED)
                val nameCol=cursor.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                while(cursor.moveToNext()) {
                    val title=cursor.getString(nameCol).orEmpty()
                    if (title.startsWith("Quran7Hours_Auto_") && title.endsWith(".zip")) {
                        items += Triple(cursor.getLong(idCol),cursor.getLong(dateCol),title)
                    }
                }
            }
            items.sortedWith(compareByDescending<Triple<Long,Long,String>> { it.second }
                .thenByDescending { it.first }).drop(limit).forEach { row ->
                val url=android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,row.first)
                resolver.delete(url,null,null)
            }
        } catch(e:Exception) { Log.w(TAG,"Auto-backup cleanup skipped",e) }
    }
    fun hasPendingImport(context:Context):Boolean = File(context.filesDir,PENDING).exists()
    fun share(context: Context, uri: Uri) {
        // Uri.fromFile cannot be shared on Android 7+: use a grantable content URI.
        val shareUri = if (uri.scheme == "file") {
            androidx.core.content.FileProvider.getUriForFile(context,
                "${context.packageName}.backupfileprovider",
                File(requireNotNull(uri.path)))
        } else uri
        val intent=Intent(Intent.ACTION_SEND).apply {
            type="application/json"
            putExtra(Intent.EXTRA_STREAM,shareUri)
            clipData=android.content.ClipData.newUri(context.contentResolver,"Quran7Hours Backup",shareUri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent,"Сохранить резервную копию"))
    }
    /** Validate everything BEFORE scheduling a restore, without touching existing data. */
    private fun verify(zip:File): List<String> = ZipFile(zip).use { archive ->
        val manifest=archive.getEntry("manifest.json") ?: error("Нет manifest.json")
        require(manifest.size in 1..MAX_MANIFEST_BYTES) { "Повреждённый манифест копии" }
        val raw=archive.getInputStream(manifest).use { input ->
            val bytes=ByteArrayOutputStream()
            val buffer=ByteArray(8192)
            while (true) {
                val n=input.read(buffer)
                if (n < 0) break
                require(bytes.size().toLong()+n<=MAX_MANIFEST_BYTES) { "Манифест слишком большой" }
                bytes.write(buffer,0,n)
            }
            bytes.toByteArray()
        }
        val data=JSONObject(String(raw,Charsets.UTF_8))
        require(data.optString("format")=="Quran7Hours-user-backup" && data.optInt("version") in 1..VERSION) {
            "Неподдерживаемый формат резервной копии"
        }
        val files=data.getJSONArray("files")
        require(files.length() <= 100_000) { "Слишком много файлов в копии" }
        val expected=linkedSetOf<String>()
        var total=0L
        for(i in 0 until files.length()) {
            val item=files.getJSONObject(i)
            val path=item.getString("path")
            // Old backups might contain generated pack files. Validate those
            // entries, but do not copy them into private user storage.
            val accepted = allowed(path) ||
                (data.optInt("version") >= 6 && safeSnapshotWal(path)) ||
                (data.optInt("version") < 5 && Q7HBackupFilePolicy.legacyGenerated(path))
            require(path.length <= 1024 && accepted && expected.add(path)) {
                "Недопустимый или повторяющийся файл: $path"
            }
            val entry=archive.getEntry(path) ?: error("Нет файла $path")
            require(!entry.isDirectory && entry.size in 0..MAX_SINGLE_ENTRY) { "Недопустимый размер: $path" }
            total+=entry.size
            require(total<=MAX_TOTAL) { "Архив слишком большой" }
            val digest=MessageDigest.getInstance("SHA-256")
            archive.getInputStream(entry).use { input ->
                val buffer=ByteArray(16384)
                while(true) {val n=input.read(buffer);if(n<0)break;digest.update(buffer,0,n)}
            }
            val hash=digest.digest().joinToString("") { "%02x".format(it) }
            require(hash.equals(item.getString("sha256"),true) && entry.size==item.getLong("bytes")) {
                "Не совпадает контрольная сумма: $path"
            }
        }
        // Reject a WAL file that has no corresponding base database in the snapshot.
        require(expected.filter(::safeSnapshotWal).all { it.removeSuffix("-wal") in expected }) {
            "Резервная копия содержит WAL без основного файла базы данных"
        }
        val entryNames=archive.entries().asSequence().filter{!it.isDirectory}.map{it.name}.toList()
        require(entryNames.size == entryNames.toSet().size && entryNames.all {
            it=="manifest.json" || it in expected
        }) { "Архив содержит посторонние или повторяющиеся файлы" }
        expected.filter { allowed(it) || (data.optInt("version")>=6 && safeSnapshotWal(it)) }
    }
    fun stageImport(context:Context,uri:Uri): Int {
        val target=File(context.filesDir,PENDING)
        val temp=File(context.filesDir,"${PENDING}.tmp")
        try {
            Q7HReserveCopy.decode(context,uri,temp)
            val names=verify(temp)
            if(target.exists())target.delete()
            require(temp.renameTo(target)) { "Не удалось подготовить импорт" }
            return names.size
        } finally {temp.delete()}
    }
    /** Roll back an interrupted multi-file import before opening ANY preferences/Room dbs.
     * The journal is persisted only after all old contents have been copied.
     */
    fun hasUnfinishedRollback(context: Context): Boolean =
        File(context.filesDir, "$ROLLBACK/journal.json").isFile

    private fun recoverRollback(context: Context) {
        val rollback=File(context.filesDir,ROLLBACK)
        if(!rollback.exists()) return
        val journal=File(rollback,"journal.json")
        if(!journal.isFile) {
            // Crashed during rollback snapshot preparation, before any user file was changed.
            rollback.deleteRecursively()
            return
        }
        val manifest=JSONObject(journal.readText(Charsets.UTF_8))
        val touched=manifest.getJSONArray("touched")
        val previous=manifest.getJSONArray("old")
        val oldNames=HashSet<String>()
        for (i in 0 until previous.length()) oldNames.add(previous.getString(i))
        val base=root(context)
        for (i in 0 until touched.length()) {
            val relative=touched.getString(i)
            // The journal is app-generated, but still treat it as untrusted input.
            val valid=allowed(relative) || relative.startsWith("databases/") &&
                listOf("-wal","-shm","-journal").any { suffix ->
                    relative.endsWith(suffix) && allowed(relative.removeSuffix(suffix))
                }
            require(valid) { "Неверная запись журнала восстановления: $relative" }
            val destination=File(base,relative)
            val original=File(rollback,relative)
            if(relative in oldNames) {
                require(original.isFile) { "Отсутствует файл отката: $relative" }
                destination.parentFile?.mkdirs()
                original.copyTo(destination,overwrite=true)
            } else if(destination.exists()) {
                check(destination.delete()) { "Не удалось удалить файл незавершённого импорта: $relative" }
            }
        }
        check(rollback.deleteRecursively()) { "Не удалось очистить журнал отката" }
    }

    /** Call before setContent(), while none of the app databases or preferences are open. */
    @Synchronized fun applyPendingRestore(context:Context): Boolean {
        recoverRollback(context)
        val pending=File(context.filesDir,PENDING)
        if(!pending.isFile) return false
        val names=try { verify(pending) } catch (error:Throwable) {
            pending.delete()
            throw error
        }
        val fullSnapshot=ZipFile(pending).use { archive ->
            val entry=archive.getEntry("manifest.json")
            val meta=JSONObject(archive.getInputStream(entry).bufferedReader(Charsets.UTF_8).use { it.readText() })
            meta.optInt("version")>=5 && meta.optString("snapshot_mode")=="complete"
        }
        val app=root(context)
        val stage=File(context.filesDir,".q7h_restore_stage")
        val rollback=File(context.filesDir,ROLLBACK)
        stage.deleteRecursively();rollback.deleteRecursively()
        stage.mkdirs();rollback.mkdirs()
        var journalPublished=false
        try {
            ZipFile(pending).use { zip ->
                names.forEach { name ->
                    val dest=File(stage,name);dest.parentFile?.mkdirs()
                    zip.getInputStream(zip.getEntry(name)).use { source ->
                        FileOutputStream(dest).use { output -> source.copyTo(output) }
                    }
                }
            }
            val present=names.toHashSet()
            val oldAllowed=listOf("shared_prefs","databases","files").flatMap { category ->
                val folder=File(app,category)
                walk(folder).map { "$category/${it.relativeTo(folder).invariantSeparatorsPath}" }
                    .filter(::allowed).toList()
            }
            val stale=if(fullSnapshot) oldAllowed.filter { it !in present } else emptyList()
            val touched=(stale+names).toMutableSet()
            val oldIncluded=oldAllowed.filter { it in touched }.toMutableSet()
            val dbFiles=(stale+names).filter { it.startsWith("databases/") &&
                !it.endsWith("-wal") && !it.endsWith("-shm") && !it.endsWith("-journal") }
            for (db in dbFiles) for (suffix in listOf("-wal","-shm","-journal")) {
                val sidecar="$db$suffix"
                touched.add(sidecar)
                if(File(app,sidecar).isFile) oldIncluded.add(sidecar)
            }
            // Entire rollback is staged and verified BEFORE we touch a destination.
            for (relative in oldIncluded) {
                val origin=File(app,relative)
                val save=File(rollback,relative)
                save.parentFile?.mkdirs()
                origin.copyTo(save,overwrite=true)
            }
            val journal=JSONObject().put("version",1)
                .put("touched", JSONArray().apply { touched.sorted().forEach { put(it) } })
                .put("old", JSONArray().apply { oldIncluded.sorted().forEach { put(it) } })
            val temp=File(rollback,"journal.json.tmp")
            temp.writeText(journal.toString(),Charsets.UTF_8)
            check(temp.renameTo(File(rollback,"journal.json"))) { "Не удалось записать журнал отката" }
            journalPublished=true
            for (relative in stale) {
                val destination=File(app,relative)
                if(destination.exists()) check(destination.delete()) { "Не удалось очистить $relative" }
            }
            // Sidecars must be removed BEFORE replacing a SQLite database file.
            for (db in dbFiles) for (suffix in listOf("-wal","-shm","-journal")) {
                val sidecar=File(app,db+suffix)
                if(sidecar.exists()) check(sidecar.delete()) { "Не удалось закрыть журнал SQLite: $sidecar" }
            }
            // Restore the main database before its paired -wal, never the inverse.
            for (relative in names.sortedBy { it.endsWith("-wal") }) {
                val src=File(stage,relative)
                val dest=File(app,relative)
                dest.parentFile?.mkdirs()
                src.copyTo(dest,overwrite=true)
            }
            // Commit: leave the imported user data in place even if cleaning temp crashes.
            check(File(rollback,"journal.json").delete()) { "Не удалось подтвердить импорт" }
            pending.delete()
            rollback.deleteRecursively()
            return true
        } catch (failure: Throwable) {
            Log.e(TAG,"Restore failed; reverting journalled user data",failure)
            if(journalPublished) {
                try { recoverRollback(context) }
                catch (rollbackFailure: Throwable) {
                    Log.e(TAG,"Rollback is incomplete; journal must be preserved",rollbackFailure)
                    throw IllegalStateException("Не удалось откатить незавершённый импорт. Не очищайте данные приложения; журнал сохранён.", rollbackFailure)
                }
            }
            pending.delete()
            throw failure
        } finally { stage.deleteRecursively() }
    }
}
