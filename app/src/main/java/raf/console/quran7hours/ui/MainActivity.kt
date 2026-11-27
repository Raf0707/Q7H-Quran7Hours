package raf.console.quran7hours.ui

import android.net.Uri
import android.os.Bundle
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.platform.LocalDensity
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.withLock
import raf.console.quran7hours.data.*
import raf.console.quran7hours.media.*
import raf.console.quran7hours.media.PrefacePart

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView)
            .hide(WindowInsetsCompat.Type.statusBars())
        // Restore validated user data BEFORE opening any preferences or SQLite databases.
        // If restoration fails, Q7HBackupManager restores the pre-import files.
        try {
            val applied = Q7HBackupManager.applyPendingRestore(this)
            if (applied) getSharedPreferences("q7h_install_flow", MODE_PRIVATE)
                .edit().remove("restore_error").commit()
        } catch (error: Exception) {
            Log.e("Q7HBackup", "Cannot restore pending backup", error)
            getSharedPreferences("q7h_install_flow", MODE_PRIVATE).edit()
                .putString("restore_error", error.localizedMessage ?: "Резервная копия не восстановлена")
                .commit()
        }
        // Only old incomplete EXPORT cache is removed; never delete recovery ZIP, SQLite,
        // restored drawings or the Download/Q7H/reserve_copy.json file.
        lifecycleScope.launch(Dispatchers.IO) {
            Q7HBackupManager.cleanupAbandonedExportCache(this@MainActivity)
        }
        setContent { AssetInstallGate { Quran7HoursScreen(this) } }
    }

    override fun onStop() {
        super.onStop()
        // Captures new preference files or annotation writes that do not have
        // a direct listener yet. Never include downloaded static asset packs.
        if (getSharedPreferences("q7h_install_flow", MODE_PRIVATE)
                .getBoolean("user_data_ready", false))
            raf.console.quran7hours.data.Q7HBackupSchedule.requestSnapshot(this)
    }
}

private enum class DrawerSection { CONTENTS, BOOKMARKS, NOTES, SUBJECT_INDEX }
private data class Q7HReaderSelectedAyah(val surah: Int, val ayah: Int, val page: Int)

/**
 * Normalized positions are stored in SharedPreferences (and included in user backups).
 * The floating square has a visible edge margin, while the full editor uses all
 * available drag space. These same bounds are used for BOTH placement and dragging,
 * preventing the square from jumping when the saved position is restored.
 */
private data class Q7HInkPositionBounds(
    val startX: Float,
    val startY: Float,
    val travelX: Float,
    val travelY: Float
) {
    fun xAt(normalized: Float): Float = startX + normalized.coerceIn(0f, 1f) * travelX
    fun yAt(normalized: Float): Float = startY + normalized.coerceIn(0f, 1f) * travelY
    fun normalizedX(pixel: Float): Float =
        if (travelX > 0f) ((pixel - startX) / travelX).coerceIn(0f, 1f) else .5f
    fun normalizedY(pixel: Float): Float =
        if (travelY > 0f) ((pixel - startY) / travelY).coerceIn(0f, 1f) else .5f
}

private fun q7hInkPositionBounds(
    host: IntSize,
    panel: IntSize,
    square: Boolean,
    density: Float
): Q7HInkPositionBounds {
    val roomX = (host.width - panel.width).coerceAtLeast(0).toFloat()
    val roomY = (host.height - panel.height).coerceAtLeast(0).toFloat()
    if (!square) return Q7HInkPositionBounds(0f, 0f, roomX, roomY)
    // Reserve margins INSIDE the viewport, also on devices with display cutouts.
    // If the viewport is very small, scale margins down rather than hiding content.
    val left = minOf(16f * density, roomX / 2f)
    val right = minOf(16f * density, (roomX - left).coerceAtLeast(0f))
    val top = minOf(12f * density, roomY / 2f)
    val bottom = minOf(28f * density, (roomY - top).coerceAtLeast(0f))
    return Q7HInkPositionBounds(
        left, top,
        (roomX - left - right).coerceAtLeast(0f),
        (roomY - top - bottom).coerceAtLeast(0f)
    )
}

/** A UI snapshot ensures both players are observed independently by Compose. */
data class PlaybackSnapshot(
    val mediaId: String = "",
    val playing: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val ended: Boolean = false,
    val seekable: Boolean = false,
    val error: String? = null
)

private fun snapshot(player: MediaController?): PlaybackSnapshot = if (player == null) PlaybackSnapshot() else
    PlaybackSnapshot(
        mediaId = player.currentMediaItem?.mediaId.orEmpty(),
        // Reflect a user's Play command immediately, even while Media3 buffers.
        // `isPlaying` is false until STATE_READY and previously delayed the icon.
        playing = player.playWhenReady && player.currentMediaItem != null &&
            player.playbackState != Player.STATE_ENDED,
        positionMs = player.currentPosition.coerceAtLeast(0L),
        durationMs = player.duration.takeIf { it > 0 && it != C.TIME_UNSET } ?: 0L,
        ended = player.playbackState == Player.STATE_ENDED,
        seekable = player.isCurrentMediaItemSeekable,
        error = player.playerError?.let { error ->
            val cause = generateSequence(error as Throwable) { it.cause }.last()
            when (cause) {
                is java.io.EOFException ->
                    "Запись MP3 прочитана не полностью. Проверьте загруженный архив в разделе ресурсов."
                else -> cause.localizedMessage ?: error.localizedMessage ?: "Неизвестная ошибка плеера"
            }
        }
    )

/** Snapshot built on IO. The Room constructor performs several migrations and
 * cannot be invoked from Compose composition without blocking first paint. */
private data class Q7HReaderStartup(
    val database: LearningDatabase,
    val bookmarks: List<LearningBookmark>,
    val types: List<BookmarkType>,
    val notes: List<LearningNote>,
    val initialInk: Map<Int, List<InkStroke>>,
    val initialPalette: List<InkPaletteColor>,
    val timings: TimingCatalog
)

@Composable
private fun Quran7HoursScreen(activity: MainActivity) {
    val app = LocalContext.current.applicationContext
    var startupError by remember { mutableStateOf<String?>(null) }
    val prepared by produceState<Q7HReaderStartup?>(null, app) {
        try {
            value = withContext(Dispatchers.IO) {
                Q7HPackedAssetStore.prepare(app)
                // The canonical index is shared across all reader panels; first read is on IO.
                Q7HNavigationCatalogCache.v4(app)
                val database = LearningDatabase(app)
                database.migrateLegacyBookmarks()
                val first = UserPreferences(app).lastPage
                val ink = (first - 2..first + 2).filter { it in 1..604 }
                    .associateWith { database.loadInk(it) }
                Q7HReaderStartup(database, database.bookmarks(), database.types(),
                    database.notes(), ink, database.inkColors(), TimingCatalog(app))
            }
        } catch (failure: Exception) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            Log.e("Q7HStartup", "Unable to prepare reading data", failure)
            startupError = failure.localizedMessage ?: "Ошибка подготовки данных"
        }
    }
    if (prepared == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (startupError == null) CircularProgressIndicator()
            else Text("Не удалось открыть данные: $startupError", Modifier.padding(24.dp))
        }
    } else {
        Quran7HoursScreenReady(activity, prepared!!)
    }
}

@OptIn(ExperimentalMaterial3Api::class, androidx.media3.common.util.UnstableApi::class)
@Composable
private fun Quran7HoursScreenReady(activity: MainActivity, startup: Q7HReaderStartup) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { UserPreferences(context) }
    val mushaf = remember { MushafStore(context) }
    val learningDb = startup.database
    val catalogDetails = remember { CatalogDetails(context) }
    val tafsir = remember { TafsirStore(context) }
    val quranScript = remember { TafsirQuranScript(context) }
    val wordStore = remember { WordByWordStore(context) }
    val reciterRepository = remember(context.applicationContext) { ReciterRepository(context.applicationContext) }
    val timings = startup.timings
    val hadrConnection = remember { AudioConnection(context, AudioChannel.HADR) }
    val ayahConnection = remember { AudioConnection(context, AudioChannel.AYAH) }
    val hafizConnection = remember { AudioConnection(context, AudioChannel.HAFIZ) }

    var hadrController by remember { mutableStateOf<MediaController?>(null) }
    var ayahController by remember { mutableStateOf<MediaController?>(null) }
    var hafizController by remember { mutableStateOf<MediaController?>(null) }
    var hadrSnapshot by remember { mutableStateOf(PlaybackSnapshot()) }
    var ayahSnapshot by remember { mutableStateOf(PlaybackSnapshot()) }
    var hafizSnapshot by remember { mutableStateOf(PlaybackSnapshot()) }
    var separateHafiz by remember { mutableStateOf(prefs.separateHafizPlayer) }
    var hafizMode by remember { mutableStateOf(AyahEndMode.entries.firstOrNull {
        it.name == prefs.hafizEndMode } ?: AyahEndMode.STOP) }
    // Persisted catalog is available immediately; GitHub is only a background refresh.
    var reciters by remember { mutableStateOf(reciterRepository.cached()) }
    var reciterError by remember { mutableStateOf("") }
    var recitersRequested by remember { mutableStateOf(false) }
    var selectedReciter by remember { mutableStateOf(prefs.selectedReciter) }
    var ayahMode by remember { mutableStateOf(AyahEndMode.entries.firstOrNull { it.name == prefs.ayahEndMode } ?: AyahEndMode.STOP) }

    // The displayed sheet is nullable; the selected section is independent and persistent.
    var sheet by remember { mutableStateOf<SheetSection?>(null) }
    var readerSettingsStart by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(sheet) {
        if(sheet!=SheetSection.SETTINGS) readerSettingsStart=null
        if(sheet!=SheetSection.TAFSIR) Q7HAyahJumpBus.pending?.takeIf { it.play }?.let(Q7HAyahJumpBus::finish)
    }
    val sheetVisibility=remember(context.applicationContext){
        SharedQ7HSheetVisibility.get(context.applicationContext)
    }
    val visibleSections=sheetVisibility.order.filter { sheetVisibility.value.includes(it) || it==sheet }.map { it to it.title() }
    var preferredSheet by remember {
        mutableStateOf(SheetSection.entries.firstOrNull { it.name == prefs.lastSheetSection }
            ?: SheetSection.AUDIO)
    }
    var audioSegment by remember {
        mutableStateOf(QuranCatalog.Segment.entries.firstOrNull {
            it.name == prefs.lastAudioSegment
        } ?: QuranCatalog.Segment.SURAH)
    }
    var themeMode by remember { mutableStateOf(prefs.nightMode) }
    var palette by remember { mutableIntStateOf(prefs.palette) }
    var contrast by remember { mutableStateOf(prefs.contrastLevel) }
    var tajweed by remember { mutableStateOf(prefs.tajweed) }
    var autoFlip by remember { mutableStateOf(prefs.autoFlip) }
    var keepAwake by remember { mutableStateOf(prefs.keepAwake) }
    var notice by remember { mutableStateOf("") }
    var ayahFeedback by remember { mutableStateOf("") }
    var ayahFeedbackSerial by remember { mutableIntStateOf(0) }
    fun showBriefAyahFeedback(message: String) {
        ayahFeedback = message
        ayahFeedbackSerial++
    }
    LaunchedEffect(ayahFeedbackSerial) {
        if (ayahFeedbackSerial > 0) {
            delay(1200L)
            ayahFeedback = ""
        }
    }
    var bookmarks by remember(learningDb) { mutableStateOf(startup.bookmarks) }
    var bookmarkTypes by remember(learningDb) { mutableStateOf(startup.types) }
    var learningNotes by remember(learningDb) { mutableStateOf(startup.notes) }
    val learningWriteMutex = remember(learningDb) { kotlinx.coroutines.sync.Mutex() }
    // User actions must never wait for Room. Capture all inputs on Main,
    // serialize transactions on IO, then publish one consistent UI snapshot.
    fun writeLearningData(write: () -> Unit) {
        scope.launch {
            try {
                val (types, marks, notes) = withContext(Dispatchers.IO) {
                    learningWriteMutex.lock()
                    try {
                        write()
                        Triple(learningDb.types(), learningDb.bookmarks(), learningDb.notes())
                    } finally { learningWriteMutex.unlock() }
                }
                bookmarkTypes = types
                bookmarks = marks
                learningNotes = notes
            } catch (failure: Exception) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                Log.e("Q7HLearning", "Unable to save user data", failure)
                notice = "Не удалось сохранить данные. Проверьте свободное место."
            }
        }
    }
    // Types come from the startup snapshot and are refreshed by writeLearningData.
    // Re-querying Room on *every popup open* caused an unnecessary IO task and
    // a second recomposition just when the user expected the popup to appear.
    var bookmarkMenu by remember { mutableStateOf(false) }
    var typeEditor by remember { mutableStateOf<BookmarkType?>(null) }
    var newTypeEditor by remember { mutableStateOf(false) }
    var noteEditor by remember { mutableStateOf<LearningNote?>(null) }
    var inkEditing by remember { mutableStateOf(false) }
    // Contextual ayah actions are available directly on the Mushaf page.
    var readerAyah by remember { mutableStateOf<Q7HReaderSelectedAyah?>(null) }
    var readerActionMenu by remember { mutableStateOf<Q7HReaderActionMenu?>(null) }
    var readerBookmarkRef by remember { mutableStateOf<Pair<Int,Int>?>(null) }
    var readerBookmarkOpen by remember { mutableStateOf(false) }
    var pendingTafsirAudio by remember { mutableStateOf<Pair<Int,Int>?>(null) }
    fun requestReaderBookmark(surah:Int,ayah:Int) {
        readerAyah=null;readerBookmarkRef=surah to ayah;readerBookmarkOpen=true
    }
    var readerPaletteY by remember { mutableFloatStateOf(prefs.readerQuickPaletteY) }
    var readerPaletteMeasured by remember { mutableStateOf(IntSize.Zero) }
    var readerPaletteTop by remember { mutableIntStateOf(0) }
    var ayahFeedbackMeasured by remember { mutableStateOf(IntSize.Zero) }
    var readerPlayerRect by remember { mutableStateOf<IntRect?>(null) }
    var readerAudioAyah by remember { mutableStateOf<Q7HReaderSelectedAyah?>(null) }
    var pendingReaderAudio by remember { mutableStateOf<Q7HReaderSelectedAyah?>(null) }
    var readerEraser by remember { mutableStateOf(false) }
    var showInk by remember { mutableStateOf(prefs.inkVisible) }
    var inkTool by remember { mutableStateOf(prefs.inkDefaultTool) }
    var readerRequestedInkTool by remember { mutableStateOf<String?>(null) }
    // Settings are changed in another sheet while MainActivity remains composed.
    LaunchedEffect(inkEditing) {
        if (inkEditing) { inkTool = readerRequestedInkTool ?: prefs.inkDefaultTool; readerRequestedInkTool=null }
    }
    var inkColor by remember { mutableLongStateOf(prefs.inkSelectedColor) }
    var inkSize by remember { mutableFloatStateOf(prefs.inkStrokeSize) }
    var inkPalette by remember(learningDb) { mutableStateOf(startup.initialPalette) }
    var inkToolbarState by remember { mutableStateOf(prefs.inkToolbarState) }
    var inkPanelX by remember { mutableFloatStateOf(prefs.inkPanelX.takeIf { it.isFinite() }?.coerceIn(0f,1f) ?: 0.5f) }
    var inkPanelY by remember { mutableFloatStateOf(prefs.inkPanelY.takeIf { it.isFinite() }?.coerceIn(0f,1f) ?: 0.5f) }
    var inkSquareX by remember { mutableFloatStateOf(prefs.inkSquareX.takeIf { it.isFinite() }?.coerceIn(0f,1f) ?: 0.5f) }
    var inkSquareY by remember { mutableFloatStateOf(prefs.inkSquareY.takeIf { it.isFinite() }?.coerceIn(0f,1f) ?: 0.5f) }
    fun resetInkPosition() {
        inkPanelX = .5f; inkPanelY = .77f
        inkSquareX = .5f; inkSquareY = 1f
        prefs.inkPanelX = inkPanelX; prefs.inkPanelY = inkPanelY
        prefs.inkSquareX = inkSquareX; prefs.inkSquareY = inkSquareY
    }
    var inkPanelSize by remember { mutableStateOf(IntSize.Zero) }
    var inkHostSize by remember { mutableStateOf(IntSize.Zero) }
    // Once layout is measured, use device pixels (not dp) for decoding the page.
    // Tablets therefore keep their original WebP detail instead of upscaling a
    // downsampled phone bitmap. Source images cannot gain pixels they lack.
    val mushafDecodeWidth = Q7HMushafDecodePolicy.targetWidth(inkHostSize.width)
    val mushafDecodeHeight = Q7HMushafDecodePolicy.targetHeight(inkHostSize.height)
    var inkDraft by remember { mutableStateOf<InkStroke?>(null) }
    var inkExitPrompt by remember { mutableStateOf(false) }
    var lastInkDraftWrite by remember { mutableLongStateOf(0L) }
    val inkDensity = LocalDensity.current
    fun persistInkPosition() {
        if(inkToolbarState=="square") {
            prefs.inkSquareX=inkSquareX; prefs.inkSquareY=inkSquareY
        } else { prefs.inkPanelX=inkPanelX; prefs.inkPanelY=inkPanelY }
        prefs.inkToolbarState=inkToolbarState
    }
    fun inkMove(dxPx:Float,dyPx:Float) {
        val square = inkToolbarState == "square"
        val bounds = q7hInkPositionBounds(
            inkHostSize, inkPanelSize, square, inkDensity.density
        )
        val posX = if (square) inkSquareX else inkPanelX
        val posY = if (square) inkSquareY else inkPanelY
        val xx = bounds.xAt(posX)
        val yy = bounds.yAt(posY) + dyPx
        val beyond = with(inkDensity) { 18.dp.toPx() }
        if (!square && (yy < -beyond || yy > bounds.travelY + beyond)) {
            // Keep the user's last square location even when the full palette
            // is dragged outside its safe area.
            inkToolbarState = "square"
            persistInkPosition()
        } else if (square) {
            inkSquareX = .5f
            inkSquareY = bounds.normalizedY(yy)
        } else {
            inkPanelX = .5f
            inkPanelY = bounds.normalizedY(yy)
        }
    }
    var clearInkDialog by remember { mutableStateOf(false) }
    var showToolbarPageJump by rememberSaveable { mutableStateOf(false) }
    // Incrementing request numbers lets each panel open its own range dialog from the persistent dock.
    var bottomRangeSerial by remember { mutableIntStateOf(0) }
    var bottomRangeSection by remember { mutableStateOf(SheetSection.AUDIO) }
    fun requestBottomRange(target: SheetSection) {
        bottomRangeSection = target
        bottomRangeSerial++
    }

    var drawerTab by remember { mutableStateOf(DrawerSection.entries.firstOrNull {
        it.name == prefs.navigationDrawerSection
    } ?: DrawerSection.CONTENTS) }
    var notesSegment by remember { mutableIntStateOf(prefs.navigationDrawerNotesTab) }
    var bookmarkSegment by remember { mutableIntStateOf(prefs.navigationDrawerBookmarkTab) }
    var bookmarkFilter by remember { mutableStateOf(prefs.navigationDrawerBookmarkFilter) }
    var bookmarkDescending by remember { mutableStateOf(prefs.navigationDrawerBookmarkDescending) }
    // Keep saveable scroll/view state for visited sections without composing all of them at once.
    val drawerContentState = rememberSaveableStateHolder()
    val liveBookmarkTypes by learningDb.bookmarkTypesFlow.collectAsState()
    var knownBookmarkTypeIds by remember(learningDb) { mutableStateOf(startup.types.map { it.id }.toSet()) }
    LaunchedEffect(liveBookmarkTypes) {
        val liveIds = liveBookmarkTypes.map { it.id }.toSet()
        val removedIds = knownBookmarkTypeIds - liveIds
        knownBookmarkTypeIds = liveIds
        removedIds.forEach { Q7HAyahCategoryStore.removeType(context, it) }
        if (bookmarkTypes != liveBookmarkTypes) {
            bookmarkTypes = liveBookmarkTypes
            val byId = liveBookmarkTypes.associateBy { it.id }
            bookmarks = bookmarks.mapNotNull { mark -> byId[mark.typeId]?.let { mark.copy(type = it) } }
        }
        val remainingFilter = bookmarkFilter.intersect(liveIds)
        if (remainingFilter != bookmarkFilter) {
            bookmarkFilter = remainingFilter
            prefs.navigationDrawerBookmarkFilter = remainingFilter
        }
    }
    var drawerSegment by remember { mutableStateOf(prefs.navigationDrawerSegment) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val pager = rememberPagerState(initialPage = prefs.lastPage - 1, pageCount = { QuranCatalog.TOTAL_PAGES })
    val page = pager.currentPage + 1
    LaunchedEffect(page) {
        readerActionMenu=null; readerBookmarkOpen=false; readerBookmarkRef=null
        readerAyah = null
        readerEraser = false
        pendingReaderAudio = null
    }
    Q7HReaderOptions.load(context)
    Q7HBottomNavSettings.load(context)
    val bottomNavigation = Q7HBottomNavSettings.enabled
    val diaryConnection = if(separateHafiz) hafizConnection else ayahConnection
    val diaryController = if(separateHafiz) hafizController else ayahController
    val diarySnapshot = if(separateHafiz) hafizSnapshot else ayahSnapshot
    // Tafsir/Hafiz rows contain only play/pause buttons, not seek sliders.
    // Updating every row for each 800ms audio-position tick causes scroll jank.
    // Keep the actual position in the floating player; pass a stable status-only
    // snapshot to the two verse lists.
    val ayahListSnapshot = remember(ayahSnapshot.mediaId, ayahSnapshot.playing,
        ayahSnapshot.ended, ayahSnapshot.error) {
        ayahSnapshot.copy(positionMs = 0L, durationMs = 0L)
    }
    val diaryListSnapshot = remember(diarySnapshot.mediaId, diarySnapshot.playing,
        diarySnapshot.ended, diarySnapshot.error) {
        diarySnapshot.copy(positionMs = 0L, durationMs = 0L)
    }
    val diaryMode = if(separateHafiz) hafizMode else ayahMode
    LaunchedEffect(page) { QpcPreparedPages.start(context.applicationContext,tafsir,page) }
    LaunchedEffect(sheetVisibility.value) {
        if(sheet!=null && !sheetVisibility.value.includes(sheet!!)) {
            sheet=SheetSection.SETTINGS
            preferredSheet=SheetSection.SETTINGS
            prefs.lastSheetSection=SheetSection.SETTINGS.name
        }
    }
    // The exact same stroke list is shared by the active page and its pager leaf.
    // This prevents the previous page from losing its covers midway through a swipe.
    val inkPageCache = remember(learningDb) {
        mutableMapOf<Int, androidx.compose.runtime.snapshots.SnapshotStateList<InkStroke>>()
    }
    // Reading annotations through the synchronous Room facade while a pager leaf
    // is composed causes UI-thread stalls. Prefetch neighboring page snapshots
    // on IO. A page already edited in memory always takes precedence.
    val prefetchedInk = remember(learningDb) {
        java.util.concurrent.ConcurrentHashMap<Int, List<InkStroke>>().apply {
            putAll(startup.initialInk)
        }
    }
    val loadedInk = remember(learningDb) {
        mutableStateMapOf<Int, Boolean>().apply {
            startup.initialInk.keys.forEach { this[it] = true }
        }
    }
    // The drawing layer must never synchronously read Room during composition,
    // first tap or pager scroll. Empty lists are temporary view state, never
    // persisted until the canonical Room snapshot has been loaded.
    fun strokesForPage(number: Int): androidx.compose.runtime.snapshots.SnapshotStateList<InkStroke> =
        inkPageCache.getOrPut(number) {
            mutableStateListOf<InkStroke>().also { list ->
                prefetchedInk.remove(number)?.let { stored ->
                    list.addAll(stored)
                }
            }
        }
    // Current page first, then both neighbors; do all DB/JSON work on IO.
    // Result assignment is on Main (Compose snapshot state is not mutated from IO).
    LaunchedEffect(page, learningDb) {
        val targets = listOf(page, page + 1, page - 1, page + 2, page - 2)
            .filter { it in 1..604 && loadedInk[it] != true }
        for (candidate in targets) {
            val stored = withContext(Dispatchers.IO) { learningDb.loadInk(candidate) }
            if (loadedInk[candidate] != true) {
                val state = strokesForPage(candidate)
                // Gestures are gated until load; do not overwrite live edits.
                if (state.isEmpty()) state.addAll(stored)
                loadedInk[candidate] = true
            }
        }
    }
    val inkStrokes = remember(page) { strokesForPage(page) }
    val inkUndoHistory = remember(page) { mutableStateListOf<List<InkStroke>>() }
    val inkRedoHistory = remember(page) { mutableStateListOf<List<InkStroke>>() }
    var inkCheckpoint by remember(page) { mutableStateOf(inkStrokes.toList()) }
    val inkSessionSnapshots=remember { mutableStateMapOf<Int,List<InkStroke>>() }
    // Associate cross-page mask changes with the actual undo snapshot object,
    // rather than the contents (different operations may have identical ink).
    data class CoverHistory(val before: Map<Int,List<InkStroke>>,val after: Map<Int,List<InkStroke>>)
    val coverUndo=remember(page) { java.util.IdentityHashMap<List<InkStroke>,CoverHistory>() }
    val coverRedo=remember(page) { java.util.IdentityHashMap<List<InkStroke>,CoverHistory>() }
    val coverMutex=remember { kotlinx.coroutines.sync.Mutex() }
    val coverEpoch=remember { java.util.concurrent.atomic.AtomicLong(0L) }
    var smartUndoBefore by remember { mutableStateOf<Map<Int,List<InkStroke>>?>(null) }
    var smartUndoAfter by remember { mutableStateOf<Map<Int,List<InkStroke>>?>(null) }
    var smartRedoAfter by remember { mutableStateOf<Map<Int,List<InkStroke>>?>(null) }
    var smartRedoBefore by remember { mutableStateOf<Map<Int,List<InkStroke>>?>(null) }
    // A fast double may already modify markers when the third tap arrives.
    // Store only smart-marker overlays (never hand-drawn notes) for precise rollback.
    var optimisticDoubleMarks by remember {
        mutableStateOf<Triple<Int,Long,Map<Int,List<InkStroke>>>?>(null)
    }
    // The third tap inherits the state BEFORE the speculative double tap.
    // Do not delete a newly created highlight only to re-create it (visible flicker).
    var paletteTripleBefore by remember {
        mutableStateOf<Triple<Int,Long,Map<Int,List<InkStroke>>>?>(null)
    }
    var inkSessionBaseline by remember(page) { mutableStateOf(inkStrokes.toList()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentInkPage = rememberUpdatedState(page)
    val currentInkLoaded = rememberUpdatedState(loadedInk[page] == true)
    val currentInkStrokes = rememberUpdatedState(inkStrokes)
    val currentInkDraft = rememberUpdatedState(inkDraft)
    DisposableEffect(lifecycleOwner, learningDb) {
        val observer = LifecycleEventObserver { _, event ->
            if ((event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) &&
                currentInkLoaded.value) {
                // Never persist an empty placeholder before Room has loaded the page.
                val closingPage = currentInkPage.value
                val snapshot = currentInkStrokes.value.toList() + listOfNotNull(currentInkDraft.value)
                learningDb.queueInkSave(closingPage, snapshot)
                activity.lifecycleScope.launch(Dispatchers.IO) {
                    runCatching { learningDb.flushInkWrites() }
                        .onFailure { Log.e("Q7HInk", "Unable to flush notes on pause", it) }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    // Back always gives an explicit save/discard choice; Android process death
    // cannot erase completed strokes, which are persisted after each gesture.
    BackHandler(enabled=inkEditing && !inkExitPrompt) { inkExitPrompt=true }
    if(inkExitPrompt) AlertDialog(
        onDismissRequest={inkExitPrompt=false},
        title={Text("Сохранить изменения?")},
        text={Text("Графические пометки можно сохранить или выйти без новых изменений.")},
        confirmButton={TextButton(onClick={
            learningDb.queueInkSave(page,inkStrokes.toList()+listOfNotNull(inkDraft))
            inkDraft=null; inkEditing=false; inkExitPrompt=false
            inkSessionSnapshots.clear()
            smartUndoBefore=null;smartUndoAfter=null;smartRedoAfter=null;smartRedoBefore=null
        }){Text("Сохранить")}},
        dismissButton={Row {
            TextButton(onClick={
                inkSessionSnapshots.forEach { (changedPage, original) ->
                    val list=strokesForPage(changedPage)
                    list.clear();list.addAll(original)
                    learningDb.queueInkSave(changedPage,original)
                }
                inkCheckpoint=inkStrokes.toList()
                inkUndoHistory.clear();inkRedoHistory.clear();coverUndo.clear();coverRedo.clear()
                inkDraft=null;inkEditing=false;inkExitPrompt=false
                inkSessionSnapshots.clear()
                smartUndoBefore=null;smartUndoAfter=null;smartRedoAfter=null;smartRedoBefore=null
            }){Text("Без сохранения")}
            TextButton(onClick={inkExitPrompt=false}){Text("Отмена")}
        }}
    )
    LaunchedEffect(inkToolbarState, inkPanelSize, inkHostSize) {
        if(inkHostSize.width>0 && inkHostSize.height>0 &&
            inkPanelSize.width>0 && inkPanelSize.height>0 && inkToolbarState!="square" &&
            (inkPanelSize.width>inkHostSize.width || inkPanelSize.height>inkHostSize.height)) {
            if (inkToolbarState == "expanded") {
                inkToolbarState = "collapsed"
                inkPanelY = 0f
            } else {
                inkToolbarState = "square"
                // The last manually selected square position remains unchanged.
            }
            persistInkPosition()
        }
    }
    LaunchedEffect(inkEditing) {
        if (inkEditing && !prefs.inkPositionRecoveredV5) {
            // One-time recovery: safely show the full palette from its TOP edge.
            // Later user positioning is always respected, including in backups.
            inkToolbarState = "expanded"
            inkPanelX = .5f
            inkPanelY = .03f
            prefs.inkPanelX = inkPanelX
            prefs.inkPanelY = inkPanelY
            persistInkPosition()
            prefs.inkPositionRecoveredV5 = true
        }
    }
    // Sync user-edited Room palette when returning from Settings or opening drawing mode.
    LaunchedEffect(sheet, inkEditing) {
        if (sheet == null || inkEditing) inkPalette = withContext(Dispatchers.IO) {
            learningDb.inkColors()
        }
    }
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) { "dark" -> true; "light" -> false; else -> systemDark }
    val variant = mushaf.variant(dark, tajweed)
    val coverEnvironment=remember(page,variant,inkEditing,inkTool) { Any() }
    val liveCoverEnvironment=rememberUpdatedState(coverEnvironment)
    // Highlight the currently audible verse with the exact same Q7H smart-marker
    // geometry and settings used for double-tap selection. No permanent ink.
    val audibleVerse = remember(ayahSnapshot.mediaId, ayahSnapshot.playing, ayahSnapshot.ended) {
        val fields = ayahSnapshot.mediaId.split(':')
        val surah = fields.getOrNull(1)?.toIntOrNull()
        val ayah = fields.getOrNull(2)?.toIntOrNull()
        if (ayahSnapshot.playing && !ayahSnapshot.ended && fields.firstOrNull()=="ayah" &&
            surah!=null && ayah!=null && QuranCatalog.isValidAyah(surah,ayah))
            Q7HSmartAyahMarker.Ref(surah,ayah)
        else null
    }
    // Live values prevent an asynchronous smart selection from writing to a
    // different page or theme after the reader turns pages / changes theme.
    val liveSmartPage = rememberUpdatedState(page)
    val liveSmartVariant = rememberUpdatedState(variant)
    // Any transition away and back invalidates pending async selection results.
    val smartEnvironment = remember(page, variant, inkEditing) { Any() }
    val liveSmartEnvironment = rememberUpdatedState(smartEnvironment)
    val smartTapEpoch = remember { java.util.concurrent.atomic.AtomicLong(0L) }
    var playingSurah by remember { mutableStateOf<Int?>(null) }
    var controlsVisible by rememberSaveable { mutableStateOf(false) }
    var controlsLocked by rememberSaveable { mutableStateOf(false) }
    var canvasColor by remember { mutableStateOf(if (dark) Color.Black else Color.White) }
    var themeReveal by remember { mutableStateOf<ThemeRevealFrame?>(null) }
    val themeRevealProgress = remember { Animatable(0f) }
    var themeRevealBusy by remember { mutableStateOf(false) }
    LaunchedEffect(dark, canvasColor) {
        // System bar updates are platform calls; do not repeat them on every
        // Media3 position tick, scroll recomposition or ink pointer movement.
        // Navigation bar is the same shade as the page, not a grey/teal strip.
        @Suppress("DEPRECATION")
        activity.window.navigationBarColor = canvasColor.toArgb()
        WindowCompat.getInsetsController(activity.window, activity.window.decorView)
            .isAppearanceLightNavigationBars = !dark
    }

    LaunchedEffect(Unit) {
        runCatching { hadrConnection.connect() }
            .onSuccess { hadrController = it }
            .onFailure { notice = "Хадр-плеер: ${it.localizedMessage}" }
    }
    LaunchedEffect(Unit) {
        runCatching { ayahConnection.connect() }
            .onSuccess { ayahController = it }
            .onFailure { notice = "Плеер аятов: ${it.localizedMessage}" }
    }
    LaunchedEffect(Unit) {
        runCatching { hafizConnection.connect() }
            .onSuccess { hafizController = it }
            .onFailure { notice = "Плеер Дневника хафиза: ${it.localizedMessage}" }
    }
    DisposableEffect(Unit) { onDispose {
        hadrConnection.close(); ayahConnection.close(); hafizConnection.close()
    } }

    // Media3 events update the three play/pause indicators as soon as the
    // controller receives the response, independent of the position timer.
    // Listeners are tied to controller lifetimes and are always detached.
    DisposableEffect(hadrController, ayahController, hafizController) {
        val hadr = hadrController
        val ayah = ayahController
        val hafiz = hafizController
        val hadrEvents = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                val next = snapshot(hadr)
                if (hadrSnapshot != next) hadrSnapshot = next
            }
        }
        val ayahEvents = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                val next = snapshot(ayah)
                if (ayahSnapshot != next) ayahSnapshot = next
            }
        }
        val hafizEvents = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                val next = snapshot(hafiz)
                if (hafizSnapshot != next) hafizSnapshot = next
            }
        }
        hadr?.addListener(hadrEvents)
        ayah?.addListener(ayahEvents)
        hafiz?.addListener(hafizEvents)
        onDispose {
            hadr?.removeListener(hadrEvents)
            ayah?.removeListener(ayahEvents)
            hafiz?.removeListener(hafizEvents)
        }
    }

    // A paused controller must not trigger recomposition of the entire reader
    // every 300 ms. Only publish changed snapshots; poll slower while idle.
    // Playback keeps an 800 ms position cadence; drags/seek events are handled
    // directly by the controls and aren't forced to wait for this ticker.
    LaunchedEffect(hadrController, ayahController, hafizController) {
        while (isActive) {
            val nextHadr = snapshot(hadrController)
            val nextAyah = snapshot(ayahController)
            val nextHafiz = snapshot(hafizController)
            if (hadrSnapshot != nextHadr) hadrSnapshot = nextHadr
            if (ayahSnapshot != nextAyah) ayahSnapshot = nextAyah
            if (hafizSnapshot != nextHafiz) hafizSnapshot = nextHafiz
            val playing = nextHadr.playing || nextAyah.playing || nextHafiz.playing
            delay(if (playing) 800L else 1600L)
        }
    }
    // Stale-while-revalidate: NEVER wait for GitHub before enabling Play.
    // Existing installations already have the last 43 validated reciters in
    // ayah_reciter_order, which PERSON mode also reads directly.
    LaunchedEffect(Unit) {
        fun applyCatalog(list: List<Reciter>) {
            if (list.isEmpty()) return
            reciters = list
            reciterError = ""
            val shatri = list.firstOrNull {
                it.repository.removePrefix("q7h_").lowercase() in
                    setOf("shatri", "abubakrshatri", "abubakrashshaatree")
            } ?: list.first()
            val oldSuwaid = selectedReciter.removePrefix("q7h_").lowercase() in
                setOf("aymansowaid", "aymansuwaid")
            val manuallySelected = prefs.manuallySelectedReciter
            val desired = when {
                manuallySelected.isNotBlank() && list.any { it.repository == manuallySelected } ->
                    manuallySelected
                selectedReciter.isBlank() || oldSuwaid ||
                    list.none { it.repository == selectedReciter } -> shatri.repository
                else -> selectedReciter
            }
            selectedReciter = desired
            if (prefs.selectedReciter != desired) prefs.selectedReciter = desired
        }
        applyCatalog(reciterRepository.cached())
        if (reciterRepository.refreshNeeded()) {
            recitersRequested = true
            reciterRepository.list().fold(
                onSuccess = { refreshed ->
                    // A transient API failure may return cached data. Never shrink
                    // the list shown in the reader / Tafsir / Hafiz UI.
                    if (refreshed.size >= reciters.size) applyCatalog(refreshed)
                },
                onFailure = { error ->
                    if (reciters.isEmpty())
                        reciterError = error.localizedMessage ?: "Нет доступного каталога чтецов"
                    else Log.w("Q7H-Reciters", "Using cached voices", error)
                }
            )
            recitersRequested = false
        }
    }

    // Priority: 1) current physical page; 2) next page; 3) previous page.
    // All verses on these pages are scheduled (not just the first eight).
    // No player.prepare(), currentMediaItem change, or auto-play is performed.
    // Compose cancels an old page-window request when the reader turns pages.
    LaunchedEffect(page, selectedReciter, reciters) {
        val reciter = reciters.firstOrNull { it.repository == selectedReciter }
            ?: return@LaunchedEffect
        val window = withContext(Dispatchers.IO) {
            val here = tafsir.page(page).map { it.surah to it.ayah }
            val next = if (page < QuranCatalog.TOTAL_PAGES)
                tafsir.page(page + 1).map { it.surah to it.ayah } else emptyList()
            val previous = if (page > 1)
                tafsir.page(page - 1).map { it.surah to it.ayah } else emptyList()
            Triple(here, next, previous)
        }
        Q7HAyahStreamCache.warmWindow(
            reciter, window.first, window.second, window.third, context.applicationContext
        )
    }

    // Double-tapping an arbitrary verse prefetches THAT exact verse separately,
    // even when many neighbouring page verses are still queued for download.
    LaunchedEffect(readerAyah, selectedReciter) {
        val chosen = readerAyah ?: return@LaunchedEffect
        val reciter = reciters.firstOrNull { it.repository == selectedReciter }
            ?: return@LaunchedEffect
        Q7HAyahStreamCache.warmSelected(
            reciter, chosen.surah, chosen.ayah, context.applicationContext
        )
    }

    LaunchedEffect(keepAwake) {
        if (keepAwake) activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }
    LaunchedEffect(page) { prefs.lastPage = page }
    // Decode immediate neighboring pages on IO threads. Swipe animation stays smooth,
    // without allocating dozens of decoded bitmaps or blocking the UI thread.
    LaunchedEffect(page, variant, mushafDecodeWidth, mushafDecodeHeight) {
        // Always decode the resumed page first. Only after it is in LRU do
        // neighbouring pages contend for IO/decode time; avoid all-604 preloads.
        mushaf.load(page, variant, mushafDecodeWidth, mushafDecodeHeight)
        withContext(Dispatchers.IO) {
            kotlinx.coroutines.coroutineScope {
                if (page < 604) launch { mushaf.load(page + 1, variant, mushafDecodeWidth, mushafDecodeHeight) }
                if (page > 1) launch { mushaf.load(page - 1, variant, mushafDecodeWidth, mushafDecodeHeight) }
            }
        }
    }

    LaunchedEffect(hadrSnapshot.mediaId, hadrSnapshot.positionMs / 1000L) {
        playingSurah = if (hadrSnapshot.mediaId == "hadr") withContext(Dispatchers.Default) {
            timings.at(QuranCatalog.Segment.SURAH, hadrSnapshot.positionMs)
        } else null
        if (autoFlip && hadrSnapshot.mediaId == "hadr") {
            val timedPage = withContext(Dispatchers.Default) {
                timings.at(QuranCatalog.Segment.PAGE, hadrSnapshot.positionMs)
            }
            if (timedPage != null && timedPage != page) pager.scrollToPage(timedPage - 1)
        }
    }

    /** Only light/dark uses the quick Telegram-style circular reveal.
     *  Tajweed is an immediate bitmap change with NO animation.
     */
    fun changeAppearance(nextMode: String = themeMode, nextTajweed: Boolean = tajweed) {
        if (themeRevealBusy || (nextMode == themeMode && nextTajweed == tajweed)) return
        val nextDark = when (nextMode) { "dark" -> true; "light" -> false; else -> systemDark }
        val nextVariant = mushaf.variant(nextDark, nextTajweed)
        fun commit() {
            themeMode = nextMode
            prefs.nightMode = nextMode
            tajweed = nextTajweed
            prefs.tajweed = nextTajweed
        }
        // Switching Tajweed never creates a visual transition. If two settings
        // change together, a single theme reveal is allowed only for a real dark-mode change.
        if (nextDark == dark || nextVariant == variant) {
            commit()
            return
        }
        themeRevealBusy = true
        scope.launch {
            try {
                val shownPage = pager.currentPage + 1
                val oldFace = mushaf.load(shownPage, variant, mushafDecodeWidth, mushafDecodeHeight)
                val newFace = mushaf.load(shownPage, nextVariant, mushafDecodeWidth, mushafDecodeHeight)
                if (oldFace == null || newFace == null) {
                    commit()
                    return@launch
                }
                themeRevealProgress.snapTo(0f)
                themeReveal = ThemeRevealFrame(
                    previous = oldFace,
                    next = newFace,
                    previousBackdrop = Color(mushaf.backdropColor(oldFace)),
                    nextBackdrop = Color(mushaf.backdropColor(newFace))
                )
                commit()
                canvasColor = Color(mushaf.backdropColor(newFace))
                // Both bitmaps are predecoded; reveal has no I/O inside its 320ms run.
                withFrameNanos { }
                themeRevealProgress.animateTo(
                    1f, animationSpec = tween(durationMillis = 320)
                )
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Log.e("Q7H-Theme", "Theme reveal failed", error)
                commit()
            } finally {
                themeReveal = null
                themeRevealBusy = false
                themeRevealProgress.snapTo(0f)
            }
        }
    }

    fun goToPage(target: Int) {
        if (target in 1..604) scope.launch { pager.scrollToPage(target - 1) }
    }
    fun beginHadr(startMs: Long = prefs.hadrPositionMs) {
        if (hadrController == null) { notice = "Аудиоплеер ещё подключается"; return }
        // Use MP3 directly in APK assets. AGP noCompress keeps it seekable;
        // no second 700 MB copy and no GitHub download are required.
        val validAsset = runCatching {
            AssetPackManager.audioFile(context).let { it.isFile && it.length() > 10_000_000L }
        }.getOrDefault(false)
        if (!validAsset) {
            notice = "Аудиозапись недоступна"
        } else {
            hadrConnection.playHadr(Uri.fromFile(AssetPackManager.audioFile(context)), startMs)
        }
    }
    fun goToAyah(surah: Int, ayah: Int, onArrived: () -> Unit = {}) {
        if (!QuranCatalog.isValidAyah(surah, ayah)) {
            notice = "Недопустимый номер суры или аята"
            return
        }
        scope.launch {
            try {
                // Resolve from actual Tafsir rather than guessing from page starts.
                val locatedPage = tafsir.findPageForAyah(surah, ayah)
                if (locatedPage !in 1..604) {
                    notice = "Не удалось найти аят $surah:$ayah"
                } else {
                    // Immediate positioning avoids animating hundreds of pages and
                    // races with closing the page-jump dialog / drawer.
                    locatedPage?.let { pager.scrollToPage(it - 1) }
                    prefs.lastPage = locatedPage!!
                    controlsVisible = false
                    onArrived()
                }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                Log.e("Q7H-Navigation", "Ошибка перехода к аяту $surah:$ayah", error)
                notice = "Не удалось перейти к аяту $surah:$ayah: ${error.localizedMessage ?: "ошибка данных"}"
            }
        }
    }
    // A single source of truth for the Tafsir and Mushaf ayah player.
    // The same selected reader and STOP/NEXT/REPEAT/N/PERSON mode are used
    // by both surfaces; changing them in either place is immediately persisted.
    fun selectAyahReciter(chosen: String) {
        selectedReciter = chosen
        prefs.selectedReciter = chosen
        if (ayahSnapshot.playing && ayahSnapshot.mediaId.startsWith("ayah:")) {
            val parts = ayahSnapshot.mediaId.split(':')
            val reciter = reciters.firstOrNull { it.repository == chosen }
            val surah = parts.getOrNull(1)?.toIntOrNull()
            val verse = parts.getOrNull(2)?.toIntOrNull()
            if (reciter != null && surah != null && verse != null &&
                QuranCatalog.isValidAyah(surah, verse)) {
                // Preserve the current verse when switching readers, just as in Tafsir.
                ayahConnection.playAyah(reciter, surah, verse, ayahMode)
            }
        }
    }
    fun restorePersonalReciterPreference() {
        val original = reciters.firstOrNull { it.repository == prefs.reciterBeforeAllMode } ?: return
        selectedReciter = original.repository
        prefs.selectedReciter = original.repository
    }
    fun selectAyahMode(mode: AyahEndMode) {
        if (ayahMode == AyahEndMode.ALL_RECITERS && mode == AyahEndMode.REPEAT_N)
            restorePersonalReciterPreference()
        ayahMode = mode
        prefs.ayahEndMode = mode.name
        ayahConnection.setAyahEndMode(mode)
    }

    fun playVerse(surah: Int, verse: Int) {
        val reciter = if (ayahMode == AyahEndMode.ALL_RECITERS) {
            val eligible=Q7HPersonQueue.enabled(reciters,
                Q7HPersonQueue.preferences(context.applicationContext))
            if (eligible.isEmpty()) {
                notice="PERSON: выберите хотя бы одного чтеца в настройках";return
            }
            // A new PERSON series always starts with the first enabled voice.
            eligible.first()
        } else reciters.firstOrNull { it.repository == selectedReciter }
        if (reciter == null) { notice = "Выберите чтеца, проверьте подключение к сети"; return }
        if (ayahController == null) { notice = "Плеер аятов ещё подключается"; return }
        val mediaId = "ayah:$surah:$verse:${reciter.repository}:${reciter.branch}"
        val samePersonVerse = ayahMode == AyahEndMode.ALL_RECITERS &&
            ayahSnapshot.mediaId.startsWith("ayah:$surah:$verse:")
        if (ayahSnapshot.mediaId == mediaId || samePersonVerse) {
            if (ayahSnapshot.playing) ayahController?.pause()
            else {
                if (ayahSnapshot.ended) ayahController?.seekTo(0L)
                if (ayahController?.playbackState == Player.STATE_IDLE) ayahController?.prepare()
                ayahController?.play()
            }
        } else ayahConnection.playAyah(reciter, surah, verse, ayahMode)
    }

    fun playReaderVerse(surah: Int, verse: Int) {
        val displayed = readerAudioAyah ?: readerAyah
        readerAudioAyah = Q7HReaderSelectedAyah(surah, verse, displayed?.page ?: page)
        if (reciters.isEmpty() || ayahController == null) {
            pendingReaderAudio = readerAudioAyah
            // Keep the play request pending without a persistent blocking banner.
        } else {
            pendingReaderAudio = null
            playVerse(surah, verse)
        }
    }

    // Reflect Media3 automatic NEXT and PERSON transitions in the Mushaf mini-player.
    // The reader sheet is not opened and the Quran page is not turned by this effect.
    LaunchedEffect(ayahSnapshot.mediaId) {
        val parts = ayahSnapshot.mediaId.split(':')
        val current = readerAudioAyah
        if (current != null && parts.firstOrNull() == "ayah") {
            val surah = parts.getOrNull(1)?.toIntOrNull()
            val verse = parts.getOrNull(2)?.toIntOrNull()
            if (surah != null && verse != null && QuranCatalog.isValidAyah(surah, verse) &&
                (surah != current.surah || verse != current.ayah)) {
                readerAudioAyah = current.copy(surah = surah, ayah = verse)
            }
        }
    }

    // If a reader chooses Play before the online reciter catalog is ready,
    // start that exact ayah automatically once both Media3 and the catalog arrive.
    LaunchedEffect(reciters, ayahController, pendingReaderAudio) {
        val wanted=pendingReaderAudio
        if(wanted!=null && reciters.isNotEmpty() && ayahController!=null) {
            pendingReaderAudio=null
            playVerse(wanted.surah,wanted.ayah)
        }
    }

    fun ensureTafsirVersePlaying(surah:Int,verse:Int) {
        readerAudioAyah=null;pendingReaderAudio=null
        if (reciters.isEmpty() || ayahController==null) {
            pendingTafsirAudio=surah to verse
        } else {
            pendingTafsirAudio=null
            if (!(ayahSnapshot.mediaId.startsWith("ayah:$surah:$verse:") &&
                    (ayahSnapshot.playing || ayahController?.playWhenReady==true))) playVerse(surah,verse)
        }
    }
    LaunchedEffect(sheet,reciters,ayahController,pendingTafsirAudio) {
        val wanted=pendingTafsirAudio
        if(sheet!=SheetSection.TAFSIR) pendingTafsirAudio=null
        else if(wanted!=null && reciters.isNotEmpty() && ayahController!=null) ensureTafsirVersePlaying(wanted.first,wanted.second)
    }

    fun playDiaryVerse(surah: Int, verse: Int) {
        if(!separateHafiz) { playVerse(surah,verse); return }
        val reciter=if (hafizMode==AyahEndMode.ALL_RECITERS) {
            Q7HPersonQueue.enabled(reciters, Q7HPersonQueue.preferences(context.applicationContext)).firstOrNull()
        } else reciters.firstOrNull { it.repository==selectedReciter }
        val controller=hafizController
        if(reciter==null || controller==null) {
            notice="Плеер Дневника хафиза ещё не готов";return
        }
        val id="ayah:$surah:$verse:${reciter.repository}:${reciter.branch}"
        val samePersonVerse=hafizMode==AyahEndMode.ALL_RECITERS &&
            hafizSnapshot.mediaId.startsWith("ayah:$surah:$verse:")
        if(hafizSnapshot.mediaId==id || samePersonVerse) {
            if(hafizSnapshot.playing) controller.pause()
            else {
                if(hafizSnapshot.ended) controller.seekTo(0L)
                if(controller.playbackState==Player.STATE_IDLE) controller.prepare()
                controller.play()
            }
        } else hafizConnection.playAyah(reciter,surah,verse,hafizMode)
    }
    fun openAyahBookmark(surah: Int, verse: Int) {
        val target=Q7HReaderOptions.bookmarkTarget
        preferredSheet=target
        prefs.lastSheetSection=target.name
        Q7HAyahJumpBus.open(surah,verse,target)
        sheet=target
        goToAyah(surah,verse)
        scope.launch { drawerState.close() }
    }
    fun openIndexedAyah(surah: Int, verse: Int) {
        // First resolve and position the page. Only then request the exact Tafsir row.
        scope.launch { drawerState.close() }
        goToAyah(surah, verse) {
            bottomRangeSerial = 0
            preferredSheet = SheetSection.TAFSIR
            prefs.lastSheetSection = SheetSection.TAFSIR.name
            Q7HAyahJumpBus.open(surah, verse, SheetSection.TAFSIR)
            sheet = SheetSection.TAFSIR
        }
    }
    fun openIndexedPage(surah: Int, verse: Int) {
        sheet = null
        Q7HAyahJumpBus.pending?.let { Q7HAyahJumpBus.finish(it) }
        goToAyah(surah, verse)
        scope.launch { drawerState.close() }
    }
    fun quoteIntoNote(surah:Int,verse:Int,selected:String) {
        val source=selected.trim()
        if(source.isBlank()) return
        val old=learningNotes.firstOrNull { it.scope==NoteScope.AYAH &&
            it.surah==surah && it.firstAyah==verse }
        val content=if(old?.body.isNullOrBlank()) "> $source"
            else old!!.body.trimEnd()+"\n\n> $source"
        noteEditor=(old ?: LearningNote(scope=NoteScope.AYAH,surah=surah,
            firstAyah=verse,lastAyah=verse)).copy(body=content)
    }
    fun switchSheet(target: SheetSection) {
        // Pending contextual dialogs belong to their originating section only.
        bottomRangeSerial = 0
        // Explicit navigation must always be able to reach all four sections.
        preferredSheet=target
        prefs.lastSheetSection=target.name
        sheet=target
    }
    Q7HTheme(themeMode, palette, contrast, canvasColor) {
        val sheetState = rememberModalBottomSheetState(
            skipPartiallyExpanded = true,
            confirmValueChange = { proposed -> proposed != SheetValue.Hidden }
        )
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                ModalDrawerSheet(modifier = Modifier.fillMaxWidth(0.9f)) {
                    Text("Навигация", modifier = Modifier.padding(18.dp), style = MaterialTheme.typography.titleLarge)
                    val drawerSections = remember { listOf(
                        DrawerSection.CONTENTS to "Содержание", DrawerSection.BOOKMARKS to "Закладки",
                        DrawerSection.NOTES to "Заметки", DrawerSection.SUBJECT_INDEX to "Указатель"
                    ) }
                    BoxWithConstraints(Modifier.fillMaxWidth()) {
                        val stripWidth = maxOf(maxWidth - 24.dp, 420.dp)
                        val sectionScroll = rememberScrollState()
                        // The selected segment must also be visible on narrow drawers.
                        LaunchedEffect(drawerTab, drawerState.targetValue, sectionScroll.maxValue) {
                            if (drawerState.targetValue == DrawerValue.Open && sectionScroll.maxValue != Int.MAX_VALUE) {
                                sectionScroll.scrollTo(if (drawerTab == DrawerSection.NOTES || drawerTab == DrawerSection.SUBJECT_INDEX)
                                    sectionScroll.maxValue else 0)
                            }
                        }
                        Row(Modifier.fillMaxWidth().horizontalScroll(sectionScroll).padding(horizontal = 12.dp)) {
                            SingleChoiceSegmentedButtonRow(Modifier.width(stripWidth)) {
                                drawerSections.forEachIndexed { index, (target, title) ->
                                    SegmentedButton(selected = drawerTab == target, onClick = {
                                        drawerTab = target
                                        prefs.navigationDrawerSection = target.name
                                    },
                                        shape = SegmentedButtonDefaults.itemShape(index, drawerSections.size)) {
                                        Text(title, fontSize = 12.sp, textAlign = TextAlign.Center, maxLines = 2)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    HorizontalDivider()
                    val drawerViewKey = when (drawerTab) {
                        DrawerSection.BOOKMARKS -> "BOOKMARKS:$bookmarkSegment"
                        DrawerSection.NOTES -> "NOTES:$notesSegment"
                        else -> drawerTab.name
                    }
                    // The index is disposed when the drawer closes, but its saveable view is retained.
                    if (drawerTab != DrawerSection.SUBJECT_INDEX || drawerState.currentValue == DrawerValue.Open) {
                    drawerContentState.SaveableStateProvider(drawerViewKey) {
                    when (drawerTab) {
                        DrawerSection.CONTENTS -> NavigationContent(
                            segment = drawerSegment, onSegment = { drawerSegment = it }, currentPage = page,
                            // Focus the reading ayah, never a different surah playing in the audio player.
                            highlightedSurah = readerAyah?.takeIf { it.page == page }?.surah,
                            highlightedAyah = readerAyah?.takeIf { it.page == page }?.ayah,
                            isVisible = drawerState.targetValue == DrawerValue.Open,
                            descriptions = catalogDetails,
                            onClick = { segment, index ->
                                goToPage(QuranCatalog.startPages(segment).getOrNull(index - 1) ?: 1)
                                scope.launch { drawerState.close() }
                            },
                            onJumpAyah = { surah, ayah ->
                                goToAyah(surah, ayah)
                                scope.launch { drawerState.close() }
                            },
                            onJumpAyahPage = ::openIndexedPage,
                            onJumpAyahInTafsir = { s, a -> openIndexedAyah(s, a) }
                        )
                        DrawerSection.BOOKMARKS -> Column(Modifier.fillMaxSize()) {
                            Q7HBookmarkFilter(bookmarkTypes, bookmarkFilter, {
                                bookmarkFilter = it; prefs.navigationDrawerBookmarkFilter = it
                            }, bookmarkDescending, {
                                bookmarkDescending = it; prefs.navigationDrawerBookmarkDescending = it
                            })
                            SingleChoiceSegmentedButtonRow(
                                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                listOf("Страницы", "Аяты").forEachIndexed { index, title ->
                                    SegmentedButton(
                                        selected = bookmarkSegment == index,
                                        onClick = { bookmarkSegment = index; prefs.navigationDrawerBookmarkTab = index },
                                        shape = SegmentedButtonDefaults.itemShape(index, 2)
                                    ) { Text(title) }
                                }
                            }
                            if (bookmarkSegment == 0) LearningBookmarksDetailedDrawer(
                                bookmarks = bookmarks,
                                selectedTypes = bookmarkFilter, descending = bookmarkDescending,
                                onOpen = { goToPage(it); scope.launch { drawerState.close() } },
                                onRemove = { id ->
                                    val bookmarkPage = bookmarks.firstOrNull { it.id == id }?.page
                                    val detached = learningNotes.filter { it.bookmarkId == id }.map { note ->
                                        note.copy(bookmarkId = null,
                                            scope = if(note.scope == NoteScope.NONE) NoteScope.PAGE else note.scope,
                                            number = if(note.scope == NoteScope.NONE) bookmarkPage ?: note.number else note.number)
                                    }
                                    writeLearningData {
                                        detached.forEach(learningDb::saveNote)
                                        learningDb.removeBookmark(id)
                                    }
                                },
                                onNote = { mark ->
                                    noteEditor = learningNotes.firstOrNull { it.bookmarkId == mark.id }
                                        ?: LearningNote(scope = NoteScope.PAGE, number = mark.page,
                                            bookmarkId = mark.id)
                                }
                            ) else Q7HAyahBookmarksDrawer(
                                database = learningDb,
                                selectedTypes = bookmarkFilter, descending = bookmarkDescending,
                                onOpen = { s, a -> openAyahBookmark(s,a) },
                                onNote = { s, a ->
                                    noteEditor = learningNotes.firstOrNull {
                                        it.scope == NoteScope.AYAH && it.surah == s && it.firstAyah == a
                                    } ?: LearningNote(scope = NoteScope.AYAH, surah = s,
                                        firstAyah = a, lastAyah = a)
                                }
                            )
                        }
                        DrawerSection.SUBJECT_INDEX -> Q7HSubjectIndexDrawer(onOpenPage = ::openIndexedPage,
                            onOpenAyah = { s, a -> openIndexedAyah(s, a) })
                        DrawerSection.NOTES -> Column(Modifier.fillMaxSize()) {
                            TabRow(selectedTabIndex=notesSegment) {
                                Tab(selected=notesSegment==0,onClick={notesSegment=0; prefs.navigationDrawerNotesTab=0},
                                    text={Text("Текстовые")})
                                Tab(selected=notesSegment==1,onClick={notesSegment=1; prefs.navigationDrawerNotesTab=1},
                                    text={Text("Графические")})
                            }
                            if (notesSegment==0) LearningNotesDrawer(
                            notes = learningNotes, bookmarks = bookmarks,
                            onCreate = { noteEditor = LearningNote(scope = NoteScope.PAGE, number = page) },
                            onEdit = { noteEditor = it },
                            onDelete = { id -> writeLearningData { learningDb.deleteNote(id) } },
                            onOpen = { note ->
                                if (note.scope == NoteScope.AYAH || note.scope == NoteScope.AYAH_RANGE) {
                                    goToAyah(note.surah, note.firstAyah)
                                } else {
                                    val target = when (note.scope) {
                                        NoteScope.PAGE -> note.number
                                        NoteScope.SURAH -> QuranCatalog.surahPages.getOrNull(note.number - 1)
                                        NoteScope.JUZ -> QuranCatalog.juzPages.getOrNull(note.number - 1)
                                        NoteScope.HIZB -> QuranCatalog.hizbPages.getOrNull(note.number - 1)
                                        NoteScope.MANZIL -> QuranCatalog.manzilPages.getOrNull(note.number - 1)
                                        else -> bookmarks.firstOrNull { it.id == note.bookmarkId }?.page
                                    }
                                    if (target != null) goToPage(target)
                                }
                                scope.launch { drawerState.close() }
                            }
                            ) else Q7HGraphicNotesDrawer(db=learningDb,onOpenGraphic={ graphicPage ->
                                goToPage(graphicPage)
                                scope.launch { drawerState.close() }
                            })
                        }
                    }
                    } // SaveableStateProvider
                    } // visible drawer section
                }
            }
        ) {
            // True reader mode: no Scaffold topBar/bottomBar reserves space. Only the
            // image fits the entire available viewport; controls float above the bitmap.
            Box(
                Modifier.fillMaxSize()
                    .background(canvasColor)
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .windowInsetsPadding(WindowInsets.displayCutout)
                    .onSizeChanged { inkHostSize = it }
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    HorizontalPager(
                        state = pager,
                        modifier = Modifier.fillMaxSize(),
                        pageSpacing = 0.dp,
                        contentPadding = PaddingValues(0.dp),
                        beyondViewportPageCount = 1,
                        userScrollEnabled = !inkEditing
                    ) { index ->
                        val leafPage = index + 1
                        val leafStrokes = remember(leafPage) { strokesForPage(leafPage) }
                        val readerGesturesReady = leafPage==page && !inkEditing &&
                            (page-2..page+2).filter { it in 1..604 }.all { loadedInk[it]==true }
                        val bitmap by produceState<android.graphics.Bitmap?>(null, index, variant, mushafDecodeWidth, mushafDecodeHeight) {
                            // An asset pack may finish extracting AFTER this page first appears.
                            // Do not permanently render "missing page" after one failed lookup.
                            var retryDelay = 800L
                            while (true) {
                                val loaded = mushaf.load(index + 1, variant, mushafDecodeWidth, mushafDecodeHeight)
                                if (loaded != null) {
                                    value = loaded
                                    break
                                }
                                kotlinx.coroutines.delay(retryDelay)
                                retryDelay = (retryDelay * 2L).coerceAtMost(30_000L)
                            }
                        }
                        // Playback overlay is ephemeral: use Q7H Stage12 verse
                        // rectangles for this physical page, respecting theme,
                        // letter/harakat bounds, radius and border preferences.
                        // Also observe the editor's preference revision so picking a
                        // playback color updates the visible verse without restarting audio.
                        val playbackColorRevision = prefs.inkSmartSettingsRevision
                        val playbackMarkerColor = prefs.readerPlaybackHighlightColor
                        val audibleHighlight by produceState<List<InkStroke>>(
                            emptyList(), bitmap, leafPage, variant, audibleVerse,
                            playbackMarkerColor, playbackColorRevision
                        ) {
                            val image = bitmap
                            val ref = audibleVerse
                            value = if (image == null || ref == null) emptyList() else
                                withContext(Dispatchers.Default) {
                                    if (!Q7HSmartAyahV10.includes(context.applicationContext, leafPage, ref))
                                        emptyList()
                                    else runCatching {
                                        Q7HSmartAyahV10.select(
                                            context.applicationContext, mushaf, variant,
                                            image, leafPage, 0f, 0f,
                                            playbackMarkerColor, ref
                                        )?.strokes.orEmpty().map { mark ->
                                            mark.copy(text="playback:${ref.surah}:${ref.ayah}:$leafPage")
                                        }
                                    }.getOrDefault(emptyList())
                                }
                        }
                        LaunchedEffect(bitmap, page, variant) {
                            if (index + 1 == page && bitmap != null) {
                                canvasColor = Color(mushaf.backdropColor(bitmap!!))
                            }
                        }
                        // The image AND its marks live inside one pager leaf and share
                        // the same translation throughout a right-to-left swipe.
                        Box(
                            Modifier.fillMaxSize()
                                .background(canvasColor)
                                // Tap: toggle controls; long press: lock/unlock the controls.
                                // Horizontal drags are left to the pager (real RTL).
                                .pointerInput(readerGesturesReady, inkEditing, leafPage==page) {
                                    // Until the current ink/model window is ready, keep single-tap navigation.
                                    if(!readerGesturesReady && !inkEditing && leafPage==page) detectTapGestures(onTap={
                                        controlsLocked=false
                                        controlsVisible=!controlsVisible
                                    })
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (bitmap != null) {
                                // Both the printed page and its annotations move together.
                                Image(
                                    bitmap = bitmap!!.asImageBitmap(),
                                    contentDescription = "Мусхаф, страница ${index + 1}",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                                if (showInk || readerGesturesReady || audibleHighlight.isNotEmpty()) {
                                    val inkBackdrop = remember(bitmap) { Color(mushaf.backdropColor(bitmap!!)) }
                                    val coverTap: (InkPoint, Boolean) -> Unit = { imagePoint, wholeAyah ->
                                        if (leafPage==page && (!inkEditing || inkTool=="cover")) {
                                            val originalImage=bitmap
                                            val originalPage=leafPage
                                            val originalVariant=variant
                                            val originalEnvironment=coverEnvironment
                                            val coverRequestEpoch=coverEpoch.get()
                                            if (originalImage!=null) scope.launch {
                                                coverMutex.withLock {
                                                    fun stillCurrent()=coverEpoch.get()==coverRequestEpoch && liveCoverEnvironment.value===originalEnvironment &&
                                                        (!inkEditing || inkTool=="cover") && liveSmartPage.value==originalPage && liveSmartVariant.value==originalVariant
                                                    if (!stillCurrent()) return@withLock
                                                    val masks=withContext(Dispatchers.Default) {
                                                        runCatching {
                                                            if (wholeAyah) Q7HSmartAyahV10.selectAyahCover(context.applicationContext,
                                                                mushaf,originalVariant,originalImage,originalPage,imagePoint.x,imagePoint.y)
                                                            else null
                                                        }.getOrNull()
                                                    }
                                                    val word=if (!wholeAyah) withContext(Dispatchers.Default) {
                                                        runCatching { Q7HSmartAyahV10.selectWordCover(context.applicationContext,
                                                            mushaf,originalVariant,originalImage,originalPage,imagePoint.x,imagePoint.y) }.getOrNull()
                                                    } else null
                                                    if (!stillCurrent()) return@withLock
                                                    if ((wholeAyah && masks==null) || (!wholeAyah && word==null)) {
                                                        notice=if(wholeAyah) "Не удалось надёжно определить границы аята" else
                                                            if(inkEditing) "Не удалось надёжно определить границы слова. Можно скрыть весь аят двойным касанием."
                                                        else "Не удалось надёжно определить границы слова. Попробуйте действие «Скрыть / открыть аят»."
                                                        return@withLock
                                                    }
                                                    val after=linkedMapOf<Int,List<InkStroke>>()
                                                    if (wholeAyah && masks!=null) {
                                                        val ref=masks.ref
                                                        val byPage=linkedMapOf(originalPage to masks.strokes)
                                                        // Quran verses can span a page break. Resolve ALL available
                                                        // continuations before making any change; never save an unloaded list.
                                                        for (neighbor in listOf(originalPage-1,originalPage+1)) {
                                                            if (neighbor !in 1..604 || ref.surah==1) continue
                                                            val included=withContext(Dispatchers.IO) {
                                                                Q7HSmartAyahV10.includes(context.applicationContext,neighbor,ref)
                                                            }
                                                            if (!included) continue
                                                            val image=withContext(Dispatchers.IO) {
                                                                mushaf.load(neighbor,originalVariant,mushafDecodeWidth,mushafDecodeHeight)
                                                            }
                                                            val continuation=if(image!=null) withContext(Dispatchers.Default) {
                                                                runCatching { Q7HSmartAyahV10.selectAyahCover(context.applicationContext,
                                                                    mushaf,originalVariant,image,neighbor,0f,0f,ref) }.getOrNull()
                                                            } else null
                                                            if (!stillCurrent()) return@withLock
                                                            if (continuation==null) {
                                                                notice="Не удалось определить продолжение аята на странице $neighbor"
                                                                return@withLock
                                                            }
                                                            if (loadedInk[neighbor]!=true) {
                                                                val saved=withContext(Dispatchers.IO) { learningDb.loadInk(neighbor) }
                                                                if (!stillCurrent()) return@withLock
                                                                if (loadedInk[neighbor]!=true) {
                                                                    val list=strokesForPage(neighbor)
                                                                    if (list.isEmpty()) list.addAll(saved)
                                                                    loadedInk[neighbor]=true
                                                                }
                                                            }
                                                            byPage[neighbor]=continuation.strokes
                                                        }
                                                        if (!stillCurrent()) return@withLock
                                                        val reveal=byPage.all { (target,_) -> strokesForPage(target).any {
                                                            it.tool==Q7HSmartCover.TOOL && it.text==Q7HSmartCover.ayahTag(ref.surah,ref.ayah,target)
                                                        } }
                                                        byPage.forEach { (target,marks) ->
                                                            after[target]=Q7HSmartCover.toggleAyah(strokesForPage(target).toList(),marks,
                                                                ref.surah,ref.ayah,target,reveal)
                                                        }
                                                    } else if (word!=null) {
                                                        after[originalPage]=Q7HSmartCover.toggleWord(leafStrokes.toList(),word)
                                                    }
                                                    if (!stillCurrent() || after.isEmpty()) return@withLock
                                                    val before=after.keys.associateWith { strokesForPage(it).toList() }
                                                    if (before==after) {
                                                        if (!wholeAyah) notice="Аят скрыт целиком. Двойное касание откроет его."
                                                        return@withLock
                                                    }
                                                    val undo=ArrayList(before.getValue(originalPage))
                                                    inkUndoHistory.add(undo)
                                                    if (inkUndoHistory.size>30) coverUndo.remove(inkUndoHistory.removeAt(0))
                                                    inkRedoHistory.clear(); coverRedo.clear()
                                                    if (after.size>1) coverUndo[undo]=CoverHistory(before,after)
                                                    smartUndoBefore=null;smartUndoAfter=null;smartRedoBefore=null;smartRedoAfter=null
                                                    after.forEach { (target,marks) ->
                                                        val list=strokesForPage(target)
                                                        if (inkEditing && target !in inkSessionSnapshots) inkSessionSnapshots[target]=before.getValue(target)
                                                        list.clear();list.addAll(marks)
                                                        learningDb.queueInkSave(target,marks)
                                                    }
                                                    inkCheckpoint=inkStrokes.toList()
                                                }
                                            }
                                        }
                                        }
                                    val highlightTap: (InkPoint, String) -> Unit = { imagePoint, action ->
                                        if (leafPage == page) {
                                            // Capture BEFORE the asynchronous selection or removal begins.
                                            // Triple taps can restore the prior highlighted state immediately.
                                            paletteTripleBefore = null
                                            optimisticDoubleMarks = Triple(
                                                leafPage, SystemClock.uptimeMillis(),
                                                listOf(leafPage-1, leafPage, leafPage+1)
                                                    .filter { it in 1..604 }
                                                    .associateWith { candidate ->
                                                        strokesForPage(candidate).filter { it.tool == "smart_marker" }
                                                    }
                                            )
                                        }
                                        if(leafPage==page) scope.launch {
                                            val requestEpoch=smartTapEpoch.incrementAndGet()
                                            val originalPage=leafPage
                                            val originalVariant=variant
                                            val originalEnvironment=smartEnvironment
                                            val tappedBitmap=bitmap ?: return@launch
                                            val originalColor=if (inkEditing) inkColor else prefs.inkSmartDefaultColor
                                            // Geometry resolves asynchronously; success gets a brief snackbar.
                                            val selected=withContext(Dispatchers.Default) {
                                                runCatching { Q7HSmartAyahV10.select(context.applicationContext,
                                                    mushaf,originalVariant,tappedBitmap,originalPage,
                                                    imagePoint.x,imagePoint.y,originalColor) }.getOrNull()
                                            }
                                            if (smartTapEpoch.get()!=requestEpoch ||
                                                liveSmartEnvironment.value !== originalEnvironment ||
                                                liveSmartPage.value!=originalPage ||
                                                liveSmartVariant.value!=originalVariant) return@launch
                                            if(selected==null) notice="Не удалось надёжно определить аят на этой странице"
                                            else {
                                                if (smartTapEpoch.get()!=requestEpoch ||
                                                    liveSmartEnvironment.value !== originalEnvironment ||
                                                liveSmartPage.value!=originalPage ||
                                                    liveSmartVariant.value!=originalVariant) return@launch
                                                // Reopening a previously colored verse must
                                                // preserve its color, not reset it to grey.
                                                val tag="smart:${selected.ref.surah}:${selected.ref.ayah}:$originalPage"
                                                val savedColor=strokesForPage(originalPage)
                                                    .firstOrNull { it.tool=="smart_marker" && it.text==tag }?.color
                                                if(savedColor!=null && action in setOf("select","bookmark")) {
                                                    readerAyah=null
                                                    if(action=="bookmark") requestReaderBookmark(selected.ref.surah,selected.ref.ayah)
                                                    else showBriefAyahFeedback("Уже выделен · ${selected.ref.surah}:${selected.ref.ayah}")
                                                    return@launch
                                                }
                                                if(savedColor!=null) {
                                                    val prefix="smart:${selected.ref.surah}:${selected.ref.ayah}:"
                                                    val affected=listOf(originalPage-1,originalPage,originalPage+1)
                                                        .filter { it in 1..604 && strokesForPage(it).any { mark ->
                                                            mark.tool=="smart_marker" && mark.text=="$prefix$it"
                                                        } }
                                                    smartUndoBefore=affected.associateWith { strokesForPage(it).toList() }
                                                    affected.forEach { targetPage ->
                                                        val list=strokesForPage(targetPage)
                                                        if(inkEditing && targetPage !in inkSessionSnapshots)
                                                            inkSessionSnapshots[targetPage]=list.toList()
                                                        if(inkEditing && targetPage==page) {
                                                            inkUndoHistory.add(list.toList())
                                                            if(inkUndoHistory.size>30) inkUndoHistory.removeAt(0)
                                                            inkRedoHistory.clear()
                                                        }
                                                        list.removeAll { it.tool=="smart_marker" &&
                                                            it.text=="$prefix$targetPage" }
                                                        learningDb.queueInkSave(targetPage,list.toList())
                                                    }
                                                    smartUndoAfter=affected.associateWith { strokesForPage(it).toList() }
                                                    smartRedoAfter=null;smartRedoBefore=null
                                                    inkCheckpoint=inkStrokes.toList()
                                                    readerAyah=null
                                                    showBriefAyahFeedback("Снято · ${selected.ref.surah}:${selected.ref.ayah}")
                                                    return@launch
                                                }
                                                val resolvedColor=savedColor?:originalColor
                                                val markings=linkedMapOf(originalPage to selected.strokes.map {
                                                    it.copy(color=resolvedColor)
                                                })
                                                for(other in listOf(originalPage-1,originalPage+1)) {
                                                    if(other !in 1..604) continue
                                                    val matches=withContext(Dispatchers.IO) {
                                                        Q7HSmartAyahV10.includes(context.applicationContext,
                                                            other,selected.ref)
                                                    }
                                                    if(!matches)continue
                                                    val otherBitmap=withContext(Dispatchers.IO) {
                                                        mushaf.load(other,originalVariant,mushafDecodeWidth,mushafDecodeHeight)
                                                    } ?: continue
                                                    val result=withContext(Dispatchers.Default) {
                                                        runCatching { Q7HSmartAyahV10.select(context.applicationContext,
                                                            mushaf,originalVariant,otherBitmap,other,
                                                            0f,0f,originalColor,selected.ref) }.getOrNull()
                                                    }
                                                    if(result!=null) markings[other]=result.strokes.map {
                                                        it.copy(color=resolvedColor)
                                                    }
                                                }
                                                if (smartTapEpoch.get()!=requestEpoch ||
                                                    liveSmartEnvironment.value !== originalEnvironment ||
                                                liveSmartPage.value!=originalPage ||
                                                    liveSmartVariant.value!=originalVariant) return@launch
                                                smartUndoBefore=markings.keys.associateWith {
                                                    strokesForPage(it).toList()
                                                }
                                                markings.forEach { (targetPage,newMarks) ->
                                                    val list=strokesForPage(targetPage)
                                                    if(inkEditing && targetPage !in inkSessionSnapshots)
                                                        inkSessionSnapshots[targetPage]=list.toList()
                                                    if(inkEditing && targetPage==page) {
                                                        inkUndoHistory.add(list.toList())
                                                        if(inkUndoHistory.size>30)inkUndoHistory.removeAt(0)
                                                        inkRedoHistory.clear()
                                                    }
                                                    // Re-highlighting the SAME ayah replaces its
                                                    // previous smart marks instead of stacking copies.
                                                    // Older manually created marks are untouched.
                                                    val newIds = newMarks.map { it.text }
                                                        .filter { it.startsWith("smart:") }.toSet()
                                                    if (newIds.isNotEmpty())
                                                        list.removeAll { it.tool == "smart_marker" &&
                                                            it.text in newIds }
                                                    list.addAll(newMarks)
                                                    learningDb.queueInkSave(targetPage,list.toList())
                                                }
                                                smartUndoAfter=markings.keys.associateWith {
                                                    strokesForPage(it).toList()
                                                }
                                                smartRedoAfter=null;smartRedoBefore=null
                                                inkCheckpoint=inkStrokes.toList()
                                                if (!inkEditing) {
                                                    readerAyah=Q7HReaderSelectedAyah(selected.ref.surah,selected.ref.ayah,originalPage)
                                                    readerEraser=false
                                                    controlsVisible=false
                                                }
                                                showBriefAyahFeedback("Выделен · ${selected.ref.surah}:${selected.ref.ayah}")
                                                if(!inkEditing && action in setOf("bookmark","toggle_bookmark"))
                                                    requestReaderBookmark(selected.ref.surah,selected.ref.ayah)
                                            }
                                        }
                                        }
                                    val clearTap: (InkPoint) -> Unit = { imagePoint ->
                                        if(leafPage==page) scope.launch {
                                            val requestEpoch=smartTapEpoch.incrementAndGet()
                                            val originalPage=leafPage
                                            val originalVariant=variant
                                            val originalEnvironment=smartEnvironment
                                            val tappedBitmap=bitmap ?: return@launch
                                            val selected=withContext(Dispatchers.Default) {
                                                runCatching { Q7HSmartAyahV10.select(
                                                    context.applicationContext,mushaf,
                                                    originalVariant,tappedBitmap,originalPage,
                                                    imagePoint.x,imagePoint.y,inkColor)
                                                }.getOrNull()
                                            }
                                            if(selected==null) {
                                                notice="Аят для удаления выделения не определён"
                                                return@launch
                                            }
                                            val ref=selected.ref
                                            val prefix="smart:${ref.surah}:${ref.ayah}:"
                                            val affected=mutableMapOf<Int,List<InkStroke>>()
                                            // Preserve cross-page verse support, but never
                                            // touch the original Quran image or other ink tools.
                                            for(targetPage in listOf(originalPage-1,originalPage,originalPage+1)) {
                                                if(targetPage !in 1..604)continue
                                                val list=strokesForPage(targetPage)
                                                if(list.none { it.tool=="smart_marker" })continue
                                                val exactTag="$prefix$targetPage"
                                                val known=list.filter { it.tool=="smart_marker" && it.text==exactTag }
                                                // Old Stage12 builds saved strokes without their
                                                // text tags. Recover only geometrically matching
                                                // smart rectangles; other annotations are safe.
                                                val untagged=list.filter { it.tool=="smart_marker" && it.text.isBlank() }
                                                val expected = if(untagged.isNotEmpty()) {
                                                    if(targetPage==originalPage) selected.strokes
                                                    else {
                                                        val otherBitmap=mushaf.load(targetPage,originalVariant,mushafDecodeWidth,mushafDecodeHeight)
                                                        if(otherBitmap!=null) withContext(Dispatchers.Default) {
                                                            runCatching { Q7HSmartAyahV10.select(
                                                                context.applicationContext,mushaf,
                                                                originalVariant,otherBitmap,targetPage,
                                                                0f,0f,inkColor,ref)
                                                            }.getOrNull()?.strokes
                                                        } ?: emptyList() else emptyList()
                                                    }
                                                } else emptyList()
                                                fun matchesOld(old:InkStroke):Boolean = expected.any { fresh ->
                                                    if(old.points.size<2 || fresh.points.size<2) false
                                                    else {
                                                        val oa=old.points.first();val ob=old.points.last()
                                                        val fa=fresh.points.first();val fb=fresh.points.last()
                                                        val ol=minOf(oa.x,ob.x);val or=maxOf(oa.x,ob.x)
                                                        val fl=minOf(fa.x,fb.x);val fr=maxOf(fa.x,fb.x)
                                                        val intersection=(minOf(or,fr)-maxOf(ol,fl)).coerceAtLeast(0f)
                                                        intersection >= (fr-fl)*.8f &&
                                                            kotlin.math.abs(oa.y-fa.y)<.012f
                                                    }
                                                }
                                                val oldMatches=untagged.filter(::matchesOld)
                                                if(known.isNotEmpty() || oldMatches.isNotEmpty())
                                                    affected[targetPage]=known+oldMatches
                                            }
                                            if(smartTapEpoch.get()!=requestEpoch ||
                                                liveSmartEnvironment.value !== originalEnvironment ||
                                                liveSmartPage.value!=originalPage ||
                                                liveSmartVariant.value!=originalVariant) return@launch
                                            if(affected.isEmpty()) {
                                                notice="У этого аята нет сохранённого умного выделения"
                                            } else {
                                                smartUndoBefore=affected.keys.associateWith {
                                                    strokesForPage(it).toList()
                                                }
                                                affected.forEach { (targetPage,entries) ->
                                                    val list=strokesForPage(targetPage)
                                                    if(inkEditing && targetPage !in inkSessionSnapshots)
                                                        inkSessionSnapshots[targetPage]=list.toList()
                                                    if(inkEditing && targetPage==page) {
                                                        inkUndoHistory.add(list.toList())
                                                        if(inkUndoHistory.size>30)inkUndoHistory.removeAt(0)
                                                        inkRedoHistory.clear()
                                                    }
                                                    list.removeAll(entries.toSet())
                                                    learningDb.queueInkSave(targetPage,list.toList())
                                                }
                                                smartUndoAfter=affected.keys.associateWith {
                                                    strokesForPage(it).toList()
                                                }
                                                smartRedoAfter=null;smartRedoBefore=null
                                                inkCheckpoint=inkStrokes.toList()
                                                if(!inkEditing && readerAyah?.surah==ref.surah && readerAyah?.ayah==ref.ayah)
                                                    readerAyah=null
                                                showBriefAyahFeedback("Снято · ${ref.surah}:${ref.ayah}")
                                            }
                                        }
                                        }
                                    val playTap: (InkPoint) -> Unit = { imagePoint ->
                                        if(leafPage==page) scope.launch {
                                            val requestEpoch=smartTapEpoch.incrementAndGet()
                                            val currentPage=leafPage
                                            val selectedVariant=variant
                                            val selectedEnvironment=smartEnvironment
                                            val image=bitmap ?: return@launch
                                            val match=withContext(Dispatchers.Default) {
                                                runCatching { Q7HSmartAyahV10.select(
                                                    context.applicationContext,mushaf,selectedVariant,
                                                    image,currentPage,imagePoint.x,imagePoint.y,inkColor)
                                                }.getOrNull()
                                            }
                                            if(match==null) {
                                                notice="Не удалось определить аят для воспроизведения"
                                                return@launch
                                            }
                                            if(smartTapEpoch.get()!=requestEpoch ||
                                                liveSmartEnvironment.value !== selectedEnvironment ||
                                                liveSmartPage.value!=currentPage ||
                                                liveSmartVariant.value!=selectedVariant) return@launch
                                            readerAyah=null
                                            playReaderVerse(match.ref.surah,match.ref.ayah)
                                        }
                                        }
                                    val paletteTap: (InkPoint) -> Unit = { imagePoint ->
                                        // Consume the original state before launching asynchronous geometry work.
                                        val originalTriple = paletteTripleBefore
                                        paletteTripleBefore = null
                                        if (leafPage == page) scope.launch {
                                            val requestEpoch = smartTapEpoch.incrementAndGet()
                                            val selectedPage = leafPage
                                            val selectedVariant = variant
                                            val image = bitmap ?: return@launch
                                            val match = withContext(Dispatchers.Default) {
                                                runCatching { Q7HSmartAyahV10.select(context.applicationContext,
                                                    mushaf, selectedVariant, image, selectedPage,
                                                    imagePoint.x, imagePoint.y, prefs.inkSmartDefaultColor)
                                                }.getOrNull()
                                            } ?: return@launch
                                            if (smartTapEpoch.get() != requestEpoch || selectedPage != page ||
                                                selectedVariant != variant) return@launch
                                            val exists = (selectedPage-1..selectedPage+1)
                                                .filter { it in 1..604 }.any { targetPage ->
                                                    strokesForPage(targetPage).any { it.tool == "smart_marker" &&
                                                        it.text == "smart:${match.ref.surah}:${match.ref.ayah}:$targetPage" }
                                                }
                                            // Determine the state from BEFORE the second tap, not from
                                            // the intermediate on-screen state that may already be toggled.
                                            val trustedTriple = originalTriple?.takeIf {
                                                it.first == selectedPage &&
                                                    SystemClock.uptimeMillis() - it.second <= 1500L
                                            }
                                            val wasHighlighted = trustedTriple?.third?.any { (candidate, before) ->
                                                val tag = "smart:${match.ref.surah}:${match.ref.ayah}:$candidate"
                                                before.any { it.tool == "smart_marker" && it.text == tag }
                                            } == true
                                            if (wasHighlighted) {
                                                // Only restore THIS ayah if a speculative double removed it.
                                                // Never wipe unrelated marks; never rebuild a newly made mark.
                                                if (!exists) {
                                                    trustedTriple!!.third.forEach { (candidate, before) ->
                                                        val tag = "smart:${match.ref.surah}:${match.ref.ayah}:$candidate"
                                                        val old = before.filter {
                                                            it.tool == "smart_marker" && it.text == tag
                                                        }
                                                        if (old.isNotEmpty()) {
                                                            val current = strokesForPage(candidate)
                                                            current.removeAll { it.tool == "smart_marker" && it.text == tag }
                                                            current.addAll(old)
                                                            learningDb.queueInkSave(candidate, current.toList())
                                                        }
                                                    }
                                                    smartUndoBefore = null; smartUndoAfter = null
                                                    smartRedoBefore = null; smartRedoAfter = null
                                                    inkCheckpoint = inkStrokes.toList()
                                                    ayahFeedback = ""
                                                }
                                                readerAyah = Q7HReaderSelectedAyah(
                                                    match.ref.surah, match.ref.ayah, selectedPage)
                                            } else if (exists) {
                                                // A NEW highlight was already applied by the instant double
                                                // action. Keep it untouched: no blink and no duplicate write.
                                                readerAyah = Q7HReaderSelectedAyah(
                                                    match.ref.surah, match.ref.ayah, selectedPage)
                                            } else {
                                                // The second tap was still resolving geometry when the third
                                                // arrived. Create the missing highlight exactly once.
                                                val color = prefs.inkSmartDefaultColor
                                                val markings = linkedMapOf(selectedPage to match.strokes.map {
                                                    it.copy(color = color)
                                                })
                                                for (neighbor in listOf(selectedPage - 1, selectedPage + 1)) {
                                                    if (neighbor !in 1..604) continue
                                                    val included = withContext(Dispatchers.IO) {
                                                        Q7HSmartAyahV10.includes(
                                                            context.applicationContext, neighbor, match.ref)
                                                    }
                                                    if (!included) continue
                                                    val neighborImage = withContext(Dispatchers.IO) {
                                                        mushaf.load(neighbor, selectedVariant,
                                                            mushafDecodeWidth, mushafDecodeHeight)
                                                    } ?: continue
                                                    val continuation = withContext(Dispatchers.Default) {
                                                        runCatching {
                                                            Q7HSmartAyahV10.select(
                                                                context.applicationContext, mushaf,
                                                                selectedVariant, neighborImage, neighbor,
                                                                0f, 0f, color, match.ref)
                                                        }.getOrNull()
                                                    } ?: continue
                                                    markings[neighbor] = continuation.strokes.map {
                                                        it.copy(color = color)
                                                    }
                                                }
                                                if (smartTapEpoch.get() != requestEpoch || selectedPage != page ||
                                                    selectedVariant != variant) return@launch
                                                smartUndoBefore = markings.keys.associateWith {
                                                    strokesForPage(it).toList()
                                                }
                                                markings.forEach { (targetPage, newMarks) ->
                                                    val marks = strokesForPage(targetPage)
                                                    val newIds = newMarks.map { it.text }
                                                        .filter { it.startsWith("smart:") }.toSet()
                                                    if (newIds.isNotEmpty()) marks.removeAll {
                                                        it.tool == "smart_marker" && it.text in newIds
                                                    }
                                                    marks.addAll(newMarks)
                                                    learningDb.queueInkSave(targetPage, marks.toList())
                                                }
                                                smartUndoAfter = markings.keys.associateWith {
                                                    strokesForPage(it).toList()
                                                }
                                                smartRedoBefore = null
                                                smartRedoAfter = null
                                                inkCheckpoint = inkStrokes.toList()
                                                readerAyah = Q7HReaderSelectedAyah(
                                                    match.ref.surah, match.ref.ayah, selectedPage)
                                                readerEraser = false
                                                controlsVisible = false
                                                showBriefAyahFeedback(
                                                    "Выделен · ${match.ref.surah}:${match.ref.ayah}")
                                            }
                                        }
                                        }
                                    fun dispatchReaderAction(action:String,imagePoint:InkPoint) {
                                        if(leafPage!=liveSmartPage.value || variant!=liveSmartVariant.value || inkEditing) return
                                        // Read-only actions also work on a clean page. Ink mutations reveal the saved ink layer.
                                        if(action in setOf("toggle","toggle_bookmark","select","bookmark","palette","clear","cover_word","cover_ayah","tool:cover","tool:smart_marker","eraser","tool:eraser")) {
                                            showInk=true;prefs.inkVisible=true
                                        }
                                        when(action) {
                                            "off" -> Unit
                                            "toggle", "toggle_bookmark", "select", "bookmark" -> highlightTap(imagePoint,action)
                                            "palette" -> paletteTap(imagePoint)
                                            "clear" -> clearTap(imagePoint)
                                            "play" -> playTap(imagePoint)
                                            "cover_word" -> coverTap(imagePoint,false)
                                            "cover_ayah" -> coverTap(imagePoint,true)
                                            "tool:cover" -> coverTap(imagePoint,false)
                                            "tool:smart_marker" -> highlightTap(imagePoint,"select")
                                            "eraser", "tool:eraser" -> {
                                                readerEraser=true;readerAyah=null;notice="Ластик активирован"
                                            }
                                            "controls" -> {controlsLocked=false;controlsVisible=!controlsVisible}
                                            "navigation" -> Q7HBottomNavSettings.enable(context,!Q7HBottomNavSettings.enabled)
                                            "settings" -> {
                                                readerAyah=null; readerSettingsStart="actions";switchSheet(SheetSection.SETTINGS)
                                            }
                                            "drawing", "tool:marker_single", "tool:marker_ruler_single", "tool:pen", "tool:pen_ruler", "tool:text", "tool:box" -> {
                                                if(loadedInk[page]==true) {
                                                    val chosen=action.removePrefix("tool:").takeIf { action.startsWith("tool:") }
                                                    readerRequestedInkTool=chosen
                                                    if(chosen!=null) {
                                                        inkTool=chosen
                                                        inkSize=when(chosen) {
                                                            "marker_single", "marker_ruler_single" -> .04f
                                                            "pen", "pen_ruler" -> .008f
                                                            else -> .010f
                                                        }
                                                    }
                                                    inkSessionBaseline=inkStrokes.toList()
                                                    inkSessionSnapshots.clear();inkSessionSnapshots[page]=inkSessionBaseline
                                                    smartUndoBefore=null;smartUndoAfter=null;smartRedoBefore=null;smartRedoAfter=null
                                                    readerAyah=null;readerEraser=false
                                                    inkEditing=true;showInk=true;prefs.inkVisible=true
                                                }
                                            }
                                            "menu", "tafsir", "tafsir_play" -> scope.launch {
                                                val requestEpoch=smartTapEpoch.incrementAndGet()
                                                val image=bitmap ?: return@launch
                                                val match=withContext(Dispatchers.Default) {
                                                    runCatching { Q7HSmartAyahV10.select(context.applicationContext,mushaf,
                                                        variant,image,leafPage,imagePoint.x,imagePoint.y,prefs.inkSmartDefaultColor) }.getOrNull()
                                                }
                                                if(smartTapEpoch.get()!=requestEpoch || liveSmartPage.value!=leafPage ||
                                                    liveSmartVariant.value!=variant || liveSmartEnvironment.value!==smartEnvironment) return@launch
                                                if(match==null) {notice="Не удалось надёжно определить аят";return@launch}
                                                val ref=match.ref
                                                if(action=="menu") {
                                                    val highlighted=(leafPage-1..leafPage+1).filter { it in 1..604 }.any { target ->
                                                        strokesForPage(target).any { it.tool=="smart_marker" && it.text=="smart:${ref.surah}:${ref.ayah}:$target" }
                                                    }
                                                    readerAyah=null
                                                    readerActionMenu=Q7HReaderActionMenu(ref.surah,ref.ayah,highlighted) { next ->
                                                        dispatchReaderAction(next,imagePoint)
                                                    }
                                                } else {
                                                    // If Tafsir was hidden, keep that preference: explicit action can still open it.
                                                    readerAyah=null;pendingTafsirAudio=null;pendingReaderAudio=null;readerAudioAyah=null
                                                    goToAyah(ref.surah,ref.ayah) {
                                                        Q7HAyahJumpBus.open(ref.surah,ref.ayah,SheetSection.TAFSIR,play=action=="tafsir_play")
                                                        switchSheet(SheetSection.TAFSIR)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    InkPageLayer(
                                        bitmap = bitmap!!,
                                        strokes = leafStrokes,
                                        showSavedInk = showInk,
                                        transientHighlights = audibleHighlight,
                                        tool = inkTool,
                                        inkColor = inkColor,
                                        width = inkSize,
                                        editable = inkEditing && leafPage == page && loadedInk[page] == true,
                                        // Use the physical page backdrop, not the outgoing page.
                                        coverColor = inkBackdrop,
                                        darkPage = dark,
                                        smartPrefs = prefs,
                                        readerSmartGestures = readerGesturesReady,
                                        readerEraser = showInk && !inkEditing && readerEraser && leafPage == page && loadedInk[page] == true,
                                        onSingleTap = {
                                            if(!inkEditing && leafPage==page) {
                                                controlsLocked=false
                                                controlsVisible=!controlsVisible
                                            }
                                        },
                                        onEraserActivate = {
                                            if(leafPage==page) {
                                                if(inkEditing) inkTool="eraser"
                                                else {readerEraser=true; readerAyah=null}
                                                notice="Ластик включён: удаляются только графические пометки"
                                            }
                                        },
                                        onDraft = { draft ->
                                            if (leafPage == page) {
                                                // Draw instantly; save a recovery checkpoint off-thread
                                                // at most every 750 ms. Completed strokes are queued in
                                                // onChanged, while ON_PAUSE forces durable final saving.
                                                inkDraft = draft
                                                val now = SystemClock.uptimeMillis()
                                                if (draft != null && now - lastInkDraftWrite >= 750L) {
                                                    learningDb.queueInkSave(leafPage,
                                                        leafStrokes.toList() + draft)
                                                    lastInkDraftWrite = now
                                                }
                                            }
                                        },
                                        onCoverTap = coverTap,
                                        onSmartTap = { point -> highlightTap(point,"toggle") },
                                        onSmartClear = clearTap,
                                        onSmartPlay = playTap,
                                        onDoubleSuperseded = { action ->
                                            if (leafPage == page) {
                                                // Invalidate any still-running asynchronous smart-marker selection.
                                                smartTapEpoch.incrementAndGet()
                                                when (action) {
                                                    "toggle" -> {
                                                        val snapshot = optimisticDoubleMarks
                                                        optimisticDoubleMarks = null
                                                        if (snapshot != null && snapshot.first == leafPage &&
                                                            SystemClock.uptimeMillis() - snapshot.second <= 1500L) {
                                                            if (prefs.readerTripleAction == "palette") {
                                                                // Keep the optimistic highlight on screen. A triple
                                                                // tap must never perform remove -> add on an unmarked ayah.
                                                                paletteTripleBefore = snapshot
                                                            } else {
                                                                // Other independently configurable triple actions
                                                                // must still supersede the speculative double action.
                                                                snapshot.third.forEach { (candidate, originalMarks) ->
                                                                    val currentMarks = strokesForPage(candidate)
                                                                    currentMarks.removeAll { it.tool == "smart_marker" }
                                                                    currentMarks.addAll(originalMarks)
                                                                    learningDb.queueInkSave(candidate, currentMarks.toList())
                                                                }
                                                                smartUndoBefore = null
                                                                smartUndoAfter = null
                                                                smartRedoBefore = null
                                                                smartRedoAfter = null
                                                                readerAyah = null
                                                                ayahFeedback = ""
                                                            }
                                                        }
                                                    }
                                                    "palette" -> if (prefs.readerTripleAction != "palette") readerAyah = null
                                                    "play" -> ayahController?.pause()
                                                }
                                            }
                                        },
                                        onSmartPalette = paletteTap,
                                        onReaderAction = ::dispatchReaderAction,
                                        onChanged = {
                                            if (leafPage == page) {
                                                val next = leafStrokes.toList()
                                                if (next != inkCheckpoint) {
                                                    inkUndoHistory.add(inkCheckpoint)
                                                    if (inkUndoHistory.size > 30) inkUndoHistory.removeAt(0)
                                                    inkCheckpoint = next
                                                    inkRedoHistory.clear();coverRedo.clear()
                                                    learningDb.queueInkSave(leafPage, next)
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            } // Nothing misleading is drawn while a bitmap is being decoded.
                        }
                    }
                }
                // Quick verse palette: one double tap on the page creates a
                // grey one-layer highlight; these chips recolor only the tagged
                // selected verse, including a continuation on the next page.
                val directAyah = readerAyah
                if (directAyah != null && sheet == null && !inkEditing) {
                    val tajweedColors=inkPalette.filter { it.tajweed }
                        .sortedBy { it.sortOrder }.take(8)
                    val extraColors=listOf(
                        if(dark) 0xFFFFFFFFL else 0xFF202020L,
                        0xFFD8C5A6L,0xFFAF72DCL
                    ) + inkPalette.filter { it.custom }.sortedBy {it.sortOrder}.map {it.argb}
                    val paletteMarginPx=with(inkDensity) { 8.dp.roundToPx() }
                    val paletteWidth = readerPaletteMeasured.width.coerceAtMost(inkHostSize.width)
                    val paletteHeight = readerPaletteMeasured.height.coerceAtMost(inkHostSize.height)
                    val paletteX = ((inkHostSize.width-paletteWidth)/2).coerceAtLeast(0)
                    val paletteTravel = (inkHostSize.height-paletteHeight).coerceAtLeast(0)
                    val visualPaletteY = Q7HOverlayPlacement.paletteY(
                        inkHostSize.height, paletteHeight, readerPaletteY, paletteX,
                        paletteWidth, readerPlayerRect?.let {
                            Q7HOverlayPlacement.Rect(it.left,it.top,it.right,it.bottom)
                        }, paletteMarginPx)
                    SideEffect { if (readerPaletteTop != visualPaletteY) readerPaletteTop = visualPaletteY }
                    val latestVisualY = rememberUpdatedState(visualPaletteY)
                    val paletteDrag = Modifier.pointerInput(paletteTravel, inkHostSize.height) {
                        detectDragGestures { change, delta ->
                            change.consume()
                            if (paletteTravel > 0) {
                                readerPaletteY = ((latestVisualY.value + delta.y) / paletteTravel)
                                    .coerceIn(0f,1f)
                                prefs.readerQuickPaletteY = readerPaletteY
                            }
                        }
                    }
                    Surface(
                        modifier=Modifier
                            .align(Alignment.TopStart)
                            .offset { IntOffset(paletteX,visualPaletteY) }
                            .onSizeChanged { readerPaletteMeasured=it },
                        shape=RoundedCornerShape(24.dp),
                        color=MaterialTheme.colorScheme.surface,
                        contentColor=MaterialTheme.colorScheme.onSurface,
                        shadowElevation=9.dp,
                        tonalElevation=4.dp
                    ) {
                        Row(Modifier.widthIn(max=with(inkDensity) {
                            (inkHostSize.width.toDp() - 4.dp).coerceAtLeast(1.dp).coerceAtMost(390.dp)
                        }).fillMaxWidth().padding(horizontal=5.dp,vertical=5.dp),
                            verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                                verticalAlignment=Alignment.CenterVertically,
                                horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                            Text("${directAyah.surah}:${directAyah.ayah}",
                                style=MaterialTheme.typography.labelSmall)
                            val paletteArgb=tajweedColors.map {it.argb} + extraColors
                            paletteArgb.forEachIndexed { index, argb ->
                                if(index==tajweedColors.size) VerticalDivider(
                                    modifier=Modifier.height(28.dp).padding(start=4.dp,end=4.dp),
                                    color=MaterialTheme.colorScheme.outlineVariant)
                                Box(Modifier.size(28.dp)
                                    .background(Color(argb.toInt()),CircleShape)
                                    .border(1.dp,MaterialTheme.colorScheme.outline,CircleShape)
                                    .clickable {
                                        for(targetPage in listOf(directAyah.page-1,directAyah.page,directAyah.page+1)) {
                                            if(targetPage !in 1..604)continue
                                            val markList=strokesForPage(targetPage)
                                            val tag="smart:${directAyah.surah}:${directAyah.ayah}:$targetPage"
                                            var changed=false
                                            for(i in markList.indices) {
                                                val stroke=markList[i]
                                                if(stroke.tool=="smart_marker" && stroke.text==tag) {
                                                    markList[i]=stroke.copy(color=argb)
                                                    changed=true
                                                }
                                            }
                                            if(changed)learningDb.queueInkSave(targetPage,markList.toList())
                                        }
                                        readerAyah=null
                                    }
                                )
                            }
                            IconButton(onClick={
                                playReaderVerse(directAyah.surah, directAyah.ayah)
                            },modifier=Modifier.size(35.dp)) {
                                Icon(Icons.Default.PlayArrow,"Слушать этот аят",Modifier.size(23.dp))
                            }
                            } // Only color chips and play button scroll; fixed controls stay visible.
                            IconButton(onClick={
                                readerPaletteY = .76f; prefs.readerQuickPaletteY = readerPaletteY
                            },modifier=Modifier.size(34.dp)) {
                                Icon(Icons.Default.RestartAlt,"Вернуть палитру на исходную позицию",Modifier.size(20.dp))
                            }
                            IconButton(onClick={readerAyah=null},modifier=Modifier.size(34.dp)) {
                                Icon(Icons.Default.Close,"Закрыть цвета",Modifier.size(20.dp))
                            }
                            Icon(Icons.Default.DragHandle,"Переместить палитру только вверх или вниз",
                                modifier=Modifier.size(30.dp).then(paletteDrag))
                        }
                    }
                }
                // Three movable shapes share the existing Tafsir Media3 channel.
                val audioRef = readerAudioAyah
                LaunchedEffect(audioRef, sheet, inkEditing) {
                    if (audioRef == null || sheet != null || inkEditing) readerPlayerRect = null
                }
                if (audioRef != null && sheet == null && !inkEditing) {
                    Q7HReaderFloatingPlayer(
                        target=audioRef.surah to audioRef.ayah,
                        hostSize=inkHostSize,
                        playback=ayahSnapshot,controller=ayahController,prefs=prefs,
                        reciters=reciters,reciterError=reciterError,
                        selectedReciter=selectedReciter,onReciter=::selectAyahReciter,
                        endMode=ayahMode,onEndMode=::selectAyahMode,
                        onPlayVerse=::playReaderVerse,
                        onBoundsChanged={ bounds ->
                            if (readerPlayerRect != bounds) readerPlayerRect = bounds
                        },
                        onClose={
                            readerPlayerRect = null
                            // Close means STOP; collapsing never stops background audio.
                            pendingReaderAudio=null
                            ayahController?.pause()
                            ayahController?.stop()
                            readerAudioAyah=null
                        }
                    )
                }
                if(readerEraser && !inkEditing && sheet==null) {
                    Surface(
                        modifier=Modifier.align(Alignment.TopCenter).padding(top=16.dp),
                        color=MaterialTheme.colorScheme.secondaryContainer,
                        shape=RoundedCornerShape(16.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically,
                            modifier=Modifier.padding(start=10.dp)) {
                            Icon(Icons.Default.AutoFixOff,null,Modifier.size(18.dp))
                            Text("Ластик включён",style=MaterialTheme.typography.labelSmall)
                            TextButton(onClick={readerEraser=false}) { Text("Выключить") }
                        }
                    }
                }
                // Telegram-like reveal applies only to light/dark changes.
                // Ordinary page swipes are the default, undistorted HorizontalPager.
                themeReveal?.let { frame ->
                    TelegramThemeReveal(
                        frame = frame,
                        progress = themeRevealProgress.value,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                // Always in a measured overlay; panel and square are clamped to viewport.
                if(inkEditing) {
                    val bounds = q7hInkPositionBounds(
                        inkHostSize, inkPanelSize, inkToolbarState == "square",
                        inkDensity.density
                    )
                    val currentX = .5f
                    val currentY = if (inkToolbarState == "square") inkSquareY else inkPanelY
                    Box(Modifier.align(Alignment.TopStart)
                        .offset { IntOffset(bounds.xAt(currentX).toInt(), bounds.yAt(currentY).toInt()) }
                        .onSizeChanged { inkPanelSize=it }) {
                        InkToolbar(tool=inkTool,onTool={chosen ->
                            inkTool=chosen
                            inkSize=when(chosen) {
                                "marker_single",
                                "marker_ruler_single","smart_marker" -> .04f
                                "cover" -> .10f
                                "pen","pen_ruler" -> .008f
                                else -> .010f
                            }
                            prefs.inkStrokeSize=inkSize
                        },
                        color=inkColor,onColor={inkColor=it;prefs.inkSelectedColor=it},
                        thickness=inkSize,onThickness={inkSize=it;prefs.inkStrokeSize=it},
                        palette=inkPalette,pinnedTajweed=prefs.inkPinTajweedRow,
                        orderedTools=prefs.inkToolOrder,
                        smartPrefs=prefs,
                        onCreateColor={chosen,meaning ->
                            inkColor=chosen;prefs.inkSelectedColor=chosen
                            scope.launch {
                                val fresh = withContext(Dispatchers.IO) {
                                    learningDb.addInkColor(chosen,meaning)
                                    learningDb.inkColors()
                                }
                                inkPalette = fresh
                            }
                        },
                        onSave={
                            learningDb.queueInkSave(page,inkStrokes.toList()+listOfNotNull(inkDraft))
                            inkDraft=null;inkEditing=false
                            inkSessionSnapshots.clear()
                            smartUndoBefore=null;smartUndoAfter=null
                            smartRedoBefore=null;smartRedoAfter=null
                        },
                        canUndo=inkUndoHistory.isNotEmpty(),canRedo=inkRedoHistory.isNotEmpty(),
                        canClear=inkStrokes.isNotEmpty(),
                        state=inkToolbarState,
                        collapsedSlider=prefs.inkCollapsedSlider,
                        collapsedTools=prefs.inkCollapsedTools,
                        collapsedTajweed=prefs.inkCollapsedTajweed,
                        doubleTapSquare=prefs.inkDoubleTapSquare,
                        longPressCompact=prefs.inkLongPressCompact,
                        onCollapse={
                            inkToolbarState=if(inkToolbarState=="collapsed")"expanded" else "collapsed"
                            persistInkPosition()
                        },
                        onMinimize={
                            inkToolbarState=if(inkToolbarState=="square")"expanded" else "square"
                            // Reuse the stored floating-square coordinates on every minimize.
                            // Do not reset the square to the bottom-right on each toggle.
                            persistInkPosition()
                        },
                        onVerticalDrag={dp -> inkMove(0f,with(inkDensity){dp.dp.toPx()})},
                        onHorizontalDrag={dp -> inkMove(with(inkDensity){dp.dp.toPx()},0f)},
                        onDragFinished={persistInkPosition()},
                        onResetPosition={ resetInkPosition(); persistInkPosition() },
                        onClose={
                            learningDb.queueInkSave(page, inkStrokes.toList() + listOfNotNull(inkDraft))
                            inkDraft=null; inkEditing=false
                            inkSessionSnapshots.clear()
                            smartUndoBefore=null; smartUndoAfter=null
                            smartRedoBefore=null; smartRedoAfter=null
                        },
                        maxPanelHeight = if (inkHostSize.height > 0)
                            with(inkDensity) { inkHostSize.height.toDp() - 10.dp }
                                .coerceAtLeast(150.dp)
                        else 440.dp,
                        onUndo = {
                            coverEpoch.incrementAndGet()
                            val before=smartUndoBefore
                            val after=smartUndoAfter
                            if(before!=null && after?.get(page)==inkStrokes.toList()) {
                                before.forEach { (changedPage, marks) ->
                                    val target=strokesForPage(changedPage)
                                    target.clear();target.addAll(marks)
                                    learningDb.queueInkSave(changedPage,marks)
                                }
                                if(inkUndoHistory.isNotEmpty())inkUndoHistory.removeAt(inkUndoHistory.lastIndex)
                                inkCheckpoint=inkStrokes.toList()
                                smartRedoBefore=before
                                smartRedoAfter=after
                                smartUndoBefore=null;smartUndoAfter=null
                            } else if (inkUndoHistory.isNotEmpty()) {
                                val redoSnapshot=ArrayList(inkStrokes)
                                inkRedoHistory.add(redoSnapshot)
                                val prior = inkUndoHistory.removeAt(inkUndoHistory.lastIndex)
                                coverUndo.remove(prior)?.let { history ->
                                    history.before.filterKeys { it!=page }.forEach { (target,marks) ->
                                        val list=strokesForPage(target)
                                        list.clear();list.addAll(marks);learningDb.queueInkSave(target,marks)
                                    }
                                    coverRedo[redoSnapshot]=history
                                }
                                inkStrokes.clear(); inkStrokes.addAll(prior)
                                inkCheckpoint = prior
                                learningDb.queueInkSave(page, prior)
                            }
                        },
                        onRedo = {
                            coverEpoch.incrementAndGet()
                            val redo=smartRedoAfter
                            if(redo!=null && smartRedoBefore!=null && redo.keys.all { key ->
                                strokesForPage(key).toList()==smartRedoBefore?.get(key)
                            }) {
                                smartUndoBefore=redo.keys.associateWith { strokesForPage(it).toList() }
                                inkUndoHistory.add(inkStrokes.toList())
                                redo.forEach { (changedPage, marks) ->
                                    val target=strokesForPage(changedPage)
                                    target.clear();target.addAll(marks)
                                    learningDb.queueInkSave(changedPage,marks)
                                }
                                inkCheckpoint=inkStrokes.toList()
                                smartUndoAfter=redo;smartRedoAfter=null;smartRedoBefore=null
                            } else if (inkRedoHistory.isNotEmpty()) {
                                val undoSnapshot=ArrayList(inkStrokes)
                                inkUndoHistory.add(undoSnapshot)
                                val redo = inkRedoHistory.removeAt(inkRedoHistory.lastIndex)
                                coverRedo.remove(redo)?.let { history ->
                                    history.after.filterKeys { it!=page }.forEach { (target,marks) ->
                                        val list=strokesForPage(target)
                                        list.clear();list.addAll(marks);learningDb.queueInkSave(target,marks)
                                    }
                                    coverUndo[undoSnapshot]=history
                                }
                                inkStrokes.clear(); inkStrokes.addAll(redo)
                                inkCheckpoint = redo
                                learningDb.queueInkSave(page, redo)
                            }
                        }, onClear = { coverEpoch.incrementAndGet(); clearInkDialog = true })
                    }
                }

                if (!inkEditing) AnimatedVisibility(
                    visible = controlsVisible && !controlsLocked,
                    enter = fadeIn(), exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    val actionSlot: @Composable (String) -> Unit = { key ->
                        when(key) {
                            "panel" -> IconButton(onClick = { switchSheet(sheetVisibility.openingSection(preferredSheet)) }) {
                                Icon(Icons.Default.KeyboardArrowUp,"Открыть панель")
                            }
                            "contents" -> IconButton(onClick = {
                                // Opening navigation must not replace the last user-selected section.
                                scope.launch { drawerState.open() }
                            }) { Icon(Icons.Default.FormatListBulleted,"Навигация") }
                            "theme" -> IconButton(onClick = {
                                changeAppearance(nextMode=if(dark) "light" else "dark")
                            }) { Icon(if(dark) Icons.Default.LightMode else Icons.Default.DarkMode,"Сменить тему") }
                            "layers" -> IconButton(onClick = {
                                showInk=!showInk
                                prefs.inkVisible=showInk
                                if(!showInk) inkEditing=false
                            }) { Icon(if(showInk) Icons.Default.Layers else Icons.Default.LayersClear,
                                if(showInk) "Чистая страница" else "Показать пометки") }
                            "bookmark" -> {
                    Box {
                        IconButton(onClick = { bookmarkMenu = true }) {
                            val assigned = remember(bookmarks,page) { bookmarks.filter { it.page == page }.map { it.type } }
                            val primary = Q7HBookmarkPrimary.primary(context, Q7HBookmarkPrimary.page(page), assigned)
                            Q7HBookmarkStack(assigned, primary)
                        }
                        LearningBookmarkMenu(
                            expanded = bookmarkMenu, page = page,
                            primaryKey = Q7HBookmarkPrimary.page(page),
                            types = bookmarkTypes,
                            bookmarks = bookmarks,
                            onDismiss = { bookmarkMenu = false },
                            onToggle = { type ->
                                val pageAtClick = page
                                val current = bookmarks.firstOrNull { it.page == pageAtClick && it.typeId == type.id }
                                val detached = if (current == null) emptyList() else learningNotes
                                    .filter { it.bookmarkId == current.id }.map { note ->
                                        note.copy(bookmarkId = null,
                                            scope = if(note.scope == NoteScope.NONE) NoteScope.PAGE else note.scope,
                                            number = if(note.scope == NoteScope.NONE) current.page else note.number)
                                    }
                                bookmarkMenu = false
                                writeLearningData {
                                    if (current != null) {
                                        detached.forEach(learningDb::saveNote)
                                        learningDb.removeBookmark(current.id)
                                    } else learningDb.addBookmark(pageAtClick, type.id)
                                }
                            },
                            onEdit = { typeEditor = it; bookmarkMenu = false },
                            onCreate = { newTypeEditor = true; bookmarkMenu = false },
                            onRemove = {
                                val chosenMarks = bookmarks.filter { it.page == page }
                                val detached = chosenMarks.flatMap { mark ->
                                    learningNotes.filter { it.bookmarkId == mark.id }.map { note ->
                                        note.copy(bookmarkId = null,
                                            scope = if(note.scope == NoteScope.NONE) NoteScope.PAGE else note.scope,
                                            number = if(note.scope == NoteScope.NONE) mark.page else note.number)
                                    }
                                }
                                bookmarkMenu = false
                                writeLearningData {
                                    detached.forEach(learningDb::saveNote)
                                    chosenMarks.forEach { learningDb.removeBookmark(it.id) }
                                }
                            }
                        )
                    }
                            }
                            "tajweed" -> IconButton(onClick={changeAppearance(nextTajweed=!tajweed)}) {
                                Icon(if(tajweed) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    if(tajweed) "Отключить таджвид" else "Включить таджвид")
                            }
                            "goto" -> IconButton(onClick={showToolbarPageJump=true}) {
                                Icon(Icons.Default.FindInPage,"Перейти")
                            }
                            "draw" -> IconButton(onClick={
                                if (loadedInk[page] != true) {
                                    notice = "Подготавливаем графические заметки страницы…"
                                } else if(!inkEditing) {
                                    inkSessionBaseline=inkStrokes.toList()
                                    inkSessionSnapshots.clear()
                                    inkSessionSnapshots[page]=inkSessionBaseline
                                    smartUndoBefore=null;smartUndoAfter=null
                                    smartRedoBefore=null;smartRedoAfter=null
                                    inkEditing=true
                                    showInk=true; prefs.inkVisible=true
                                } else {
                                    learningDb.queueInkSave(page,inkStrokes.toList()+listOfNotNull(inkDraft))
                                    inkDraft=null;inkEditing=false
                                    inkSessionSnapshots.clear()
                                    smartUndoBefore=null;smartUndoAfter=null
                                    smartRedoBefore=null;smartRedoAfter=null
                                }
                            }) { Icon(if(inkEditing) Icons.Default.Check else Icons.Default.Edit,
                                if(inkEditing) "Завершить пометки" else "Рисовать на странице") }
                        }
                    }
                    Q7HFloatingMushafToolbar(
                        bottomEnabled=bottomNavigation, inkEditing=inkEditing,
                        readerDark=dark, action=actionSlot
                    )
                }
                // The Tafsir up-arrow is now INSIDE the main navigation toolbar.
                // Do not render a second floating arrow below it.
                AnimatedVisibility(
                    visible = ayahFeedback.isNotBlank(),
                    enter = fadeIn(), exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopCenter)
                        .offset { IntOffset(0, if (readerAyah != null && readerPaletteMeasured.height > 0) {
                            val gap = with(inkDensity) { 8.dp.roundToPx() }
                            val above = readerPaletteTop - ayahFeedbackMeasured.height - gap
                            val below = readerPaletteTop + readerPaletteMeasured.height + gap
                            val freeBelow = inkHostSize.height - below
                            (if (above >= 0 && (freeBelow < ayahFeedbackMeasured.height || above >= 0)) above else below)
                                .coerceIn(0,(inkHostSize.height-ayahFeedbackMeasured.height).coerceAtLeast(0))
                        } else (inkHostSize.height-ayahFeedbackMeasured.height-with(inkDensity){75.dp.roundToPx()})
                            .coerceAtLeast(0)) }
                        .padding(horizontal=20.dp)
                        .onSizeChanged { ayahFeedbackMeasured = it }
                ) {
                    Snackbar(
                        modifier = Modifier.widthIn(max=320.dp),
                        shape = RoundedCornerShape(14.dp),
                        containerColor = MaterialTheme.colorScheme.inverseSurface,
                        contentColor = MaterialTheme.colorScheme.inverseOnSurface
                    ) { Text(ayahFeedback, style=MaterialTheme.typography.bodySmall) }
                }
                if (notice.isNotBlank()) {
                    Surface(
                        modifier = Modifier.align(Alignment.TopCenter)
                            .fillMaxWidth().padding(top = 62.dp, start = 8.dp, end = 8.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                notice, modifier = Modifier.weight(1f).padding(10.dp),
                                style = MaterialTheme.typography.bodySmall
                            )
                            IconButton(onClick = { notice = "" }) {
                                Icon(Icons.Default.Close, "Закрыть уведомление")
                            }
                        }
                    }
                }
            }
        }
        if (typeEditor != null || newTypeEditor) {
            val existing = typeEditor
            BookmarkTypeEditor(initial = existing,
                onDismiss = { typeEditor = null; newTypeEditor = false },
                onSave = { name, purpose, color, icon ->
                    typeEditor = null; newTypeEditor = false
                    writeLearningData { learningDb.saveType(existing?.id, name, purpose, color, icon) }
                },
                onDelete = existing?.takeIf { it.custom }?.let { removable ->
                    ({
                        typeEditor = null
                        writeLearningData { learningDb.deleteCustomType(removable.id) }
                    })
                })
        }
        noteEditor?.let { editing ->
            LearningNoteEditor(initial = editing, bookmarks = bookmarks,
                onDismiss = { noteEditor = null }, onSave = { result ->
                    noteEditor = null
                    writeLearningData { learningDb.saveNote(result) }
                })
        }
        if (clearInkDialog) AlertDialog(onDismissRequest = { clearInkDialog = false },
            title = { Text("Удалить все пометки?") },
            text = { Text("Будут удалены только рисунки на странице $page. Исходный мусхаф останется неизменным.") },
            confirmButton = { TextButton(onClick = {
                inkUndoHistory.add(inkStrokes.toList())
                if (inkUndoHistory.size > 30) inkUndoHistory.removeAt(0)
                inkStrokes.clear(); inkRedoHistory.clear()
                inkCheckpoint = emptyList()
                learningDb.queueInkSave(page, emptyList())
                clearInkDialog = false
            }) { Text("Очистить") } },
            dismissButton = { TextButton(onClick = { clearInkDialog = false }) { Text("Отмена") } })
        readerActionMenu?.let { menu -> Q7HReaderActionPopup(menu,onDismiss={readerActionMenu=null}) }
        readerBookmarkRef?.let { ref ->
            key(ref) {
                Q7HAyahCategoryPopup(ref.first,ref.second,readerBookmarkOpen,
                    onDismiss={readerBookmarkOpen=false},database=learningDb,addOnly=true)
            }
        }
        if (sheet != null) ModalBottomSheet(
            // Always pinned: the reader must never accidentally dismiss a
            // long tafsir or the audio catalog with a vertical swipe/tap.
            onDismissRequest = {},
            sheetState = sheetState,
            sheetGesturesEnabled = false,
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            dragHandle = {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp, end = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.End
                ) {
                    if(!bottomNavigation && Q7HReaderOptions.topClose) {
                        IconButton(onClick = { sheet = null }) {
                            Icon(Icons.Default.Close, "Закрыть панель")
                        }
                    }
                }
            }
        ) {
            Column(Modifier.fillMaxWidth().fillMaxHeight(0.93f)) {
                if (!bottomNavigation) {
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                        SingleChoiceSegmentedButtonRow(
                            Modifier.width((visibleSections.size * 134).dp).padding(horizontal = 8.dp, vertical = 5.dp)
                        ) {
                            visibleSections.forEachIndexed { index, (target, title) ->
                                    SegmentedButton(selected = sheet == target, onClick = {
                                        switchSheet(target)
                                    }, shape = SegmentedButtonDefaults.itemShape(index, visibleSections.size)) {
                                        Text(title, maxLines = 1, fontSize = 12.sp)
                                    }
                                }
                        }
                    }
                    HorizontalDivider()
                }
                // Sheet content consumes remaining space; the dock sits BELOW audio mini players.
                Box(Modifier.weight(1f).fillMaxWidth()) {
                when (sheet) {
                    SheetSection.AUDIO -> AudioPanel(
                        bottomNavEnabled = bottomNavigation,
                        rangeRequest = if(bottomRangeSection==SheetSection.AUDIO) bottomRangeSerial else 0,
                        onRangeRequestConsumed = { bottomRangeSerial = 0 },
                        category = audioSegment,
                        onCategory = { selected ->
                            audioSegment = selected
                            prefs.lastAudioSegment = selected.name
                        },
                        prefs = prefs,
                        playback = hadrSnapshot, controller = hadrController,
                        timings = timings, activeSurah = playingSurah, currentPage = page,
                        onPlay = {
                            if (hadrSnapshot.mediaId != "hadr") beginHadr()
                            else if (hadrSnapshot.playing) hadrController?.pause()
                            else if (hadrSnapshot.error != null) {
                                // Keep the last valid position and reopen the source.
                                beginHadr(hadrSnapshot.positionMs)
                            } else {
                                if (hadrSnapshot.ended) hadrController?.seekTo(0L)
                                if (hadrController?.playbackState == Player.STATE_IDLE) hadrController?.prepare()
                                hadrController?.play()
                            }
                        },
                        onRangePlay = { segment, from, to, mode ->
                            val start = timings.seekMs(segment,from)
                            val finish = timings.seekMs(segment,to)
                            val after = timings.seekMs(segment,to+1)
                            val isLast = timings.marks(segment).lastOrNull()?.number == to
                            if (start == null || finish == null ||
                                (after == null && !isLast) ||
                                (after != null && after <= start)) {
                                notice = "Для этого отрезка не хватает корректных таймингов"
                            } else if (Q7HRangeState.hadr(context,segment,from,to,mode)) {
                                prefs.setHadrActiveSegment(segment.name,from)
                                if (hadrSnapshot.mediaId != "hadr" || hadrSnapshot.error != null)
                                    beginHadr(start)
                                else if (hadrSnapshot.seekable) {
                                    hadrController?.seekTo(HadrSeekPolicy.clampMs(start,hadrSnapshot.durationMs))
                                    hadrController?.play()
                                } else beginHadr(start)
                            }
                        },
                        onJump = { segment, index ->
                            val time = timings.seekMs(segment, index)
                            if (time == null) notice = "Тайминг ${segment.title.lowercase()} №$index пока не задан"
                            else {
                                Q7HRangeState.clearHadr(context)
                                prefs.setHadrActiveSegment(segment.name, index)
                                if (hadrSnapshot.mediaId != "hadr" || hadrSnapshot.error != null) {
                                    beginHadr(time)
                                } else if (!hadrSnapshot.seekable) {
                                    notice = "Запись MP3 ещё не готова к перемотке"
                                } else {
                                    hadrController?.seekTo(HadrSeekPolicy.clampMs(time, hadrSnapshot.durationMs))
                                }
                            }
                        }
                    )
                    SheetSection.TAFSIR -> TafsirPanel(
                        bottomNavEnabled = bottomNavigation,
                        rangeRequest = if(bottomRangeSection==SheetSection.TAFSIR) bottomRangeSerial else 0,
                        onRangeRequestConsumed = { bottomRangeSerial = 0 },
                        prefs = prefs,
                        page = page, store = tafsir,
                        quranScript = quranScript, tajweed = tajweed,
                        wordStore = wordStore,
                        playback = ayahListSnapshot, controller = ayahController,
                        reciters = reciters, reciterError = reciterError,
                        selectedReciter = selectedReciter,
                        onReciter = ::selectAyahReciter,
                        endMode = ayahMode, onEndMode = ::selectAyahMode,
                        onPlayVerse = ::playVerse,
                        onPlayJumpVerse = ::ensureTafsirVersePlaying,
                        onNoteAyah = { s, a ->
                            noteEditor = learningNotes.firstOrNull {
                                it.scope == NoteScope.AYAH && it.surah == s && it.firstAyah == a
                            } ?: LearningNote(scope = NoteScope.AYAH, surah = s, firstAyah = a, lastAyah = a)
                        },
                        onQuoteAyah=::quoteIntoNote,
                        database=learningDb,
                        jumpToAyah=Q7HAyahJumpBus.pending,
                        onNavigate={showToolbarPageJump=true},
                        onPanelClose={sheet=null},
                        onPanelSection=::switchSheet,
                        onPlayRange = { fromSurah, fromAyah, toSurah, toAyah, mode ->
                            val intendedReciter = if (mode == AyahEndMode.ALL_RECITERS) {
                                reciters.firstOrNull { it.repository == prefs.manuallySelectedReciter }
                                    ?: reciters.firstOrNull {
                                        it.repository.removePrefix("q7h_").lowercase() in
                                            setOf("shatri","abubakrshatri","abubakrashshaatree")
                                    } ?: reciters.firstOrNull()
                            } else {
                                reciters.firstOrNull { it.repository == selectedReciter }
                                    ?: reciters.firstOrNull()
                            }
                            if (intendedReciter == null || ayahController == null) {
                                notice = "Плеер аятов или чтецы ещё не загружены"
                            } else {
                                ayahMode = mode
                                prefs.ayahEndMode = mode.name
                                Q7HRangeOverlay.start(SheetSection.TAFSIR)
                                ayahConnection.playAyahRange(intendedReciter,fromSurah,fromAyah,
                                    toSurah,toAyah,mode)
                            }
                        },
                        onPlayPreface = { part: PrefacePart ->
                            if (ayahController == null) {
                                notice = "Плеер аятов ещё подключается"
                            } else if (ayahSnapshot.mediaId == "preface:${part.name}" && ayahSnapshot.playing) {
                                ayahController?.pause()
                            } else {
                                val exists = runCatching {
                                    context.assets.open("quran/${part.fileName}").use { true }
                                }.getOrDefault(false)
                                if (!exists) {
                                    notice = "Аудиозапись недоступна"
                                } else {
                                    ayahConnection.playPreface(part)
                                }
                            }
                        },
                        onPrevious = { goToPage(page - 1) },
                        onNext = { goToPage(page + 1) }
                    )
                    SheetSection.HAFIZ -> HafizDiaryPanelEnhanced(
                        bottomNavEnabled = bottomNavigation,
                        rangeRequest = if(bottomRangeSection==SheetSection.HAFIZ) bottomRangeSerial else 0,
                        onRangeRequestConsumed = { bottomRangeSerial = 0 },
                        page = page, tafsir = tafsir, prefs = prefs, db = learningDb,
                        tajweed = tajweed,wordStore=wordStore,
                        playback=diaryListSnapshot, controller=diaryController,
                        reciters=reciters,reciterError=reciterError,
                        selectedReciter=selectedReciter,
                        onReciter={ chosen ->
                            selectedReciter=chosen
                            prefs.selectedReciter=chosen
                            if(diarySnapshot.playing && diarySnapshot.mediaId.startsWith("ayah:")) {
                                val parts=diarySnapshot.mediaId.split(':')
                                val reciter=reciters.firstOrNull { it.repository==chosen }
                                if(parts.size>=3 && reciter!=null) {
                                    val s=parts[1].toIntOrNull()
                                    val a=parts[2].toIntOrNull()
                                    if(s!=null && a!=null) diaryConnection.playAyah(reciter,s,a,diaryMode)
                                }
                            }
                        },
                        endMode=diaryMode,onEndMode={ next ->
                            if (diaryMode == AyahEndMode.ALL_RECITERS && next == AyahEndMode.REPEAT_N)
                                restorePersonalReciterPreference()
                            if(separateHafiz) {
                                hafizMode=next; prefs.hafizEndMode=next.name
                            } else {
                                ayahMode=next; prefs.ayahEndMode=next.name
                            }
                            diaryConnection.setAyahEndMode(next)
                        },
                        onPlayVerse=::playDiaryVerse,
                        onNoteAyah = { s, a ->
                            noteEditor = learningNotes.firstOrNull {
                                it.scope == NoteScope.AYAH && it.surah == s && it.firstAyah == a
                            } ?: LearningNote(scope = NoteScope.AYAH, surah = s, firstAyah = a, lastAyah = a)
                        },
                        onQuoteAyah=::quoteIntoNote,
                        jumpToAyah=Q7HAyahJumpBus.pending,
                        onNavigate={showToolbarPageJump=true},
                        onPanelClose={sheet=null},
                        onPanelSection=::switchSheet,
                        onPlayRange={ fromS,fromA,toS,toA,mode ->
                            val reciter=reciters.firstOrNull { it.repository==selectedReciter }
                            if(reciter == null || diaryController == null) {
                                notice="Плеер Дневника хафиза или чтецы не загружены"
                            } else {
                                Q7HRangeOverlay.start(SheetSection.HAFIZ)
                                if(separateHafiz) {
                                    hafizMode=mode; prefs.hafizEndMode=mode.name
                                } else {
                                    ayahMode=mode; prefs.ayahEndMode=mode.name
                                }
                                diaryConnection.playAyahRange(reciter,fromS,fromA,toS,toA,mode)
                            }
                        },
                        onPrevious = { goToPage(page - 1) },
                        onNext = { goToPage(page + 1) }
                    )
                    SheetSection.TAJWEED -> Column(Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState()).padding(16.dp)) {
                        Q7HTajweedColorLegend()
                    }
                    SheetSection.SETTINGS -> SettingsPanel(
                        prefs = prefs,
                        mode = themeMode, setMode = { changeAppearance(nextMode = it) },
                        palette = palette, setPalette = { palette = it; prefs.palette = it },
                        contrast = contrast, setContrast = { contrast = it; prefs.contrastLevel = it },
                        tajweed = tajweed, setTajweed = { changeAppearance(nextTajweed = it) },
                        autoFlip = autoFlip, setAutoFlip = { autoFlip = it; prefs.autoFlip = it },
                        keepAwake = keepAwake, setKeepAwake = { keepAwake = it; prefs.keepAwake = it },
                        separateHafiz=separateHafiz, setSeparateHafiz={ enabled ->
                            // Stop the previous channel when changing routing, not the other player's state.
                            if(enabled!=separateHafiz) {
                                Q7HRangeOverlay.close(context,
                                    if(separateHafiz) AudioChannel.HAFIZ else AudioChannel.AYAH,
                                    if(separateHafiz) hafizController else ayahController)
                                separateHafiz=enabled
                                prefs.separateHafizPlayer=enabled
                            }
                        },
                        reciters = reciters,
                        mushaf = mushaf,
                        initialCategory = readerSettingsStart
                    )
                    null -> Unit
                }
                }
                if (!bottomNavigation && Q7HReaderOptions.bottomClose &&
                    (sheet==SheetSection.TAJWEED || sheet==SheetSection.SETTINGS)) {
                    Box(Modifier.fillMaxWidth(),contentAlignment=Alignment.CenterEnd) {
                        IconButton(onClick={sheet=null}) { Icon(Icons.Default.KeyboardArrowDown,"Закрыть панель") }
                    }
                }
                if (bottomNavigation) Q7HBottomSheetDock(
                    section = sheet ?: SheetSection.AUDIO,
                    options = visibleSections.map { it.first },
                    onSection = ::switchSheet,
                    onClose = { bottomRangeSerial = 0; sheet = null },
                    page = page,
                    onPrevious = { goToPage(page - 1) },
                    onNext = { goToPage(page + 1) },
                    onNavigate = { showToolbarPageJump = true },
                    audioCategory = audioSegment,
                    onAudioCategory = { selected ->
                        audioSegment = selected
                        prefs.lastAudioSegment = selected.name
                    },
                    onRange = { sheet?.let(::requestBottomRange) },
                    readerDark = dark
                )
            }
        }
        if (showToolbarPageJump) {
            PageJumpDialog(
                initialPage = page,
                descriptions = catalogDetails,
                onDismiss = { showToolbarPageJump = false },
                onGo = { target ->
                    showToolbarPageJump = false
                    goToPage(target)
                    controlsVisible = false
                },
                onGoAyah = { surah, ayah ->
                    showToolbarPageJump = false
                    goToAyah(surah, ayah)
                },
                onGoAyahPage = { s, a ->
                    showToolbarPageJump = false
                    openIndexedPage(s, a)
                },
                onGoAyahInTafsir = { s, a ->
                    showToolbarPageJump = false
                    openIndexedAyah(s, a)
                }
            )
        }
    }
}
