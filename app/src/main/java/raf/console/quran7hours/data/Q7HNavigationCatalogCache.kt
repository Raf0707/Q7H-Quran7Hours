package raf.console.quran7hours.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * One process-wide canonical index for the entire reader, audio, bookmarks and Contents.
 * Decodes verse_page_index_q7h.json only on Dispatchers.IO. Do not call this
 * from composable remember{}, AndroidView.update or pointerInput handlers.
 */
internal object Q7HNavigationCatalogCache {
    private val lock = Any()
    @Volatile private var catalog: QuranV4PageCatalog? = null
    @Volatile private var pageSource: QuranNavigationPageSource? = null

    suspend fun v4(context: Context): QuranV4PageCatalog = withContext(Dispatchers.IO) {
        catalog ?: synchronized(lock) {
            catalog ?: QuranV4PageCatalog(context.applicationContext).also { catalog = it }
        }
    }

    /** Volatile snapshot only; no parsing, lock or disk access on UI. */
    fun cachedSource(): QuranNavigationPageSource? = pageSource

    suspend fun source(context: Context): QuranNavigationPageSource = withContext(Dispatchers.IO) {
        pageSource ?: synchronized(lock) {
            pageSource ?: QuranNavigationPageSource(context.applicationContext,
                catalog ?: QuranV4PageCatalog(context.applicationContext).also { catalog = it }
            ).also { pageSource = it }
        }
    }
}
