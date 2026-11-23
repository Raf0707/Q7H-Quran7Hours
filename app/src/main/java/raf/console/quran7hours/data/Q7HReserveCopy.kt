package raf.console.quran7hours.data

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Base64InputStream
import android.util.Base64OutputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest

/** JSON envelope around a ZIP/Room/SharedPreferences snapshot; never interprets user data as code. */
internal object Q7HReserveCopy {
    const val NAME = "reserve_copy.json"
    private const val PREVIOUS = "reserve_copy.previous.json"
    private val RELATIVE = "${Environment.DIRECTORY_DOWNLOADS}/Q7H/"
    const val FORMAT = "Quran7Hours-reserve-copy"
    private const val RECOVERY_PREFS = "q7h_install_flow"
    private const val IMPORTED_URI = "writable_import_uri"

    @Suppress("DEPRECATION")
    fun publicPath(): String = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Q7H/$NAME").absolutePath

    /** On Android 10+ a freshly reinstalled app is not the owner of its old MediaStore row.
     * A user-selected document may grant new, persistable write access. Never bypass consent.
     */
    private fun isNamedPrimaryReserve(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            cursor.moveToFirst() && cursor.getString(0) == NAME
        } ?: false
    }.getOrDefault(false)

    fun rememberWritableImport(context: Context, uri: Uri): Boolean {
        // A legacy ZIP must NEVER become the target of later JSON exports. Otherwise
        // importing an old .zip could silently overwrite the only old recovery file.
        if (!isNamedPrimaryReserve(context, uri)) return false
        return try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            context.getSharedPreferences(RECOVERY_PREFS,Context.MODE_PRIVATE).edit()
                .putString(IMPORTED_URI,uri.toString()).commit()
        } catch (_: Exception) { false }
    }

    fun write(context: Context, zip: File): Uri {
        val target = File(context.cacheDir, "q7h_reserve_${System.nanoTime()}.json")
        try {
            writeEnvelope(zip,target)
            val prefs = context.getSharedPreferences(RECOVERY_PREFS, Context.MODE_PRIVATE)
            val imported = prefs.getString(IMPORTED_URI,null)?.let(Uri::parse)
            // Earlier versions might have remembered a legacy ZIP URI. Never overwrite it.
            val old = imported?.takeIf { isNamedPrimaryReserve(context, it) }
            if (imported != null && old == null) prefs.edit().remove(IMPORTED_URI).apply()
            if (Build.VERSION.SDK_INT >= 29 && old != null) {
                try { return replaceImportedDocument(context,old,target) }
                catch (error: SecurityException) {
                    throw IOException("Нет разрешения обновить прежний reserve_copy.json. Выберите его в системном проводнике ещё раз.",error)
                }
            }
            return if (Build.VERSION.SDK_INT >= 29) publishAndroid10(context,target)
                else publishLegacy(context,target)
        } finally {target.delete()}
    }

    /** Before non-atomic SAF replacement, keep a complete recoverable predecessor. */
    private fun replaceImportedDocument(context: Context, uri: Uri, newJson: File): Uri {
        val resolver = context.contentResolver
        val previous = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, "reserve_copy.previous-${System.currentTimeMillis()}.json")
            put(MediaStore.Downloads.MIME_TYPE, "application/json")
            put(MediaStore.Downloads.RELATIVE_PATH, RELATIVE)
            put(MediaStore.Downloads.IS_PENDING,1)
        }
        val previousUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, previous)
            ?: throw IOException("Невозможно зарезервировать предыдущую копию")
        try {
            resolver.openInputStream(uri)?.use { input ->
                resolver.openOutputStream(previousUri,"w")?.use { out -> input.copyTo(out,128*1024) }
                    ?: throw IOException("Не удалось сохранить предыдущую копию")
            } ?: throw IOException("Прежняя резервная копия недоступна для чтения")
            val finished = resolver.update(previousUri,ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING,0)
            },null,null)
            if (finished == 0) throw IOException("Невозможно закончить сохранение предыдущей копии")
        } catch (error: Exception) {
            resolver.delete(previousUri,null,null)
            throw error
        }
        // If the device loses power now, the timestamped previous copy is still readable.
        resolver.openFileDescriptor(uri,"rwt")?.use { descriptor ->
            FileOutputStream(descriptor.fileDescriptor).use { out ->
                newJson.inputStream().use { it.copyTo(out,128*1024) }
                out.fd.sync()
            }
        } ?: throw IOException("Системный проводник не разрешил обновить reserve_copy.json")
        val expected = digest(newJson)
        val actual = resolver.openInputStream(uri)?.use { raw ->
            val md = MessageDigest.getInstance("SHA-256")
            val buf=ByteArray(131072)
            while (true) { val n=raw.read(buf);if(n<0)break;md.update(buf,0,n) }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        if (!expected.equals(actual,true)) throw IOException("Проверка обновлённой резервной копии не прошла; прежняя сохранена отдельно")
        pruneVersionedPredecessors(context)
        return uri
    }

    /** Keep two independent recovery generations; do not fill Downloads on every setting edit. */
    private fun pruneVersionedPredecessors(context: Context) {
        try {
            val resolver=context.contentResolver
            val columns=arrayOf(MediaStore.Downloads._ID,MediaStore.Downloads.DATE_ADDED,
                MediaStore.Downloads.DISPLAY_NAME)
            val files=mutableListOf<Triple<Long,Long,String>>()
            resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI, columns,
                "${MediaStore.Downloads.RELATIVE_PATH}=? AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
                arrayOf(RELATIVE,"reserve_copy.previous-%.json"),null)?.use { cur ->
                val id=cur.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                val date=cur.getColumnIndexOrThrow(MediaStore.Downloads.DATE_ADDED)
                val name=cur.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                while(cur.moveToNext()) {
                    val title=cur.getString(name).orEmpty()
                    if(title.startsWith("reserve_copy.previous-") && title.endsWith(".json"))
                        files.add(Triple(cur.getLong(id),cur.getLong(date),title))
                }
            }
            files.sortedWith(compareByDescending<Triple<Long,Long,String>> { it.second }
                .thenByDescending { it.first }).drop(2).forEach { row ->
                resolver.delete(ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,row.first),null,null)
            }
        } catch (_: Exception) {
            // Cleanup is best-effort; NEVER turn a verified backup into a failed export.
        }
    }
    private fun digest(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins ->
            val buf = ByteArray(65536)
            while (true) {
                val n = ins.read(buf)
                if (n < 0) break
                md.update(buf,0,n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
    private fun writeEnvelope(zip: File, json: File) {
        require(zip.isFile)
        val hash = digest(zip)
        val prefix = "{\"format\":\"$FORMAT\",\"version\":1,\"zip_size\":${zip.length()}," +
            "\"zip_sha256\":\"$hash\",\"data_b64\":\""
        FileOutputStream(json).buffered().use { stream ->
            stream.write(prefix.toByteArray(Charsets.UTF_8))
            val nonClosing = object : FilterOutputStream(stream) {
                override fun close() { flush() }
            }
            Base64OutputStream(nonClosing, Base64.NO_WRAP).use { b64 ->
                zip.inputStream().buffered().use { it.copyTo(b64,128*1024) }
            }
            stream.write("\"}\n".toByteArray(Charsets.UTF_8))
            stream.flush()
        }
    }
    @Suppress("DEPRECATION")
    private fun publishLegacy(context: Context, source: File): Uri {
        require(context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) {
            "Для автокопирования в Загрузки/Q7H на Android 8–9 разрешите доступ к файлам в настройках приложения"
        }
        val folder = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Q7H")
        if (!folder.exists() && !folder.mkdirs()) throw IOException("Не удалось создать ${folder.absolutePath}")
        val temp = File(folder,".$NAME.new")
        source.copyTo(temp,overwrite=true)
        // Keep the previous valid copy until the new copy is ready.
        val primary = File(folder,NAME)
        val older = File(folder,PREVIOUS)
        if (primary.exists()) {
            if (older.exists()) older.delete()
            if (!primary.renameTo(older)) throw IOException("Не удалось сохранить предыдущую копию")
        }
        if (!temp.renameTo(primary)) {
            if (!primary.exists() && older.exists()) older.renameTo(primary)
            throw IOException("Не удалось опубликовать резервную копию")
        }
        return Uri.fromFile(primary)
    }

    private fun findOwned(context: Context, name: String): Uri? {
        val cols = arrayOf(MediaStore.Downloads._ID,MediaStore.Downloads.DISPLAY_NAME,MediaStore.Downloads.RELATIVE_PATH)
        context.contentResolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cols,
            "${MediaStore.Downloads.DISPLAY_NAME}=? AND ${MediaStore.Downloads.RELATIVE_PATH}=?",
            arrayOf(name,RELATIVE),null)?.use { cur ->
            if (cur.moveToFirst()) return ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                cur.getLong(cur.getColumnIndexOrThrow(MediaStore.Downloads._ID)))
        }
        return null
    }
    private fun rename(context: Context, uri: Uri, name: String) {
        val changed = context.contentResolver.update(uri,ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME,name)
        },null,null)
        if (changed < 1) throw IOException("Не удалось переименовать резервную копию в Загрузках")
        val actual = context.contentResolver.query(uri,arrayOf(MediaStore.Downloads.DISPLAY_NAME),
            null,null,null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        if (actual != name) throw IOException("Android изменил имя резервной копии на $actual вместо $name")
    }
    private fun publishAndroid10(context: Context, source: File): Uri {
        val resolver = context.contentResolver
        // Avoid touching the previous valid snapshot until the new one is written and closed.
        val stagingName = "q7h_reserve_${System.currentTimeMillis()}.new.json"
        val content = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME,stagingName)
            put(MediaStore.Downloads.MIME_TYPE,"application/json")
            put(MediaStore.Downloads.RELATIVE_PATH,RELATIVE)
            put(MediaStore.Downloads.IS_PENDING,1)
        }
        val newUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,content)
            ?: throw IOException("Не удалось создать копию в Загрузках")
        try {
            resolver.openOutputStream(newUri,"w")?.use { out -> source.inputStream().use { it.copyTo(out,128*1024) } }
                ?: throw IOException("Не удалось записать копию")
            resolver.update(newUri,ContentValues().apply { put(MediaStore.Downloads.IS_PENDING,0) },null,null)
            val older = findOwned(context,PREVIOUS)
            if (older != null) try {resolver.delete(older,null,null)} catch (_: SecurityException) {
                // Reinstall may leave an older file owned by a different Android UID.
                throw IOException("Предыдущая копия недоступна для замены. Удалите её через файловый менеджер.")
            }
            val current = findOwned(context,NAME)
            if (current != null) rename(context,current,PREVIOUS)
            try { rename(context,newUri,NAME) } catch(e: Exception) {
                // restore old stable primary name when rename fails
                if (current != null) try { rename(context,current,NAME) } catch (_: Exception) {}
                throw e
            }
            return newUri
        } catch (e: Exception) {
            // A completed staging file is intentionally kept if final rename failed:
            // it is a readable recovery candidate for an unexpected system kill.
            throw e
        }
    }

    /** Streaming decoder. Legacy .zip backups are still accepted by their ZIP magic. */
    fun decode(context: Context, uri: Uri, output: File) {
        context.contentResolver.openInputStream(uri)?.use { raw ->
            val stream = BufferedInputStream(raw,131072)
            stream.mark(16)
            val first = stream.read(); val second = stream.read()
            stream.reset()
            if (first == 0x50 && second == 0x4B) {
                FileOutputStream(output).use { out ->
                    val buf=ByteArray(131072);var count=0L
                    while (true) {
                        val n=stream.read(buf)
                        if (n<0) break
                        count+=n
                        if (count>264L*1024*1024) throw IOException("Слишком большой ZIP резервной копии")
                        out.write(buf,0,n)
                    }
                }
                return
            }
            val marker = "\"data_b64\":\""
            val prefix = StringBuilder()
            while (!prefix.endsWith(marker)) {
                val c = stream.read()
                if (c == -1 || prefix.length > 1024 || c !in 32..126)
                    throw IOException("Неверный заголовок reserve_copy.json")
                prefix.append(c.toChar())
            }
            val header = org.json.JSONObject(prefix.toString().removeSuffix("," + marker) + "}")
            require(header.optString("format") == FORMAT && header.optInt("version") == 1) {
                "Неверный формат резервной копии"
            }
            val expectedSize = header.getLong("zip_size")
            val expectedHash = header.getString("zip_sha256")
            require(expectedSize in 1..(264L*1024*1024) && expectedHash.matches(Regex("[0-9a-fA-F]{64}"))) {
                "Неверный размер или хеш резервной копии"
            }
            // Input terminates at the closing JSON quote. Base64 decoding writes directly to disk.
            val base64Body = object : InputStream() {
                private var finished = false
                override fun read(): Int {
                    if (finished) return -1
                    val byte = stream.read()
                    if (byte == '"'.code) { finished=true; return -1 }
                    if (byte < 0) throw IOException("Оборван JSON")
                    return byte
                }
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    if (length == 0) return 0
                    val firstByte = read()
                    if (firstByte < 0) return -1
                    buffer[offset] = firstByte.toByte()
                    var count=1
                    while (count < length && stream.available() > 0) {
                        val b=read()
                        if (b<0) break
                        buffer[offset+count]=b.toByte();count++
                    }
                    return count
                }
            }
            Base64InputStream(base64Body,Base64.NO_WRAP).use { decoded ->
                FileOutputStream(output).use { out ->
                    val buf=ByteArray(131072);var count=0L
                    while (true) {
                        val n=decoded.read(buf)
                        if (n<0) break
                        count+=n
                        if (count>expectedSize) throw IOException("Неверная длина JSON-копии")
                        out.write(buf,0,n)
                    }
                }
            }
            require(output.length()==expectedSize && digest(output).equals(expectedHash,true)) {
                "Резервная копия повреждена (SHA-256)"
            }
        } ?: throw IOException("Не удалось прочитать reserve_copy.json")
    }
}
