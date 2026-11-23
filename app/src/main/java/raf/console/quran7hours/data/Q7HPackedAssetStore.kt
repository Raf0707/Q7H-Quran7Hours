package raf.console.quran7hours.data

import android.content.Context
import android.graphics.Typeface
import java.io.File
import java.io.FileNotFoundException
import java.io.FilterInputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.Locale
import java.util.zip.ZipFile

/**
 * Read-only ZIP-backed Q7H resources. Download archives are verified once and promoted to
 * permanent compact .q7p files. No temporary release ZIP is retained after installation.
 * Existing expanded installations can be compacted without downloading the release again.
 */
internal object Q7HPackedAssetStore {
    private data class Location(val pack: String, val size: Long, val hash: String)
    private data class Index(val base: File, val entries: Map<String, Location>)
    @Volatile private var current: Index? = null
    private val indexLock = Any()
    // A Typeface created from a verified immutable QPC file can be reused. The
    // previous implementation hashed the entire TTF, rescanned cacheDir and called
    // Typeface.createFromFile on EVERY lookup (including scroll recompositions).
    private data class CachedFace(val length: Long, val modified: Long, val face: Typeface)
    private val faces = object : LinkedHashMap<String, CachedFace>(48, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CachedFace>?): Boolean = size > 32
    }
    private val verifiedFonts = HashMap<String, Pair<Long, Long>>()
    private const val MAX_FONT_CACHE_BYTES = 24L * 1024L * 1024L
    private const val MAX_FONT_CACHE_FILES = 48

    fun packFile(root: File, name: String): File =
        File(root, ".q7h_packs/${name.removeSuffix(".zip")}.q7p")

    private fun sha(file: File): String {
        val hash = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val bytes = ByteArray(131072)
            while (true) {
                val n = input.read(bytes)
                if (n < 0) break
                hash.update(bytes, 0, n)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    private fun safe(path: String): Boolean = path.isNotBlank() && !path.startsWith('/') &&
        !path.contains('\\') && path.split('/').none { it.isEmpty() || it == "." || it == ".." }

    private fun index(context: Context): Index? {
        val root = AssetPackManager.storageRoot(context.applicationContext)
        current?.let { if (it.base == root) return it }
        synchronized(indexLock) {
            current?.let { if (it.base == root) return it }
            val manifest = File(root.parentFile, ".q7h_manifest_v3.json")
            if (!manifest.isFile || manifest.length() > 8_000_000) return null
            val raw = manifest.readBytes()
            val trusted = MessageDigest.getInstance("SHA-256")
                .digest(raw).joinToString("") { "%02x".format(it) }
            if (!trusted.equals(Q7HReleaseTrust.MANIFEST_SHA256, true)) return null
            val objectJson = org.json.JSONObject(String(raw, Charsets.UTF_8))
            val array = objectJson.getJSONArray("assets")
            val map = HashMap<String, Location>()
            for (i in 0 until array.length()) {
                val pack = array.getJSONObject(i)
                val name = pack.getString("name")
                val entries = pack.getJSONArray("files")
                for (j in 0 until entries.length()) {
                    val entry = entries.getJSONObject(j)
                    val path = entry.getString("path")
                    if (safe(path)) map[path] = Location(name, entry.getLong("size"), entry.getString("sha256"))
                }
            }
            return Index(root, map).also { current = it }
        }
    }

    /** Parse the large asset manifest on IO before the reader is composed. */
    suspend fun prepare(context: Context) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        index(context)
        Unit
    }

    /** Constant-time path existence check, used to avoid dozens of failed disk probes per page. */
    fun contains(context: Context, path: String): Boolean {
        if (!safe(path)) return false
        val idx = index(context) ?: return false
        val item = idx.entries[path] ?: return false
        return packFile(idx.base, item.pack).isFile
    }

    /** Returns an open entry stream; closing it ALSO closes the ZipFile descriptor. */
    fun open(context: Context, path: String): InputStream? {
        if (!safe(path)) return null
        val idx = index(context) ?: return null
        val item = idx.entries[path] ?: return null
        val packed = packFile(idx.base, item.pack)
        if (!packed.isFile) return null
        val zip = ZipFile(packed)
        try {
            val entry = zip.getEntry(path)
            if (entry == null || entry.isDirectory || entry.size != item.size)
                throw FileNotFoundException("Повреждённый пакет: $path")
            val stream = zip.getInputStream(entry)
            return object : FilterInputStream(stream) {
                override fun close() {
                    try { super.close() } finally { zip.close() }
                }
            }
        } catch (t: Throwable) {
            zip.close()
            throw t
        }
    }

    fun list(context: Context, directory: String): List<String> {
        val idx = index(context) ?: return emptyList()
        val prefix = directory.trimEnd('/') + "/"
        return idx.entries.keys.asSequence().filter { it.startsWith(prefix) }
            .filter { packFile(idx.base, idx.entries.getValue(it).pack).isFile }
            .map { it.removePrefix(prefix).substringBefore('/') }
            .distinct().toList()
    }

    /** Typeface API needs a File. Extract ONLY fonts actually used, with a bounded LRU. */
    @Synchronized fun typeface(context: Context, path: String): Typeface? {
        if (!path.endsWith(".ttf") || !safe(path)) return null
        val idx = index(context) ?: return null
        val spec = idx.entries[path] ?: return null
        if (!packFile(idx.base, spec.pack).isFile) return null
        val dir = File(context.cacheDir, "q7h_compact_font_cache").apply { mkdirs() }
        val key = MessageDigest.getInstance("SHA-256")
            .digest((AssetPackManager.RELEASE_TAG + ":" + path).toByteArray(Charsets.UTF_8))
            .take(12).joinToString("") { "%02x".format(it) }
        val font = File(dir, "$key.ttf")
        val cached = faces[path]
        if (cached != null && font.isFile && font.length() == cached.length &&
            font.lastModified() == cached.modified) return cached.face

        val stamp = font.length() to font.lastModified()
        // A file is verified on first access (or when it changes), not for each
        // TextView or recomposition. Release bytes remain pinned by manifest SHA.
        val valid = font.isFile && stamp.first == spec.size &&
            (verifiedFonts[path] == stamp || sha(font).equals(spec.hash, true))
        if (!valid) {
            val tmp = File(dir, "$key.tmp")
            try {
                open(context, path)?.use { input ->
                    tmp.outputStream().buffered().use { output -> input.copyTo(output, 65536) }
                } ?: throw FileNotFoundException("Нет QPC-шрифта: $path")
                require(tmp.length() == spec.size && sha(tmp).equals(spec.hash, true)) {
                    "SHA-256 шрифта не совпадает: $path"
                }
                if (font.exists() && !font.delete()) throw IllegalStateException("Не удалось заменить TTF")
                if (!tmp.renameTo(font)) throw IllegalStateException("Не удалось установить TTF")
            } finally { tmp.delete() }
        }
        val face = Typeface.createFromFile(font)
        val newStamp = font.length() to font.lastModified()
        verifiedFonts[path] = newStamp
        faces[path] = CachedFace(newStamp.first, newStamp.second, face)
        // Prune only on a cache miss, not whenever the UI requests a font.
        val all = dir.listFiles()?.filter { it.isFile && it.extension == "ttf" }
            ?.sortedByDescending { it.lastModified() }.orEmpty()
        var accumulated = 0L
        for ((n, file) in all.withIndex()) {
            accumulated += file.length()
            if (n >= MAX_FONT_CACHE_FILES || accumulated > MAX_FONT_CACHE_BYTES) {
                file.delete()
            }
        }
        return face
    }
}
