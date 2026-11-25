package raf.console.quran7hours.ui

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import raf.console.quran7hours.data.TafsirStore

/**
 * A page is exposed atomically: Azan.ru verses + verified QPC glyphs + loaded font faces.
 * This prevents Unicode verses appearing and then changing to QPC a second later.
 */
internal data class QpcPreparedPage(
    val verses: List<TafsirStore.Verse>,
    val qpc: Map<Pair<Int, Int>, OriginalQpcAyah>,
    val introductions: List<TafsirStore.SurahIntroduction> = emptyList()
)

internal object QpcPreparedPages {
    private val lock = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var repo: OriginalQpcTafsirRepository? = null
    private var owner: Context? = null
    private var warmJob: Job? = null
    private val ready = object : LinkedHashMap<Int, QpcPreparedPage>(6, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, QpcPreparedPage>?): Boolean = size > 5
    }
    // Prepared QPC text and warmed font faces have different lifecycles.
    // Neighbor pages can preparse metadata without generating four color/font
    // combinations that may never be displayed.
    private val fontsReady = HashSet<Int>()

    private suspend fun readPage(context: Context, store: TafsirStore, number: Int,
                                 warmFonts: Boolean): QpcPreparedPage = withContext(Dispatchers.IO) {
        val app = context.applicationContext
        lock.lock()
        try {
            currentCoroutineContext().ensureActive()
            if (owner !== app) {
                owner = app
                repo = OriginalQpcTafsirRepository(app)
                synchronized(ready) { ready.clear() }
                fontsReady.clear()
            }
            val cached = synchronized(ready) { ready[number] }
            if (cached != null) {
                if (warmFonts && number !in fontsReady) {
                    warmOriginalQpcFonts(app, cached.qpc.values)
                    warmAdjustableQpcFonts(app, cached.qpc.values)
                    fontsReady.add(number)
                }
                return@withContext cached
            }
            val readingPage = store.readingPage(number)
            currentCoroutineContext().ensureActive()
            val verses = readingPage?.verses.orEmpty()
            val qpc = repo!!.forPage(number, verses)
            currentCoroutineContext().ensureActive()
            if (warmFonts) {
                warmOriginalQpcFonts(app, qpc.values)
                warmAdjustableQpcFonts(app, qpc.values)
                fontsReady.add(number)
            }
            val result = QpcPreparedPage(verses, qpc, readingPage?.introductions.orEmpty())
            synchronized(ready) {
                ready[number] = result
                // Limit both the payload and its warmed-state bookkeeping.
                fontsReady.retainAll(ready.keys)
            }
            result
        } finally { lock.unlock() }
    }

    suspend fun page(context: Context, store: TafsirStore, number: Int): QpcPreparedPage =
        readPage(context, store, number, warmFonts = true)

    /** Reference uses the same verified glyph data without warming unrelated V2/V4 faces. */
    suspend fun referenceAyah(context: Context, store: TafsirStore, surah: Int, ayah: Int): OriginalQpcAyah? {
        val catalog = raf.console.quran7hours.data.Q7HNavigationCatalogCache.v4(context)
        val page = catalog.pageOf(surah, ayah) ?: return null
        val ref = surah to ayah
        for (candidate in listOf(page, page - 1, page + 1).filter { it in 1..604 }) {
            currentCoroutineContext().ensureActive()
            val result = readPage(context, store, candidate, warmFonts = false).qpc[ref]
            if (result != null) return result
        }
        return null
    }

    fun cached(number: Int): QpcPreparedPage? = synchronized(ready) { ready[number] }

    /** Latest swipe wins. Old neighbor-preload jobs must not queue behind the current page. */
    fun start(context: Context, store: TafsirStore, currentPage: Int) {
        if (currentPage !in 1..604) return
        warmJob?.cancel()
        warmJob = scope.launch {
            try {
                // Leave the first few frames and bitmap decoding uncontended.
                // When swiping rapidly, the superseded job is cancelled here.
                delay(350L)
                currentCoroutineContext().ensureActive()
                // Decode and swipe must take priority over QPC font generation.
                // Reading pages in the Mushaf does not display those font faces.
                readPage(context, store, currentPage, warmFonts = false)
                currentCoroutineContext().ensureActive()
                if (currentPage < 604) readPage(context, store, currentPage + 1, warmFonts = false)
                currentCoroutineContext().ensureActive()
                if (currentPage > 1) readPage(context, store, currentPage - 1, warmFonts = false)
                // Wait for the user to stop paging before warming TTFs. The
                // current job is cancelled immediately when the next page arrives.
                delay(650L)
                currentCoroutineContext().ensureActive()
                readPage(context, store, currentPage, warmFonts = true)
            } catch (_: kotlinx.coroutines.CancellationException) {
                // A newer page is already being prepared.
            } catch (e: Exception) {
                Log.w("QpcWarmup", "QPC preloading failed on page $currentPage", e)
            }
        }
    }

}
