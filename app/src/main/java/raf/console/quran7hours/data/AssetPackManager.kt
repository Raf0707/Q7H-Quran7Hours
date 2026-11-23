package raf.console.quran7hours.data

import android.content.Context
import android.os.StatFs
import android.content.Context.CONNECTIVITY_SERVICE
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLongArray
import java.util.zip.ZipFile
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import java.util.zip.Deflater
import kotlin.coroutines.coroutineContext

/** Fully resumable, manifest-validated, multi-archive installer. Never stores whole ZIPs in RAM. */
class AssetPackManager(context: Context) {
    private val app = context.applicationContext
    private val root = storageRoot(app)
    private val work = File(root.parentFile, ".q7h_assets_v3_work")
    private val mutex = Mutex()

    data class Progress(
        val state: String, val bytes: Long = 0, val expectedBytes: Long = 0,
        val installed: Int = 0, val packCount: Int = 0, val activeDownloads: Int = 0,
        val activeExtracts: Int = 0, val transferBytesPerSecond: Long = 0,
        val description: String = "", val etaSeconds: Long? = null
    )
    private data class Entry(val path: String, val size: Long, val hash: String)
    private data class Pack(val name: String, val size: Long, val hash: String, val files: List<Entry>)
    private data class Audio(val path: String, val size: Long, val hash: String, val parts: List<String>)
    private data class Manifest(val packs: List<Pack>, val audio: Audio)
    private class HttpFailure(val status: Int, val retryAfterMs: Long, description: String): IOException(description)

    companion object {
        const val RELEASE_TAG = "assets-v3"
        private const val REPO = "Raf0707/q7h_easy_sets"
        private const val MIB = 1048576L
        private const val MIN_FREE = 96L * MIB
        private const val MAX_ASSET = 2L * 1024L * MIB
        private val HASH = Regex("[0-9a-fA-F]{64}")
        private val PACK_NAME = Regex("q7h-[a-z0-9-]+-[0-9]{2}\\.zip")
        private val PATH = Regex("[a-zA-Z0-9_./-]+")

        fun storageRoot(context: Context): File = File(context.filesDir, "q7h_resources/$RELEASE_TAG")
        fun audioFile(context: Context): File = File(storageRoot(context), "quran/quran_7_hours.mp3")
        fun pageDirectory(context: Context, folder: String): File = File(storageRoot(context), folder)
        fun tafsirDirectory(context: Context): File = File(storageRoot(context), "tafsir_azan_ru")
        private fun safePath(s: String): Boolean = s.length in 1..240 && PATH.matches(s) &&
            !s.startsWith('/') && s.split('/').none { it == ".." || it == "." || it.isEmpty() }
        private fun sha(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            file.inputStream().buffered().use { ins ->
                val bytes = ByteArray(131072)
                while (true) {
                    val n = ins.read(bytes)
                    if (n < 0) break
                    md.update(bytes, 0, n)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }
    }

    private val manifestFile: File get() = File(root.parentFile, ".q7h_manifest_v3.json")
    private fun parse(json: String): Manifest {
        require(json.length < 8_000_000) { "Слишком большой манифест" }
        val obj = JSONObject(json)
        require(obj.getString("format") == "q7h-asset-manifest" && obj.getInt("version") == 3 &&
            obj.getString("tag") == RELEASE_TAG) { "Неверная версия пакетов" }
        val list = obj.getJSONArray("assets")
        require(list.length() in 10..100) { "Неполный набор ресурсов" }
        val uniquePaths = HashSet<String>()
        val packs = ArrayList<Pack>(list.length())
        val uniqueNames = HashSet<String>()
        for (i in 0 until list.length()) {
            val node = list.getJSONObject(i)
            val name = node.getString("name")
            val size = node.getLong("size")
            val hash = node.getString("sha256")
            require(PACK_NAME.matches(name) && uniqueNames.add(name) && size in 1 until MAX_ASSET && HASH.matches(hash)) {
                "Ошибка архива $name в манифесте"
            }
            val arr = node.getJSONArray("files")
            require(arr.length() in 1..2000) { "Пустой или слишком большой пакет $name" }
            val entries = ArrayList<Entry>(arr.length())
            for (j in 0 until arr.length()) {
                val part = arr.getJSONObject(j)
                val path = part.getString("path")
                val fileSize = part.getLong("size")
                val sum = part.getString("sha256")
                require(safePath(path) && uniquePaths.add(path.lowercase(java.util.Locale.ROOT)) &&
                    fileSize in 1..MAX_ASSET && HASH.matches(sum)) { "Недопустимый файл: $path" }
                entries.add(Entry(path, fileSize, sum))
            }
            packs.add(Pack(name, size, hash, entries))
        }
        val sound = obj.getJSONObject("audio")
        val audio = Audio(sound.getString("path"), sound.getLong("size"), sound.getString("sha256"),
            sound.getJSONArray("parts").let { a -> (0 until a.length()).map { a.getString(it) } })
        require(audio.path == "quran/quran_7_hours.mp3" && audio.size in 10_000_001..MAX_ASSET &&
            HASH.matches(audio.hash) && audio.parts.size in 2..20 &&
            audio.parts.all { it.matches(Regex("quran/quran_7_hours\\.mp3\\.part[0-9]{2}")) && it in uniquePaths }) {
            "Недопустимые части MP3"
        }
        // A partial/corrupted release must never unlock the reader.
        for (v in listOf("v2", "v4")) for (p in 1..604)
            require("quran/qpc-v4/fonts/$v/p$p.ttf" in uniquePaths) { "Нет шрифта $v/$p" }
        for (p in 1..604)
            require("quran/qpc-v4/layout/page-${p.toString().padStart(3, '0')}.json" in uniquePaths) { "Нет геометрии $p" }
        for (name in listOf("Quran_Classic_Light", "Quran_Classic_Dart", "Quran_Tajweed_Light", "Quran_Tajweed_Dart")) {
            val aliases = if (name.endsWith("Dart")) listOf(name, name.replace("Dart", "Dark")) else listOf(name)
            for (p in 1..604) require(aliases.any { folder ->
                listOf("webp", "png", "jpg", "jpeg").any { ext ->
                    "$folder/${p.toString().padStart(3, '0')}.$ext".lowercase(java.util.Locale.ROOT) in uniquePaths
                }
            }) { "Не хватает страниц $name ($p)" }
        }
        for (p in 1..604) require("tafsir_azan_ru/${p.toString().padStart(3, '0')}.json" in uniquePaths &&
            "word_by_word/${p.toString().padStart(3, '0')}.json" in uniquePaths) { "Неполный словарь или тафсир: $p" }
        require("tafsir_azan_ru/istiaza_basmala.json" in uniquePaths) { "Нет истиазы и басмалы в тафсире" }
        require(audio.parts.distinct().size == audio.parts.size &&
            audio.parts.mapIndexed { index, s -> s == "quran/quran_7_hours.mp3.part${(index + 1).toString().padStart(2, '0')}" }.all { it }) {
            "Неверный порядок или повторение частей MP3"
        }
        return Manifest(packs, audio)
    }

    /** Reject a tampered, stale, or accidentally republished manifest even after caching. */
    private fun trustManifest(raw: String) {
        val expected = Q7HReleaseTrust.MANIFEST_SHA256
        require(HASH.matches(expected)) {
            "Сборка не привязана к assets-v3: запустите BUILD_RELEASES_WINDOWS.bat (pin_release.py)"
        }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        require(hash.equals(expected, ignoreCase=true)) { "SHA-256 манифеста не соответствует установленной версии приложения" }
    }
    private fun savedManifest(): Manifest? = try {
        if (manifestFile.isFile) manifestFile.readText(Charsets.UTF_8).let { trustManifest(it); parse(it) } else null
    } catch (_: Exception) { null }

    private fun marker(pack: Pack) = File(root, ".q7h_complete/${pack.name}.ok")
    private fun isAudioPack(pack: Pack, audio: Audio): Boolean =
        pack.files.isNotEmpty() && pack.files.all { it.path in audio.parts }

    private fun storedPack(pack: Pack): File = Q7HPackedAssetStore.packFile(root, pack.name)

    private fun installed(pack: Pack, audio: Audio? = null): Boolean = runCatching {
        marker(pack).let { m ->
            if (!m.isFile || !m.readText().trim().equals(pack.hash, true)) return@runCatching false
            if (audio == null || !isAudioPack(pack, audio)) {
                val packed = storedPack(pack)
                if (packed.isFile && packed.length() > 0L) {
                    val validIndex = runCatching { ZipFile(packed).use { zip ->
                        zip.size() == pack.files.size && pack.files.all { entry ->
                            zip.getEntry(entry.path)?.let { !it.isDirectory && it.size == entry.size } == true
                        }
                    } }.getOrDefault(false)
                    if (validIndex) return@runCatching true
                }
            }
            pack.files.all { entry ->
                (audio != null && entry.path in audio.parts && audioReady(audio)) ||
                    File(root, entry.path).let { it.isFile && it.length() == entry.size }
            }
        }
    }.getOrDefault(false)

    /** Completely offline. No loading screen bypass when one file is missing. */
    fun ready(): Boolean = savedManifest()?.let { m ->
        m.packs.all { installed(it, m.audio) } && audioReady(m.audio)
    } ?: false

    /** Power loss just before audio.ok: a fully assembled byte-identical MP3 is reusable. */
    private fun recoverCompletedAudio(audio: Audio) {
        if (audioReady(audio)) return
        val target = File(root, audio.path)
        if (!target.isFile || target.length() != audio.size ||
            !sha(target).equals(audio.hash, true)) return
        val marker = File(root, ".q7h_complete/audio.ok")
        marker.parentFile?.mkdirs()
        val temp = File(marker.absolutePath + ".tmp")
        temp.writeText(audio.hash)
        if (!temp.renameTo(marker)) temp.delete()
    }

    private fun audioReady(audio: Audio): Boolean = runCatching {
        val file = File(root, audio.path)
        val marker = File(root, ".q7h_complete/audio.ok")
        file.isFile && file.length() == audio.size && marker.isFile &&
            marker.readText().trim().equals(audio.hash, true)
    }.getOrDefault(false)

    private fun downloadManifest(): Manifest {
        savedManifest()?.let { return it }
        val address = "https://github.com/$REPO/releases/download/$RELEASE_TAG/q7h-manifest.json"
        val http = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30000; readTimeout = 60000
            setRequestProperty("User-Agent", "Q7H-Android/3")
        }
        try {
            if (http.responseCode != 200) throw IOException("Манифест недоступен (HTTP ${http.responseCode}). Опубликуйте assets-v3.")
            val raw = http.inputStream.use { source ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(16384)
                while (true) {
                    val n = source.read(buffer)
                    if (n < 0) break
                    if (out.size() + n > 8_000_000) throw IOException("Манифест превышает 8 МБ")
                    out.write(buffer, 0, n)
                }
                out.toString(Charsets.UTF_8.name())
            }
            trustManifest(raw)
            val result = parse(raw)
            manifestFile.parentFile?.mkdirs()
            val tmp = File(manifestFile.absolutePath + ".tmp")
            tmp.writeText(raw, Charsets.UTF_8)
            if (!tmp.renameTo(manifestFile)) {
                // Some Android filesystems refuse overwriting a corrupted old cache.
                if (manifestFile.exists()) manifestFile.delete()
                if (!tmp.renameTo(manifestFile)) throw IOException("Невозможно сохранить манифест")
            }
            return result
        } finally { http.disconnect() }
    }

    private suspend fun getManifestWithRetry(): Manifest {
        var errors=0
        while (true) {
            coroutineContext.ensureActive()
            try { return downloadManifest() }
            catch (failure: IOException) {
                if (failure.message.orEmpty().contains("HTTP 404") ||
                    failure.message.orEmpty().contains("HTTP 401")) throw failure
                if (!hasNetwork()) {errors=0;delay(8000L);continue}
                errors++
                if (errors>=8) throw failure
                delay((1200L shl minOf(errors,5)).coerceAtMost(45000L))
            }
        }
    }

    /** Four downloads, at most two simultaneous extractions. Cancellation leaves .part files untouched. */
    suspend fun install(report: (Progress) -> Unit): Unit = mutex.withLock {
        withContext(Dispatchers.IO) {
            val m = getManifestWithRetry()
            root.mkdirs();work.mkdirs()
            // A previous process may have died between promoting the verified ZIP and
            // writing its completion marker. Recover it instead of downloading again.
            m.packs.filterNot { isAudioPack(it, m.audio) }.forEach { pack ->
                val stored = storedPack(pack)
                if (!installed(pack, m.audio) && stored.isFile &&
                    stored.length() == pack.size && sha(stored).equals(pack.hash, true)) {
                    promoteCompactPack(pack, stored)
                }
            }
            recoverCompletedAudio(m.audio)
            val states = Array(m.packs.size) { AtomicInteger(0) }
            val bytes = AtomicLongArray(m.packs.size)
            m.packs.forEachIndexed { i, pack ->
                if (installed(pack, m.audio)) { states[i].set(4); bytes.set(i, pack.size) }
                else bytes.set(i, File(work, "${pack.name}.part").length().coerceAtMost(pack.size))
            }
            val started = System.currentTimeMillis()
            var lastTime = started
            var lastBytes = (0 until m.packs.size).sumOf { bytes.get(it) }
            var smoothed = 0.0
            val count = m.packs.size
            @Synchronized fun emit(force: Boolean = false) {
                val time = System.currentTimeMillis()
                if (!force && time - lastTime < 800L) return
                val total = (0 until count).sumOf { bytes.get(it) }
                val expected = m.packs.sumOf { it.size }
                val delta = total - lastBytes
                if (time > lastTime && delta >= 0L) {
                    val rate = delta * 1000.0 / (time - lastTime)
                    smoothed = if (smoothed == 0.0) rate else smoothed * .75 + rate * .25
                }
                lastTime = time; lastBytes = total
                val done = states.count { it.get() == 4 }
                val loading = states.count { it.get() == 1 }
                val extracting = states.count { it.get() == 3 }
                val eta = if (time - started >= 4000 && smoothed > 8192)
                    ((expected - total).coerceAtLeast(0L) / smoothed).toLong() else null
                report(Progress(if (done == count && audioReady(m.audio)) "READY" else if (extracting > 0) "EXTRACT" else "DOWNLOAD",
                    total, expected, done, count, loading, extracting, smoothed.toLong(),
                    "Пакетов установлено: $done/$count", eta))
            }
            emit(true)
            val network = Semaphore(4)
            val extraction = Semaphore(2)
            coroutineScope {
                m.packs.mapIndexed { i, pack ->
                    async(Dispatchers.IO) {
                        if (installed(pack, m.audio)) return@async
                        val part = File(work, "${pack.name}.part")
                        network.withPermit {
                            states[i].set(1); emit(true)
                            downloadWithRetry(pack, part) { n -> bytes.set(i, n); emit() }
                            states[i].set(2); emit(true)
                        }
                        extraction.withPermit {
                            states[i].set(3); emit(true)
                            if (isAudioPack(pack, m.audio)) extract(pack, part)
                            else promoteCompactPack(pack, part)
                            states[i].set(4);bytes.set(i, pack.size)
                            // The verified archive has either become a permanent compressed
                            // .q7p store, or (for MP3) been unpacked into joinable segments.
                            part.delete()
                            File(part.absolutePath + ".httpmeta").delete()
                            emit(true)
                        }
                    }
                }.awaitAll()
            }
            if (!audioReady(m.audio)) {
                report(Progress("ASSEMBLE", m.packs.sumOf { it.size }, m.packs.sumOf { it.size },
                    count, count, description="Сборка исходного MP3 с проверкой SHA-256"))
                assembleAudio(m.audio)
            }
            if (!ready()) throw IOException("Не удалось проверить все обязательные пакеты")
            // Recover from power-off between audio.ok creation and deletion of audio segments.
            cleanupFinishedInstallation(m)
            work.deleteRecursively()
            emit(true)
            report(Progress("READY", m.packs.sumOf { it.size }, m.packs.sumOf { it.size }, count,
                count, description = "Ресурсы полностью установлены"))
        }
    }

    private fun hasNetwork(): Boolean {
        val manager=app.getSystemService(CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        val network=manager.activeNetwork ?: return false
        val caps=manager.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Retry/transient HTTP policy: preserve verified bytes across app/process death. */
    private suspend fun downloadWithRetry(pack: Pack, part: File, progress: (Long) -> Unit) {
        var failures = 0
        var invalidHashes = 0
        while (true) {
            coroutineContext.ensureActive()
            try {
                fetch(pack, part, progress)
                if (sha(part).equals(pack.hash, ignoreCase = true)) return
                invalidHashes++
                part.delete()
                File(part.absolutePath + ".httpmeta").delete()
                progress(0L)
                if (invalidHashes >= 3) throw IOException("Трижды получена неверная SHA-256: ${pack.name}")
                throw IOException("Контрольная сумма не совпала, повторяем ${pack.name}")
            } catch (error: IOException) {
                val message = error.message.orEmpty()
                if (error is HttpFailure && error.status in setOf(400,401,404,410)) throw error
                if (message.contains("Недостаточно свободного места") ||
                    message.contains("ENOSPC",ignoreCase=true) ||
                    message.contains("No space left",ignoreCase=true) ||
                    message.contains("Трижды получена неверная SHA-256")) throw error
                failures++
                if (!hasNetwork()) {
                    // Do not lose the partial file while the device is offline.
                    failures = 0
                    delay(8000L)
                    continue
                }
                if (failures >= 12) throw IOException("Не удалось загрузить ${pack.name} после 12 попыток: $message", error)
                val pause = (1200L shl minOf(failures, 5)).coerceAtMost(60000L)
                val serverPause = (error as? HttpFailure)?.retryAfterMs ?: 0L
                delay(maxOf(pause,serverPause) + (pack.name.hashCode().toLong().and(1023L)))
            }
        }
    }

    /** If server ignores Range/If-Range (HTTP 200), never append to an old partial file. */
    private suspend fun fetch(pack: Pack, part: File, progress: (Long) -> Unit) {
        part.parentFile?.mkdirs()
        val meta = File(part.absolutePath + ".httpmeta")
        if (part.length() > pack.size) { part.delete(); meta.delete() }
        val offset = part.length()
        if (offset == pack.size) { progress(offset); return }
        if (StatFs(part.parentFile!!.absolutePath).availableBytes < pack.size - offset + MIN_FREE)
            throw IOException("Недостаточно свободного места для ${pack.name}")
        val address = "https://github.com/$REPO/releases/download/$RELEASE_TAG/${pack.name}"
        val http = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 30000
            readTimeout = 45000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Q7H-Android/3")
            setRequestProperty("Accept-Encoding", "identity")
            if (offset > 0L) {
                setRequestProperty("Range", "bytes=$offset-")
                val validator = meta.takeIf { it.isFile }?.readText()?.trim().orEmpty()
                if (validator.startsWith('"') && validator.length <= 200)
                    setRequestProperty("If-Range", validator)
            }
        }
        try {
            val status = http.responseCode
            if (status == 416 && offset > 0) {
                // CDN has a different object length. Re-fetch only this file.
                part.delete(); meta.delete(); progress(0L)
                throw IOException("HTTP 416: файл обновился, повторяем с нуля: ${pack.name}")
            }
            if (status !in listOf(200, 206)) {
                val seconds = http.getHeaderField("Retry-After")?.toLongOrNull()?.coerceIn(1L, 300L) ?: 0L
                throw HttpFailure(status,seconds * 1000L,"HTTP $status: ${pack.name}")
            }
            val append = status == 206 && offset > 0
            if (status == 206) {
                val range = http.getHeaderField("Content-Range")
                if (!Q7HHttpRangePolicy.validPartial(offset, pack.size, range)) {
                    part.delete(); meta.delete(); progress(0L)
                    throw IOException("Некорректный HTTP Content-Range: ${pack.name}")
                }
            }
            if (!append) {
                // 200 after requested Range: server ignored If-Range, must restart safely.
                if (offset > 0) { part.delete();meta.delete(); progress(0L) }
            }
            val etag = http.getHeaderField("ETag").orEmpty()
            if (!etag.startsWith("W/") && etag.startsWith('"') && etag.length <= 200)
                meta.writeText(etag)
            else meta.delete()
            var written = if (append) offset else 0L
            http.inputStream.use { input ->
                FileOutputStream(part, append).buffered().use { output ->
                    val buf = ByteArray(128 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buf)
                        if (n == -1) break
                        written += n
                        if (written > pack.size) throw IOException("Превышен размер ${pack.name}")
                        output.write(buf, 0, n)
                        progress(written)
                    }
                }
            }
            if (written != pack.size) throw IOException("Получено $written/${pack.size} байт (${pack.name})")
        } finally { http.disconnect() }
    }

    /** Download ZIPs are deleted; only verified read-only compressed resource stores remain. */
    private fun promoteCompactPack(pack: Pack, downloaded: File) {
        val destination = storedPack(pack)
        destination.parentFile?.mkdirs()
        if (destination.isFile && destination.length() == pack.size &&
            sha(destination).equals(pack.hash, true)) {
            // Recovered after process death between promotion and marker creation.
        } else {
            if (destination.exists() && !destination.delete()) throw IOException("Невозможно заменить ресурсный пакет")
            if (!downloaded.renameTo(destination)) {
                downloaded.copyTo(destination, overwrite = true)
            }
            if (destination.length() != pack.size || !sha(destination).equals(pack.hash, true)) {
                destination.delete()
                throw IOException("Компактный пакет повреждён: ${pack.name}")
            }
        }
        val end = marker(pack)
        end.parentFile?.mkdirs()
        val tmp = File(end.absolutePath + ".tmp")
        tmp.writeText(pack.hash)
        if (!tmp.renameTo(end)) throw IOException("Невозможно подтвердить ${pack.name}")
    }

    private fun verifyStoredEntries(pack: Pack, file: File): Boolean = runCatching {
        if (!file.isFile) return@runCatching false
        // Original promoted release archive has the pinned manifest SHA-256.
        if (file.length() == pack.size && sha(file).equals(pack.hash, true)) return@runCatching true
        val stamp = File(file.parentFile, file.name + ".validated")
        val proof = "${pack.hash}:${file.length()}:${file.lastModified()}"
        if (stamp.isFile && stamp.readText() == proof) return@runCatching true
        ZipFile(file).use { archive ->
            if (archive.size() != pack.files.size) return@runCatching false
            for (entry in pack.files) {
                val zipped=archive.getEntry(entry.path) ?: return@runCatching false
                if (zipped.isDirectory || zipped.size != entry.size) return@runCatching false
                val md=MessageDigest.getInstance("SHA-256")
                archive.getInputStream(zipped).use { input ->
                    val buffer=ByteArray(131072)
                    while(true) { val n=input.read(buffer);if(n<0)break;md.update(buffer,0,n) }
                }
                if (!md.digest().joinToString("") { "%02x".format(it) }.equals(entry.hash,true))
                    return@runCatching false
            }
        }
        File(file.parentFile, file.name + ".validated").writeText(proof)
        true
    }.getOrDefault(false)

    /** Migrates an existing, already extracted v3 installation in place. Each pack is
     * committed separately and only after every original file has been hashed.
     * On failure original files are intact, app can still read them offline.
     */
    suspend fun compactAndCleanup(report: (Progress) -> Unit = {}) = mutex.withLock {
        withContext(Dispatchers.IO) {
            val manifest = savedManifest() ?: return@withContext
            if (!ready()) return@withContext
            root.mkdirs()
            // Free leftover MP3 chunks and obsolete downloads BEFORE allocating compaction space.
            cleanupFinishedInstallation(manifest)
            val staticPacks = manifest.packs.filterNot { isAudioPack(it, manifest.audio) }
            staticPacks.forEachIndexed { i, pack ->
                coroutineContext.ensureActive()
                report(Progress("COMPACT", installed=i, packCount=staticPacks.size,
                    description="Компактное хранение ${pack.name}"))
                val stored = storedPack(pack)
                if (stored.isFile && !verifyStoredEntries(pack, stored)) {
                    // Power loss during a previous compaction? Do not discard originals.
                    if (!stored.delete()) throw IOException("Повреждённый архив невозможно заменить: ${pack.name}")
                    File(stored.parentFile, stored.name + ".validated").delete()
                }
                if (!stored.isFile) {
                    val temp = File(stored.parentFile, stored.name + ".migrating")
                    stored.parentFile?.mkdirs()
                    if (temp.exists()) temp.delete()
                    // Do not put the phone into a low-storage state trying to optimize it.
                    if (StatFs(root.absolutePath).availableBytes < pack.size + MIN_FREE)
                        throw IOException("Недостаточно места для безопасного сжатия. " +
                            "Нужно ещё около ${pack.size / MIB} МиБ свободного пространства")
                    try {
                        ZipOutputStream(FileOutputStream(temp).buffered()).use { zip ->
                            zip.setLevel(Deflater.DEFAULT_COMPRESSION)
                            for (entry in pack.files) {
                                coroutineContext.ensureActive()
                                val source = File(root, entry.path)
                                require(source.isFile && source.length() == entry.size) {
                                    "Файл отсутствует при оптимизации: ${entry.path}"
                                }
                                val digest = MessageDigest.getInstance("SHA-256")
                                zip.putNextEntry(ZipEntry(entry.path))
                                source.inputStream().buffered().use { input ->
                                    val bytes=ByteArray(131072)
                                    while (true) {
                                        val n=input.read(bytes)
                                        if(n<0)break
                                        digest.update(bytes,0,n)
                                        zip.write(bytes,0,n)
                                    }
                                }
                                zip.closeEntry()
                                require(digest.digest().joinToString("") { "%02x".format(it) }
                                    .equals(entry.hash, true)) { "Неверная SHA-256: ${entry.path}" }
                            }
                        }
                        // Re-read the created ZIP before making it canonical.
                        require(verifyStoredEntries(pack, temp)) { "Проверка ZIP не пройдена: ${pack.name}" }
                        if (!temp.renameTo(stored)) throw IOException("Невозможно активировать ${pack.name}")
                    } finally { temp.delete() }
                }
                // Old originals may remain after a crash between promotion and deletion.
                // A complete stored ZIP is the canonical copy; only its indexed paths are removed.
                if (stored.isFile && installed(pack, manifest.audio)) {
                    for (entry in pack.files) {
                        val old = File(root, entry.path)
                        if (old.isFile && !old.delete()) {
                            android.util.Log.w("Q7HStorage", "Could not delete expanded ${entry.path}")
                        }
                        var parent = old.parentFile
                        while (parent != null && parent != root && parent.isDirectory &&
                            parent.listFiles()?.isEmpty() == true) {
                            if (!parent.delete()) break
                            parent = parent.parentFile
                        }
                    }
                }
            }
            cleanupFinishedInstallation(manifest)
            report(Progress("READY", installed=staticPacks.size, packCount=staticPacks.size,
                description="Все ресурсы доступны офлайн в компактном хранилище"))
        }
    }

    private fun cleanupFinishedInstallation(manifest: Manifest) {
        if (!ready()) return // NEVER discard resumable downloads on partial install.
        if (audioReady(manifest.audio)) manifest.audio.parts.forEach {
            File(root,it).takeIf(File::isFile)?.delete()
        }
        // A previous process may have exited after audio.ok but before work.deleteRecursively.
        if (work.exists()) work.deleteRecursively()
        // Only obsolete GENERATED release directories, never user notes / Room / backup files.
        root.parentFile?.listFiles()?.filter { candidate ->
            candidate.isDirectory && candidate != root &&
                Regex("assets-v[0-9]+(-[a-z0-9]+)?").matches(candidate.name)
        }?.forEach { stale -> stale.deleteRecursively() }
        // Do not touch databases, user drawings or backup imports.
    }

    private suspend fun extract(pack: Pack, zip: File) {
        val stage = File(work, ".staging-${pack.name}")
        stage.deleteRecursively();stage.mkdirs()
        try {
            ZipFile(zip).use { z ->
                val allowed = pack.files.associateBy { it.path }
                val seen = HashSet<String>()
                val entries = z.entries().asSequence().filterNot { it.isDirectory }.toList()
                require(entries.size == allowed.size && entries.all { it.name in allowed && seen.add(it.name) }) {
                    "Лишний, повторный или отсутствующий файл в ${pack.name}"
                }
                val expanded = pack.files.sumOf { it.size }
                if (StatFs(stage.absolutePath).availableBytes < expanded + MIN_FREE)
                    throw IOException("Недостаточно места для распаковки ${pack.name}")
                for (e in entries) {
                    coroutineContext.ensureActive()
                    val spec = allowed.getValue(e.name)
                    require(e.size == spec.size) { "Неверный размер ${e.name}" }
                    val target = File(stage, spec.path)
                    target.parentFile?.mkdirs()
                    val md = MessageDigest.getInstance("SHA-256")
                    var size = 0L
                    z.getInputStream(e).use { ins ->
                        FileOutputStream(target).buffered().use { out ->
                            val data = ByteArray(131072)
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = ins.read(data)
                                if (n < 0) break
                                size += n
                                if (size > spec.size) throw IOException("ZIP-бомба: ${spec.path}")
                                md.update(data, 0, n);out.write(data, 0, n)
                            }
                        }
                    }
                    val actual = md.digest().joinToString("") { "%02x".format(it) }
                    require(size == spec.size && actual.equals(spec.hash, true)) { "Ошибка SHA-256: ${spec.path}" }
                }
            }
            // Per-package atomicity: marker is written only after every file was committed.
            // If killed during moves, the unchanged downloaded ZIP will be re-extracted.
            pack.files.forEach { spec ->
                coroutineContext.ensureActive()
                val from = File(stage, spec.path)
                val to = File(root, spec.path)
                to.parentFile?.mkdirs()
                if (to.exists()) to.delete()
                if (!from.renameTo(to)) throw IOException("Не удалось активировать ${spec.path}")
            }
            val end = marker(pack);end.parentFile?.mkdirs()
            val tmp = File(end.absolutePath + ".tmp")
            tmp.writeText(pack.hash)
            if (!tmp.renameTo(end)) throw IOException("Не удалось активировать ${pack.name}")
        } finally {stage.deleteRecursively()}
    }

    private suspend fun assembleAudio(sound: Audio) {
        val target = File(root,sound.path)
        val temp = File(root,"${sound.path}.tmp")
        val free = StatFs(root.absolutePath).availableBytes
        if (free < sound.size + MIN_FREE) throw IOException("Недостаточно места для объединения MP3. Требуется ещё ~${sound.size/MIB} МиБ")
        target.parentFile?.mkdirs()
        val digest = MessageDigest.getInstance("SHA-256")
        var length = 0L
        try {
            FileOutputStream(temp).buffered().use { out ->
                for (piece in sound.parts) {
                    val file = File(root,piece)
                    require(file.isFile) { "Отсутствует часть $piece" }
                    file.inputStream().buffered().use { input ->
                        val buf = ByteArray(131072)
                        while (true) {
                            coroutineContext.ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            length += n
                            if (length > sound.size) throw IOException("Ошибка размера MP3")
                            digest.update(buf,0,n);out.write(buf,0,n)
                        }
                    }
                }
            }
            val hash = digest.digest().joinToString("") { "%02x".format(it) }
            require(length == sound.size && hash.equals(sound.hash,true)) { "Контрольная сумма собранного MP3 не совпадает" }
            if (target.exists()) target.delete()
            if (!temp.renameTo(target)) throw IOException("Не удалось активировать MP3")
            val marker = File(root,".q7h_complete/audio.ok")
            marker.parentFile?.mkdirs()
            val tmp = File(marker.absolutePath + ".tmp")
            tmp.writeText(sound.hash)
            if (!tmp.renameTo(marker)) throw IOException("Не удалось зафиксировать MP3")
            sound.parts.forEach { File(root,it).delete() }
        } finally {temp.delete()}
    }
}
