package raf.console.quran7hours.ui
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.session.MediaController
import raf.console.quran7hours.data.MushafStore
import raf.console.quran7hours.data.QuranCatalog
import raf.console.quran7hours.data.TafsirQuranScript
import raf.console.quran7hours.data.TafsirStore
import raf.console.quran7hours.data.WordByWordStore
import raf.console.quran7hours.data.UserPreferences
import raf.console.quran7hours.data.LearningDatabase
import androidx.compose.foundation.text.selection.SelectionContainer
import raf.console.quran7hours.data.AqidahVerseNotes
import raf.console.quran7hours.data.Q7HAqidahDictionaryNotes
import raf.console.quran7hours.data.QuranV4PageCatalog
import raf.console.quran7hours.data.TimingCatalog
import raf.console.quran7hours.media.AyahEndMode
import raf.console.quran7hours.media.Reciter
import raf.console.quran7hours.media.PrefacePart
import raf.console.quran7hours.media.Q7HRangeState
import kotlin.math.roundToLong
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
private fun timeLabel(ms: Long): String {
    val seconds = ms.coerceAtLeast(0L) / 1000L
    return if (seconds >= 3600L) "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%02d:%02d".format(seconds / 60, seconds % 60)
}

private fun seekLabel(seconds: Int): String = when {
    seconds % 3600 == 0 -> "${seconds / 3600}ч"
    seconds % 60 == 0 -> "${seconds / 60}м"
    else -> "${seconds}с"
}
/** Hadr-only chapter navigation with a single fixed-speed MP3 mini player. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioPanel(
    bottomNavEnabled: Boolean,
    rangeRequest: Int,
    onRangeRequestConsumed: () -> Unit,
    category: QuranCatalog.Segment,
    onCategory: (QuranCatalog.Segment) -> Unit,
    prefs: UserPreferences,
    playback: PlaybackSnapshot,
    controller: MediaController?,
    timings: TimingCatalog,
    activeSurah: Int?,
    currentPage: Int,
    onPlay: () -> Unit,
    onJump: (QuranCatalog.Segment, Int) -> Unit,
    onRangePlay: (QuranCatalog.Segment, Int, Int, String) -> Unit
) {
    // Q7H_AUDIO_SCROLL_20261112: always open each category at its current mark.
    // Player snapshots arrive every ~450ms, but this effect only acts when the
    // ACTIVE NUMBER changes, not on every position update.
    val marks = remember(category, timings) { timings.marks(category) }
    val timedActive = if (playback.mediaId == "hadr") timings.at(category, playback.positionMs) else null
    val context = androidx.compose.ui.platform.LocalContext.current
    val v4Navigation by produceState<QuranV4PageCatalog?>(null, context.applicationContext) {
        value = raf.console.quran7hours.data.Q7HNavigationCatalogCache.v4(context.applicationContext)
    }
    val active = timedActive ?: v4Navigation?.segmentForPage(category, currentPage) ?: 1
    val initialIndex = marks.indexOfFirst { it.number == active }.coerceAtLeast(0)
    val listState = remember(category) { LazyListState(initialIndex, 0) }
    LaunchedEffect(category, active) {
        val targetIndex = marks.indexOfFirst { it.number == active }
        if (targetIndex >= 0 && (listState.firstVisibleItemIndex != targetIndex ||
                listState.firstVisibleItemScrollOffset != 0)) {
            listState.scrollToItem(targetIndex)
        }
    }
    var showHadrRange by remember { mutableStateOf(false) }
    LaunchedEffect(rangeRequest) {
        if (rangeRequest > 0) { showHadrRange = true; onRangeRequestConsumed() }
    }
    if (showHadrRange) {
        Q7HHadrRangeDialog(category.title, marks.size, active,
            onDismiss={showHadrRange=false},
            onStart={from,to,mode ->
                showHadrRange=false
                onRangePlay(category,from,to,mode)
            })
    }
    Column(modifier = Modifier.fillMaxSize()) {
        Row(verticalAlignment=Alignment.CenterVertically,modifier=Modifier.fillMaxWidth()) {
            Text("Коран за 7 часов",style=MaterialTheme.typography.titleLarge,
                modifier=Modifier.weight(1f).padding(start=16.dp,top=10.dp,bottom=8.dp))
            if (!bottomNavEnabled) TextButton(onClick={showHadrRange=true}) {
                Icon(Icons.Default.Tune,contentDescription=null)
                Spacer(Modifier.width(4.dp))
                Text("Отрезок")
            }
        }
        if (!bottomNavEnabled) SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
            QuranCatalog.Segment.entries.forEachIndexed { index, value ->
                SegmentedButton(
                    selected = category == value,
                    onClick = { onCategory(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, 5),
                    modifier = Modifier.weight(1f), icon = {}
                ) { Text(value.title, fontSize = 10.sp, maxLines = 1, softWrap = false) }
            }
        }
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp),
            contentPadding = PaddingValues(bottom = 12.dp)
        ) {
            items(items = marks, key = { "${category.name}:${it.number}" }) { mark ->
                val number = mark.number
                val time = mark.positionMs
                val selected = active == number
                Surface(
                    onClick = { if (time != null) onJump(category, number) },
                    enabled = time != null,
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(number.toString(), modifier = Modifier.width(48.dp),
                            fontSize = 14.sp,
                            maxLines = 1, softWrap = false, textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal)
                        Text(QuranCatalog.label(category, number), modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium)
                        if (time != null) {
                            Text(timeLabel(time), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary)
                        } else {
                            Text("—", style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        var endMode by remember(category, number) {
                            mutableStateOf(prefs.hadrMode(category.name, number))
                        }
                        // NEXT -> unlimited repeat -> N repeats -> STOP.
                        val canRepeatThisMark = time != null &&
                            (marks.getOrNull(number)?.positionMs != null || number == marks.lastOrNull()?.number)
                        IconButton(onClick = {
                            Q7HRangeState.clearHadr(context)
                            endMode = when (endMode) {
                                "NEXT" -> "REPEAT"
                                "REPEAT" -> "REPEAT_N"
                                "REPEAT_N" -> "STOP"
                                else -> "NEXT"
                            }
                            prefs.saveHadrMode(category.name, number, endMode)
                            prefs.setHadrActiveSegment(category.name, number)
                        }, enabled = canRepeatThisMark) {
                            val tint = if (!canRepeatThisMark) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.primary
                            if (endMode == "REPEAT_N") {
                                Text("N", fontWeight = FontWeight.Black, color = tint,
                                    fontSize = 19.sp)
                            } else {
                                Icon(when (endMode) {
                                    "REPEAT" -> Icons.Default.RepeatOne
                                    "STOP" -> Icons.Default.StopCircle
                                    else -> Icons.Default.PlaylistPlay
                                }, when (endMode) {
                                    "REPEAT" -> "Повторять выбранный раздел без ограничений"
                                    "STOP" -> "Остановиться после раздела"
                                    else -> "Продолжать по порядку"
                                }, tint = tint)
                            }
                        }
                        if (selected && timedActive == number) Icon(Icons.Default.GraphicEq,
                            "Текущий раздел", modifier = Modifier.size(17.dp),
                            tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        HadrMiniPlayer(playback, controller, timings, activeSurah, currentPage, onPlay, prefs)
    }
}
@Composable
private fun HadrMiniPlayer(
    playback: PlaybackSnapshot,
    controller: MediaController?,
    timings: TimingCatalog,
    activeSurah: Int?,
    currentPage: Int,
    onPlay: () -> Unit,
    prefs: UserPreferences
) {
    val seekSeconds = prefs.hadrSeekIntervalSeconds
    var dragging by remember(playback.mediaId) { mutableStateOf(false) }
    var proposed by remember(playback.mediaId) { mutableFloatStateOf(0f) }
    val duration = playback.durationMs
    val ready = playback.mediaId == "hadr" && duration > 0L && playback.seekable && playback.error == null
    val fraction = if (duration > 0L) (playback.positionMs.toDouble() / duration)
        .toFloat().coerceIn(0f, 1f) else 0f
    val listening = playback.mediaId == "hadr"
    fun current(segment: QuranCatalog.Segment): Int? =
        if (listening) timings.at(segment, playback.positionMs) else null
    val surah = current(QuranCatalog.Segment.SURAH) ?: activeSurah
    val page = current(QuranCatalog.Segment.PAGE) ?: currentPage
    val juz = current(QuranCatalog.Segment.JUZ)
    val hizb = current(QuranCatalog.Segment.HIZB)
    val manzil = current(QuranCatalog.Segment.MANZIL)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
        if (playback.error != null) {
            Text(playback.error, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error, maxLines = 3)
        }
        Text(
            "Сура ${surah ?: "—"} · Страница $page · Джуз ${juz ?: "—"} · Хизб ${hizb ?: "—"} · Манзиль ${manzil ?: "—"}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2
        )
        val mainSliderContext = androidx.compose.ui.platform.LocalContext.current
        val directionPrefs = remember(mainSliderContext.applicationContext) {
            Q7HSliderDirections.get(mainSliderContext.applicationContext)
        }
        val mainRtl = directionPrefs.rtl(Q7HSliderKeys.HADR_MAIN)
        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides
            if (mainRtl) androidx.compose.ui.unit.LayoutDirection.Rtl else androidx.compose.ui.unit.LayoutDirection.Ltr) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(timeLabel(if (dragging) raf.console.quran7hours.media.HadrSeekPolicy.fromFraction(proposed, duration)
                else playback.positionMs), style = MaterialTheme.typography.labelSmall)
            Slider(
                value = if (dragging) proposed else fraction,
                onValueChange = { proposed = it; dragging = true },
                onValueChangeFinished = {
                    if (ready) controller?.seekTo(
                        raf.console.quran7hours.media.HadrSeekPolicy.fromFraction(proposed, duration)
                    )
                    dragging = false
                },
                enabled = ready,
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp)
            )
            Text(timeLabel(duration), style = MaterialTheme.typography.labelSmall)
        }
        }
        Q7HHadrSecondaryRangeSlider(playback, controller, timings)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { if (ready) controller?.seekTo(0L) }, enabled = ready) {
                Icon(Icons.Default.FirstPage, "В начало записи")
            }
            IconButton(onClick = {
                if (ready) controller?.seekTo(
                    raf.console.quran7hours.media.HadrSeekPolicy.step(playback.positionMs, -seekSeconds * 1000L, duration))
            }, enabled = ready) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (seekSeconds == 5) Icons.Default.Replay5
                        else if (seekSeconds == 10) Icons.Default.Replay10
                        else Icons.Default.FastRewind, "Назад на $seekSeconds секунд")
                    if (seekSeconds !in setOf(5, 10)) Text(seekLabel(seekSeconds), fontSize = 9.sp)
                }
            }
            FilledIconButton(onClick = onPlay, enabled = controller != null) {
                Icon(if (playback.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (playback.playing) "Пауза" else "Воспроизвести")
            }
            IconButton(onClick = {
                if (ready) controller?.seekTo(
                    raf.console.quran7hours.media.HadrSeekPolicy.step(playback.positionMs, seekSeconds * 1000L, duration))
            }, enabled = ready) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (seekSeconds == 5) Icons.Default.Forward5
                        else if (seekSeconds == 10) Icons.Default.Forward10
                        else Icons.Default.FastForward, "Вперёд на $seekSeconds секунд")
                    if (seekSeconds !in setOf(5, 10)) Text(seekLabel(seekSeconds), fontSize = 9.sp)
                }
            }
            IconButton(onClick = { if (ready) controller?.seekTo(
                raf.console.quran7hours.media.HadrSeekPolicy.clampMs(duration, duration))
            }, enabled = ready) { Icon(Icons.Default.LastPage, "К концу записи") }
        }
        if (playback.error != null) {
            Text("Ошибка чтения MP3: ${playback.error}", color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.labelSmall)
            TextButton(onClick = onPlay) { Text("Повторить попытку") }
        }
    }
}
/** Azan.ru tafsir keeps the same rich text design, with independent inline Ayah audio. */
@Composable
internal fun TafsirPanel(
    bottomNavEnabled: Boolean,
    rangeRequest: Int,
    onRangeRequestConsumed: () -> Unit,
    prefs: UserPreferences,
    page: Int,
    store: TafsirStore,
    quranScript: TafsirQuranScript,
    tajweed: Boolean,
    wordStore: WordByWordStore,
    playback: PlaybackSnapshot,
    controller: MediaController?,
    reciters: List<Reciter>,
    reciterError: String,
    selectedReciter: String,
    onReciter: (String) -> Unit,
    endMode: AyahEndMode,
    onEndMode: (AyahEndMode) -> Unit,
    onPlayVerse: (Int, Int) -> Unit,
    onPlayJumpVerse: (Int, Int) -> Unit = onPlayVerse,
    onNoteAyah: (Int, Int) -> Unit,
    onQuoteAyah: (Int, Int, String) -> Unit,
    database: LearningDatabase,
    jumpToAyah: Q7HAyahJump?,
    onNavigate: () -> Unit,
    onPanelClose: () -> Unit,
    onPanelSection: (SheetSection) -> Unit,
    onPlayRange: (Int, Int, Int, Int, AyahEndMode) -> Unit,
    onPlayPreface: (PrefacePart) -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var miniPlayerVisible by rememberSaveable { mutableStateOf(true) }
    fun playVerseAndShow(surah: Int, ayah: Int) {
        miniPlayerVisible=true; onPlayVerse(surah, ayah)
    }
    // The diary and Tafsir share ONE prepared QPC page (verses, introductions,
    // page typefaces). No Unicode text is displayed while QPC is still loading.
    val prepared by produceState<QpcPreparedPage?>(null, page, store) {
        value = QpcPreparedPages.page(context.applicationContext, store, page)
    }
    val verses = prepared?.verses
    val introductions = prepared?.introductions.orEmpty()
    // No expensive per-word parsing on the main/UI thread. The reader caches per-surah JSON.
    val dictionaries by produceState<Map<Pair<Int, Int>, List<WordByWordStore.Word>>>(
        emptyMap(), page, verses
    ) {
        value = verses?.let { wordStore.forPage(page, it) }.orEmpty()
    }
    val quranVerses by produceState<Map<Pair<Int, Int>, TafsirQuranScript.Ayah>>(
        emptyMap(), page, verses
    ) {
        value = verses?.let { quranScript.forPage(it) }.orEmpty()
    }
    // Original QPC V4/V2 glyphs from the earlier Quran7Hours app.
    // These are page-specific fonts, not Unicode text colored with SpanStyle.
    val displayPreferences = remember(context.applicationContext) {
        SharedTafsirDisplayOptions.get(context.applicationContext)
    }
    val display = displayPreferences.value
    val dictionaryOnly = display.showDictionary && !display.showArabic && !display.showTranslation
    val tafsirBodyStyle = MaterialTheme.typography.bodyMedium.copy(
        fontSize = display.tafsirSp.sp,
        lineHeight = (display.tafsirSp * 1.5f).sp
    )
    val tafsirHeadingStyle = MaterialTheme.typography.titleSmall.copy(
        fontSize = (display.tafsirSp + 2f).sp,
        lineHeight = ((display.tafsirSp + 2f) * 1.45f).sp
    )
    // The audio service can continue the 43-reciter sequence after this sheet closes.
    // Store the verified current list once; never query GitHub on each transition.
    LaunchedEffect(reciters) {
        if (reciters.isNotEmpty()) {
            prefs.saveReciterOrder(reciters.map { it.repository to it.branch })
        }
    }
    val originalQpc = remember(context.applicationContext) { OriginalQpcTafsirRepository(context.applicationContext) }
    val qpcVerses = prepared?.qpc.orEmpty()
    val v4ForRange by produceState<QuranV4PageCatalog?>(null, context.applicationContext) {
        value = raf.console.quran7hours.data.Q7HNavigationCatalogCache.v4(context.applicationContext)
    }
    val firstVerse = v4ForRange?.first(page)
    var showAyahRange by remember { mutableStateOf(false) }
    LaunchedEffect(rangeRequest) {
        if (rangeRequest > 0) { showAyahRange = true; onRangeRequestConsumed() }
    }
    if (showAyahRange) Q7HAyahRangeDialog(
        firstVerse?.surah ?: 1, firstVerse?.ayah ?: 1,
        onDismiss={showAyahRange=false},
        onStart={s,a,es,ea,mode ->
            showAyahRange=false
            miniPlayerVisible=true
            onPlayRange(s,a,es,ea,mode)
        }
    )
    Column(modifier = Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 14.dp)) {
        if (!bottomNavEnabled) Row(modifier=Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.End) {
            TextButton(onClick={showAyahRange=true}) {
                Icon(Icons.Default.Tune,contentDescription=null)
                Spacer(Modifier.width(5.dp))
                Text("Отрезок аятов")
            }
        }
        if (tajweed && !originalQpc.isPackComplete()) {
            Text(
                "Оригинальный QPC V4 не установлен. Для цветного таджвида запусти INSTALL_FROM_OLD.bat.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
        val loadedVerses = verses
        if (loadedVerses == null) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else {
        // Q7H_TAFSIR_SCROLL_20261112:
        // The last SEEN page is stored independently of its reading viewport.
        // Reopening the same page restores the exact position. If the reader
        // has turned the Mushaf or tapped tafsir arrows, open the NEW page at
        // its beginning, even when it was previously read to the end.
        // No change to MainActivity.kt is needed.
        val viewportKey = "tafsir_$page"
        val lastViewedKey = "tafsir_last_opened_page_v2"
        val previousViewedPage = remember(page) { prefs.panelViewport(lastViewedKey).first }
        val pageChanged = previousViewedPage in 1..604 && previousViewedPage != page
        val listState = remember(page) {
            val (index, offset) = if (pageChanged) 0 to 0 else prefs.panelViewport(viewportKey)
            LazyListState(index.coerceIn(0, (loadedVerses.size + introductions.size + if (page == 1) 1 else 0).coerceAtLeast(0)), offset)
        }
        LaunchedEffect(page) {
            if (pageChanged) prefs.savePanelViewport(viewportKey, 0, 0)
            prefs.savePanelViewport(lastViewedKey, page, 0)
        }
        LaunchedEffect(jumpToAyah?.revision, page, loadedVerses) {
            val jump = jumpToAyah
            if (jump != null && jump.section == SheetSection.TAFSIR) {
                var index = if (page == 1) 1 else 0
                var hit = false
                loadedVerses.forEachIndexed { number, verse ->
                    if (!hit) {
                        if ((number == 0 || loadedVerses[number-1].surah != verse.surah) &&
                            introductions.any { it.surah == verse.surah }) index++
                        if (verse.surah == jump.surah && verse.ayah == jump.ayah) hit = true
                        else index++
                    }
                }
                if (hit) {
                    listState.scrollToItem(index,0)
                    if(jump.play) {
                        miniPlayerVisible=true
                        onPlayJumpVerse(jump.surah,jump.ayah)
                    }
                    Q7HAyahJumpBus.finish(jump)
                }
            }
        }
        PersistLazyViewport(listState, prefs, viewportKey)
        LazyColumn(
            state = listState,
            // Keep reading independently scrollable above the permanent page controls.
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(top = 14.dp, bottom = 24.dp)
        ) {
            if (page == 1) {
                item(key = "istiaza-basmala", contentType = "preface") {
                    IstiazaBasmalaCard(
                        onPlay = { part -> miniPlayerVisible=true; onPlayPreface(part) },
                        playing = PrefacePart.entries.firstOrNull { part ->
                            playback.playing && playback.mediaId == "preface:${part.name}"
                        }
                    )
                }
            }
            if (loadedVerses.isEmpty()) {
                item(key = "empty-tafsir", contentType = "empty") {
                    Text("Тафсир страницы $page недоступен",
                        modifier = Modifier.padding(20.dp))
                }
            }
            loadedVerses.forEachIndexed { position, verse ->
                // Show the original zero-ayah record exactly when the new surah starts.
                // Never treat it as a numbered ayah or offer audio/dictionary for ayah 0.
                if (position == 0 || loadedVerses[position - 1].surah != verse.surah) {
                    introductions.firstOrNull { it.surah == verse.surah }?.let { intro ->
                        // Surah names separate chapters even in audio-only mode.
                        // Translation and explanation remain independently controlled
                        // inside the introduction card.
                        item(key = "surah_intro_${intro.surah}", contentType = "intro") {
                            Q7HSurahIntroductionCard(intro, store, display)
                        }
                    }
                }
                item(key = "${verse.surah}:${verse.ayah}", contentType = "ayah") {
                // Separate link coordinates and return address for EACH ayah.
                val q7hFootnotes = remember(page, verse.surah, verse.ayah) { Q7HFootnoteNavigator() }
                ElevatedCard(Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("${verse.surah}:${verse.ayah}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f))
                            // Both controls are above the Arabic text, not in AudioPanel.
                            AyahAudioControls(
                                surah = verse.surah, ayah = verse.ayah,
                                playback = playback, controller = controller,
                                reciters = reciters, reciterError = reciterError,
                                selectedReciter = selectedReciter, onReciter = onReciter,
                                prefs = prefs,
                                endMode = endMode, onEndMode = onEndMode,
                                onPlay = { playVerseAndShow(verse.surah, verse.ayah) },
                                playOnly = true
                            )
                            val verseWords = dictionaries[verse.surah to verse.ayah].orEmpty()
                            Q7HAyahActions(
                                content = Q7HVerseContent(
                                    surah = verse.surah, ayah = verse.ayah,
                                    arabic = verse.arabic, translation = verse.translation,
                                    tafsir = verse.explanation,
                                    dictionary = verseWords.joinToString("\n") { "${it.arabic} — ${it.translationRu}" },
                                    showArabic = display.showArabic,
                                    showDictionary = display.showDictionary,
                                    showTranslation = display.showTranslation,
                                    showTafsir = display.showTafsir,
                                    order = display.blockOrder
                                ),
                                onNote = onNoteAyah,
                                database = database
                            )
                        }
                        if (display.showArabic &&
                            (verse.arabic.isNotBlank() || quranVerses[verse.surah to verse.ayah] != null)) {
                            val key = verse.surah to verse.ayah
                            val original = qpcVerses[key]
                            if (original != null) {
                                // Color is embedded in the real QPC V4 font;
                                // the matching V2 font is used with Tajweed off.
                                Q7HAdjustableOriginalQpcText(original, tajweed, display.arabicSp)
                            } else {
                                // No QPC pack or incomplete/mismatched ayah:
                                // keep the user's original Unicode font, without
                                // inventing a 'classic' Tajweed palette.
                                Q7HAdjustableUnicodeArabicText(
                                    arabicFromAzan = verse.arabic,
                                    verifiedArabic = quranVerses[key]?.arabic,
                                    fontSizeSp = display.arabicSp
                                )
                            }
                        }
                        display.blockOrder.forEach { element ->
                            when (element) {
                                "dictionary" -> {
                        if (display.showDictionary) {
                            AyahWordDictionary(
                                verse.surah, verse.ayah,
                                dictionaries[verse.surah to verse.ayah].orEmpty(),
                                fontSizeSp = display.dictionarySp,
                                translationFontSizeSp = display.dictionaryTranslationSp,
                                tajweed = tajweed,
                                qpc = qpcVerses[verse.surah to verse.ayah],
                                initiallyExpanded = dictionaryOnly
                            )
                        }
                                }
                                "translation" -> {
                        if (display.showTranslation && verse.translation.isNotBlank()) {
                            HorizontalDivider()
                            Q7HFootnoteText(
                                text = verse.translation,
                                navigator = q7hFootnotes,
                                paragraphId = "translation",
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = display.translationSp.sp,
                                    lineHeight = (display.translationSp * 1.5f).sp
                                )
                            )
                        }
                                }
                                "tafsir" -> {
                        // Tafsir is only permitted together with the translation.
                        // Memorize formatted paragraphs across Media3 progress updates.
                        if (display.showTafsir && display.showTranslation) {
                            val formatted = remember(verse.explanation) { store.format(verse.explanation) }
                            formatted.forEachIndexed { paragraphIndex, paragraph ->
                                when (paragraph.type) {
                                TafsirStore.Paragraph.Type.QUOTE -> Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(12.dp)) {
                                    Q7HFootnoteText(paragraph.text, q7hFootnotes, "tafsir-$paragraphIndex",
                                        modifier = Modifier.fillMaxWidth().padding(13.dp), style = tafsirBodyStyle)
                                }
                                TafsirStore.Paragraph.Type.HEADER -> Q7HFootnoteText(
                                    paragraph.text, q7hFootnotes, "tafsir-$paragraphIndex",
                                    style = tafsirHeadingStyle, color = MaterialTheme.colorScheme.primary)
                                TafsirStore.Paragraph.Type.BULLET -> Q7HFootnoteText(
                                    paragraph.text, q7hFootnotes, "tafsir-$paragraphIndex",
                                    modifier = Modifier.padding(start = 14.dp), style = tafsirBodyStyle)
                                TafsirStore.Paragraph.Type.BODY -> Q7HFootnoteText(
                                    paragraph.text, q7hFootnotes, "tafsir-$paragraphIndex",
                                    style = tafsirBodyStyle)
                                }
                            }
                        } // only show tafsir when its accompanying translation is enabled
                                }
                            }
                        }
                        if (verse.explanation.isNotBlank()) {
                            Q7HQuoteAction(verse.surah,verse.ayah,verse.explanation,onQuoteAyah)
                        }
                    }
                }
                } // item(ayah)
            } // forEachIndexed
        }
    }
        } // padded reading area; player uses the full available width
        val tafsirPlayerTarget = q7hAyahMiniTarget(verses.orEmpty(), playback)
        if (miniPlayerVisible && tafsirPlayerTarget != null) {
            Q7HAyahMiniPlayer(
                target = tafsirPlayerTarget,
                playback = playback, controller = controller, prefs = prefs,
                reciters = reciters, reciterError = reciterError,
                selectedReciter = selectedReciter, onReciter = onReciter,
                endMode = endMode, onEndMode = onEndMode,
                onPlayVerse = ::playVerseAndShow,
                onClose = {
                    miniPlayerVisible=false
                    q7hClosePanelAyahPlayer(context, SheetSection.TAFSIR, controller, prefs)
                }
            )
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
            if (miniPlayerVisible) Q7HRangeBelowPlayer(SheetSection.TAFSIR,playback,controller)
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            if (!bottomNavEnabled) Q7HPanelFooter(page,SheetSection.TAFSIR,onPrevious,onNext,onNavigate,
                onPanelClose,onPanelSection)
        }
    }
}
/** A zero-ayah (surah introduction) from the *same* Azan.ru page JSON.
 *  It has no play button, ayah number, QPC renderer or dictionary.
 */
@Composable
private fun Q7HSurahIntroductionCard(
    intro: TafsirStore.SurahIntroduction,
    store: TafsirStore,
    display: TafsirDisplayOptions
) {
    // Ayah 0 has its OWN link space, independent of all numbered verses.
    val q7hFootnotes = remember(intro.surah) { Q7HFootnoteNavigator() }
    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // The JSON's "ar" is a Russian surah name, not Quran Arabic.
            if (intro.heading.isNotBlank()) Q7HFootnoteText(
                intro.heading, q7hFootnotes, "intro-heading",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.primary
            )
            // Only the name is immutable. Hide the translated title if the
            // user disabled translations, including in audio-only mode.
            if (display.showTranslation && intro.translation.isNotBlank()) Q7HFootnoteText(
                intro.translation, q7hFootnotes, "intro-translation",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (display.showTafsir && display.showTranslation && intro.explanation.isNotBlank()) {
                HorizontalDivider()
                val paragraphs = remember(intro.explanation) { store.format(intro.explanation) }
                val bodyStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = display.tafsirSp.sp,
                    lineHeight = (display.tafsirSp * 1.5f).sp
                )
                val headingStyle = MaterialTheme.typography.titleSmall.copy(
                    fontSize = (display.tafsirSp + 2f).sp,
                    lineHeight = ((display.tafsirSp + 2f) * 1.45f).sp
                )
                paragraphs.forEachIndexed { paragraphIndex, paragraph ->
                    when (paragraph.type) {
                        TafsirStore.Paragraph.Type.QUOTE -> Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Q7HFootnoteText(paragraph.text, q7hFootnotes, "intro-tafsir-$paragraphIndex",
                                modifier = Modifier.fillMaxWidth().padding(13.dp), style = bodyStyle)
                        }
                        TafsirStore.Paragraph.Type.HEADER -> Q7HFootnoteText(
                            paragraph.text, q7hFootnotes, "intro-tafsir-$paragraphIndex",
                            style = headingStyle, color = MaterialTheme.colorScheme.primary
                        )
                        TafsirStore.Paragraph.Type.BULLET -> Q7HFootnoteText(
                            paragraph.text, q7hFootnotes, "intro-tafsir-$paragraphIndex",
                            modifier = Modifier.padding(start = 14.dp), style = bodyStyle
                        )
                        TafsirStore.Paragraph.Type.BODY -> Q7HFootnoteText(
                            paragraph.text, q7hFootnotes, "intro-tafsir-$paragraphIndex",
                            style = bodyStyle
                        )
                    }
                }
            }
        }
    }
}

/** Word-by-word gloss, separate from the full translation and the Azan.ru tafsir. */
@Composable
internal fun AyahWordDictionary(
    surah: Int,
    ayah: Int,
    words: List<WordByWordStore.Word>,
    fontSizeSp: Float,
    initiallyExpanded: Boolean,
    translationFontSizeSp: Float = (fontSizeSp * .69f).coerceIn(13f,30f),
    tajweed: Boolean = false,
    qpc: OriginalQpcAyah? = null
) {
    var expanded by remember(surah, ayah, initiallyExpanded) { mutableStateOf(initiallyExpanded) }
    val dictionaryTranslationSp = translationFontSizeSp.coerceIn(13f,30f)
    val verifiedGlyphs = remember(qpc, words) { q7hVerifiedDictionaryGlyphs(qpc,words) }
    val note = remember(surah, ayah) { Q7HAqidahDictionaryNotes.note(surah, ayah) ?: AqidahVerseNotes.note(surah, ayah) }
    OutlinedCard(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Icon(Icons.Default.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Словарь аята", modifier = Modifier.weight(1f), textAlign = TextAlign.Start,
                        style = MaterialTheme.typography.labelMedium.copy(fontSize = 13.sp),
                        maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    Text(if (words.isNotEmpty()) russianWordCount(words.size) else "—",
                        fontSize = 12.sp, maxLines = 1)
                    Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = if (expanded) "Свернуть словарь" else "Раскрыть словарь",
                        modifier = Modifier.size(18.dp))
                }
            }
            if (expanded) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    Modifier.fillMaxWidth().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    if (words.isEmpty()) {
                        Text(
                            "Пословный перевод пока недоступен для этого аята.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = dictionaryTranslationSp.sp,
                            lineHeight = (dictionaryTranslationSp * 1.4f).sp
                        )
                    } else {
                        // Every original word, every repetition; no Arabic roots or morphology.
                        words.forEachIndexed { index, word ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                if (verifiedGlyphs != null) {
                                    // Exactly the source glyph and physical page font of the full ayah.
                                    Q7HAdjustableOriginalQpcText(
                                        OriginalQpcAyah(listOf(verifiedGlyphs[index])),
                                        tajweed, fontSizeSp,
                                        modifier = Modifier.weight(.43f)
                                    )
                                } else {
                                    Text(word.arabic, modifier = Modifier.weight(.43f),
                                        fontSize = fontSizeSp.sp,
                                        style = TextStyle(textDirection = TextDirection.Rtl))
                                }
                                Text("— ${word.translationRu}", modifier = Modifier.weight(.57f),
                                    fontSize = dictionaryTranslationSp.sp,
                                    lineHeight = (dictionaryTranslationSp * 1.45f).sp)
                            }
                        }
                    }
                    if (note != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Text("Примечание по вероубеждению",
                                    fontSize = dictionaryTranslationSp.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer)
                                Spacer(Modifier.height(5.dp))
                                Text(note, fontSize = dictionaryTranslationSp.sp,
                                    lineHeight = (dictionaryTranslationSp * 1.4f).sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer)
                            }
                        }
                    }
                }
            }
        }
    }
}
@Composable
internal fun AyahAudioControls(
    surah: Int,
    ayah: Int,
    playback: PlaybackSnapshot,
    controller: MediaController?,
    reciters: List<Reciter>,
    reciterError: String,
    selectedReciter: String,
    onReciter: (String) -> Unit,
    prefs: UserPreferences,
    endMode: AyahEndMode,
    onEndMode: (AyahEndMode) -> Unit,
    onPlay: () -> Unit,
    playOnly: Boolean = false,
    miniMode: Boolean = false,
    onPreviousVerse: (() -> Unit)? = null,
    onNextVerse: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null
) {
    val idParts = playback.mediaId.split(':')
    val isCurrent = idParts.size >= 3 && idParts[0] == "ayah" &&
        idParts[1] == surah.toString() && idParts[2] == ayah.toString()
    // In ALL_RECITERS, the actual voice changes inside PlaybackService.
    // Outside Person mode show the user's selected reciter, not the last voice
    // that happened to be playing in the previous 43-reciter series.
    val playingReciterRepository = if (endMode == AyahEndMode.ALL_RECITERS &&
        isCurrent && idParts.size == 5) idParts[3] else selectedReciter
    val currentReciter = reciters.firstOrNull { it.repository == playingReciterRepository }
    val reciterFocusManager = LocalFocusManager.current
    val reciterKeyboard = LocalSoftwareKeyboardController.current
    var reciterMenu by remember { mutableStateOf(false) }
    var personEditor by remember { mutableStateOf(false) }
    var dragging by remember(playback.mediaId, controller) { mutableStateOf(false) }
    var fraction by remember(playback.mediaId, controller) { mutableFloatStateOf(0f) }
    val duration = playback.durationMs
    val position = playback.positionMs
    val hasProgress = (isCurrent || (miniMode && playback.mediaId.startsWith("preface:"))) && duration > 0L
    val canSeek = hasProgress && playback.seekable && controller != null
    val shownFraction = if (dragging && canSeek) fraction else if (hasProgress)
        (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    // The recorder's current mediaId is NEVER the user's saved reciter preference.
    // GitHub repo aliases are recognized without depending on their position in the list.
    fun findReciter(id: String): Reciter? = reciters.firstOrNull { it.repository == id }
    val defaultShatri = reciters.firstOrNull {
        it.repository.removePrefix("q7h_").lowercase() in
            setOf("shatri", "abubakrshatri", "abubakrashshaatree")
    }
    fun preferredForPerson(): Reciter? {
        findReciter(prefs.manuallySelectedReciter)?.let { return it }
        // Migration: older builds only stored selectedReciter. The first entry
        // was picked automatically; other stored entries are treated as manual.
        val oldChosen = selectedReciter.takeIf { it.isNotBlank() &&
            it != defaultShatri?.repository && it != reciters.firstOrNull()?.repository }
        findReciter(oldChosen.orEmpty())?.let {
            prefs.manuallySelectedReciter = it.repository
            return it
        }
        return defaultShatri ?: reciters.firstOrNull()
    }
    val miniContext = LocalContext.current
    val miniDirection = remember(miniContext.applicationContext) {
        Q7HSliderDirections.get(miniContext.applicationContext)
    }
    val miniRtl = miniMode && miniDirection.rtl(Q7HSliderKeys.AYAH_MINI)
    Row(
        modifier=if(miniMode) Modifier.fillMaxWidth() else Modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (miniMode) 0.dp else 2.dp)
    ) {
        IconButton(onClick = {
            // When the service has advanced to another reciter, pausing must NOT
            // unexpectedly restart the first voice chosen in MainActivity.
            if (isCurrent && endMode == AyahEndMode.ALL_RECITERS && !playback.ended) {
                if (playback.playing) controller?.pause()
                else if (prefs.personNeedsFirstPlay) {
                    prefs.personNeedsFirstPlay = false
                    val wanted = prefs.reciterBeforeAllMode
                    if (idParts.getOrNull(3) == wanted) {
                        controller?.seekTo(0L)
                        controller?.play()
                    } else onPlay() // MainActivity uses selectedReciter, not the temporary service voice.
                } else controller?.play() // Resume the CURRENT voice in the 43-reciter series.
            } else onPlay()
        }, enabled = reciters.isNotEmpty(),
            modifier = if (miniMode) Modifier.size(40.dp) else Modifier) {
            Icon(if (isCurrent && playback.playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                if (isCurrent && playback.playing) "Пауза аята $surah:$ayah" else "Слушать аят $surah:$ayah",
                tint = MaterialTheme.colorScheme.primary)
        }
        if (playOnly) return@Row
        if (miniMode) {
            val first = if (miniRtl) onNextVerse else onPreviousVerse
            IconButton(onClick = { first?.invoke() }, enabled = first != null, modifier = Modifier.size(36.dp)) {
                Icon(if (miniRtl) Icons.Default.SkipNext else Icons.Default.SkipPrevious,
                    contentDescription = if (miniRtl) "Следующий аят" else "Предыдущий аят")
            }
        }
        if (isCurrent || miniMode) {
            val sliderContext = androidx.compose.ui.platform.LocalContext.current
            val sliderDirections = remember(sliderContext.applicationContext) {
                Q7HSliderDirections.get(sliderContext.applicationContext)
            }
            CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides
                if (sliderDirections.rtl(if (miniMode) Q7HSliderKeys.AYAH_MINI else Q7HSliderKeys.AYAH_MAIN)) androidx.compose.ui.unit.LayoutDirection.Rtl
                else androidx.compose.ui.unit.LayoutDirection.Ltr) {
                Slider(value = shownFraction, onValueChange = { fraction = it; dragging = true },
                    onValueChangeFinished = {
                        // A NEXT/PERSON transition during a drag must not seek the new recording.
                        if (dragging && canSeek && controller?.currentMediaItem?.mediaId == playback.mediaId) {
                            controller?.seekTo((fraction * duration).roundToLong().coerceIn(0L, duration))
                        }
                        dragging = false
                    }, enabled = canSeek,
                    modifier = if (miniMode) Modifier.weight(1f) else Modifier.width(86.dp))
            }
            if (miniMode) {
                val second = if (miniRtl) onPreviousVerse else onNextVerse
                IconButton(onClick = { second?.invoke() }, enabled = second != null, modifier = Modifier.size(36.dp)) {
                    Icon(if (miniRtl) Icons.Default.SkipPrevious else Icons.Default.SkipNext,
                        contentDescription = if (miniRtl) "Предыдущий аят" else "Следующий аят")
                }
            }
            val nextMode = when (endMode) {
                AyahEndMode.STOP -> AyahEndMode.REPEAT
                AyahEndMode.REPEAT -> AyahEndMode.NEXT
                AyahEndMode.NEXT -> AyahEndMode.ALL_RECITERS
                AyahEndMode.ALL_RECITERS -> AyahEndMode.REPEAT_N
                AyahEndMode.REPEAT_N -> AyahEndMode.STOP
            }
            IconButton(onClick = {
                when {
                    // Entering Person mode never changes the personal choice. Abu Bakr ash-Shatri is the default if no choice was made.
                    nextMode == AyahEndMode.ALL_RECITERS -> {
                        val preferred = preferredForPerson()
                        val selectedForPerson = raf.console.quran7hours.media.Q7HPersonQueue.enabled(
                            reciters, raf.console.quran7hours.media.Q7HPersonQueue.preferences(miniContext))
                        if (selectedForPerson.isEmpty()) {
                            personEditor = true
                        } else {
                            if (preferred != null) prefs.reciterBeforeAllMode = preferred.repository
                            val reading = q7hAyahInProgress(controller, playback)
                            prefs.personNeedsFirstPlay = !reading
                            onEndMode(nextMode)
                            // The service owns the handoff at the natural end of the ayah.
                            // No reciter callback while playing: it replaces the current item.
                            if (!reading && (idParts.getOrNull(3) != selectedForPerson.first().repository ||
                                selectedReciter != selectedForPerson.first().repository)) {
                                onReciter(selectedForPerson.first().repository)
                            }
                        }
                    }
                    // LEAVING Person mode restores user preference AND Media3 audio.
                    endMode == AyahEndMode.ALL_RECITERS -> {
                        val original = findReciter(prefs.reciterBeforeAllMode)
                            ?: preferredForPerson()
                        val reading = q7hAyahInProgress(controller, playback)
                        onEndMode(nextMode)
                        prefs.personNeedsFirstPlay = false
                        // During PERSON -> N the service restores the voice only at the natural end.
                        if (original != null && !reading) onReciter(original.repository)
                        prefs.reciterBeforeAllMode = ""
                    }
                    else -> onEndMode(nextMode)
                }
            }, modifier = Modifier.size(40.dp)) {
                if (endMode == AyahEndMode.REPEAT_N) {
                    // N is intentionally typographic, distinct from repeat-one.
                    Text("N", fontSize = 20.sp, fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary)
                } else {
                    Icon(when (endMode) {
                        AyahEndMode.STOP -> Icons.Default.StopCircle
                        AyahEndMode.REPEAT -> Icons.Default.RepeatOne
                        AyahEndMode.NEXT -> Icons.Default.PlaylistPlay
                        AyahEndMode.ALL_RECITERS -> Icons.Default.Person // Person WITHOUT the circle.
                        AyahEndMode.REPEAT_N -> Icons.Default.RepeatOne
                    }, endMode.title, tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        // PERSON pencil and reciter avatar MUST be siblings in this Row.
        // Previously both buttons occupied the same Box and visually overlapped.
        if (endMode == AyahEndMode.ALL_RECITERS) {
            IconButton(onClick = { personEditor = true }, modifier=Modifier.size(40.dp)) {
                Icon(Icons.Default.Edit, "Выбрать чтецов и порядок PERSON",
                    modifier=Modifier.size(22.dp), tint=MaterialTheme.colorScheme.primary)
            }
        }
        Box {
            IconButton(onClick = { reciterMenu = true }, modifier=Modifier.size(40.dp)) {
                Icon(
                    Icons.Default.AccountCircle,
                    "Профиль чтеца: ${currentReciter?.title ?: "не выбран"}",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            Q7HFastReciterPicker(
                expanded = reciterMenu,
                reciters = reciters,
                error = reciterError,
                selectedRepository = selectedReciter,
                personMode = endMode == AyahEndMode.ALL_RECITERS,
                onDismiss = {
                    reciterMenu = false
                    reciterFocusManager.clearFocus()
                    reciterKeyboard?.hide()
                },
                onPersonEditor = {
                    reciterMenu = false
                    personEditor = true
                    reciterFocusManager.clearFocus()
                    reciterKeyboard?.hide()
                },
                onSelect = { reciter ->
                    reciterMenu = false
                    reciterFocusManager.clearFocus()
                    reciterKeyboard?.hide()
                    prefs.manuallySelectedReciter = reciter.repository
                    if (endMode == AyahEndMode.ALL_RECITERS) {
                        prefs.reciterBeforeAllMode = reciter.repository
                        prefs.personNeedsFirstPlay = false
                    }
                    onReciter(reciter.repository)
                }
            )
        }
        if (onClose != null) {
            IconButton(onClick=onClose, modifier=Modifier.size(36.dp)) {
                Icon(Icons.Default.Close, "Закрыть плеер и остановить аудио", modifier=Modifier.size(20.dp))
            }
        }
    }
    if (personEditor) Q7HPersonReciterEditor(reciters) { personEditor = false }
}
/** Positions of all editable fields, measured in window coordinates. */
private class Q7HSettingsFocusTracker {
    var focusedId by mutableStateOf<String?>(null)
    val rects = mutableStateMapOf<String, Rect>()

    fun fieldModifier(id: String): Modifier = Modifier
        .onFocusChanged { state ->
            if (state.isFocused) focusedId = id
            else if (focusedId == id) focusedId = null
        }
        .onGloballyPositioned { coordinates -> rects[id] = coordinates.boundsInWindow() }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsPanel(
    prefs: UserPreferences,
    mode: String, setMode: (String) -> Unit,
    palette: Int, setPalette: (Int) -> Unit,
    contrast: String, setContrast: (String) -> Unit,
    tajweed: Boolean, setTajweed: (Boolean) -> Unit,
    autoFlip: Boolean, setAutoFlip: (Boolean) -> Unit,
    keepAwake: Boolean, setKeepAwake: (Boolean) -> Unit,
    separateHafiz: Boolean, setSeparateHafiz: (Boolean) -> Unit,
    reciters: List<Reciter>,
    mushaf: MushafStore,
    initialCategory: String? = null
) {
    val scroll = rememberScrollState(initial = prefs.panelViewport("settings").second)
    PersistSettingsViewport(scroll, prefs)
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val textFocus = remember { Q7HSettingsFocusTracker() }
    val blankTapSource = remember { MutableInteractionSource() }
    var settingsCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Listening at the Initial pass does NOT consume taps or disrupt sliders/buttons.
    // Check the active field's actual bounds to allow caret placement INSIDE it.
    val clearOnOutsideTap = Modifier.onGloballyPositioned { settingsCoordinates = it }
        .pointerInput(textFocus, focusManager) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false,
                    pass = PointerEventPass.Initial)
                val active = textFocus.focusedId
                val rect = active?.let { textFocus.rects[it] }
                val tap = settingsCoordinates?.localToWindow(down.position)
                if (rect != null && tap != null && !rect.contains(tap)) {
                    focusManager.clearFocus()
                    keyboard?.hide()
                }
            }
        }
    var settingsCategory by rememberSaveable { mutableStateOf(initialCategory) }
    LaunchedEffect(initialCategory) { if(initialCategory!=null) settingsCategory=initialCategory }
    BackHandler(settingsCategory != null) { settingsCategory = null }
    LaunchedEffect(settingsCategory) { scroll.scrollTo(0) }
    Column(Modifier.fillMaxSize().then(clearOnOutsideTap)
        .clickable(interactionSource=blankTapSource, indication=null) {
            focusManager.clearFocus(); keyboard?.hide()
        }.verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(13.dp)) {
        if (settingsCategory == null) {
            Text("Настройки", style = MaterialTheme.typography.headlineSmall)
            Text("Выберите раздел. Регуляторы открываются отдельно, чтобы их нельзя было случайно задеть при прокрутке.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Surface(onClick={ settingsCategory="legend" },
                shape=RoundedCornerShape(15.dp),tonalElevation=2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=13.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text("Таджвид",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    Icon(Icons.Default.ChevronRight,"Открыть раздел")
                }
            }
            Surface(onClick={ settingsCategory="ink" },
                shape=RoundedCornerShape(15.dp),tonalElevation=2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=13.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text("Графические заметки",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    Icon(Icons.Default.ChevronRight,"Открыть раздел")
                }
            }
            Surface(onClick={ settingsCategory="appearance" },
                shape=RoundedCornerShape(15.dp),tonalElevation=2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=13.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text("Оформление и Мусхаф",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    Icon(Icons.Default.ChevronRight,"Открыть раздел")
                }
            }
            Surface(onClick={ settingsCategory="audio" },
                shape=RoundedCornerShape(15.dp),tonalElevation=2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=13.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text("Аудиоплееры",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    Icon(Icons.Default.ChevronRight,"Открыть раздел")
                }
            }
            Surface(onClick={ settingsCategory="text" },
                shape=RoundedCornerShape(15.dp),tonalElevation=2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=13.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text("Тафсир и Дневник хафиза",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    Icon(Icons.Default.ChevronRight,"Открыть раздел")
                }
            }
            Surface(onClick={ settingsCategory="panels" },
                shape=RoundedCornerShape(15.dp),tonalElevation=2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=13.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text("Панели и навигация",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    Icon(Icons.Default.ChevronRight,"Открыть раздел")
                }
            }
            Surface(onClick={ settingsCategory="actions" },
                shape=RoundedCornerShape(15.dp),tonalElevation=2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=13.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text("Быстрые действия",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    Icon(Icons.Default.ChevronRight,"Открыть раздел")
                }
            }
            Surface(onClick={ settingsCategory="backup" },
                shape=RoundedCornerShape(15.dp),tonalElevation=2.dp) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=13.dp),
                    verticalAlignment=Alignment.CenterVertically) {
                    Text("Резервные копии",modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
                    Icon(Icons.Default.ChevronRight,"Открыть раздел")
                }
            }
        } else {
            Row(verticalAlignment=Alignment.CenterVertically) {
                IconButton(onClick={ settingsCategory=null }) {
                    Icon(Icons.Default.ArrowBack,"Назад к разделам")
                }
                Text(when(settingsCategory) {
                    "legend" -> "Таджвид"
                    "ink" -> "Графические заметки"
                    "appearance" -> "Оформление и Мусхаф"
                    "audio" -> "Аудиоплееры"
                    "text" -> "Тафсир и Дневник хафиза"
                    "panels" -> "Панели и навигация"
                    "actions" -> "Быстрые действия"
                    "backup" -> "Резервные копии"
                    else -> "Настройки"
                },style=MaterialTheme.typography.titleLarge)
            }
            HorizontalDivider()
            when(settingsCategory) {
                "legend" -> {
                    Q7HTajweedSectionSettings()
                }
                "ink" -> {
        Q7HInkSettingsSection(prefs)
        HorizontalDivider()

                }
                "appearance" -> {
        Text("Оформление и чтение", style = MaterialTheme.typography.headlineSmall)
        Text("Тема", style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("system" to "Системная", "light" to "Светлая", "dark" to "Тёмная")
                .forEachIndexed { index, (key, title) ->
                    SegmentedButton(selected = mode == key, onClick = { setMode(key) },
                        shape = SegmentedButtonDefaults.itemShape(index, 3)) { Text(title, fontSize = 12.sp) }
                }
        }
        Text("Контраст", style = MaterialTheme.typography.titleMedium)
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            listOf("normal" to "Обычный", "medium" to "Средний", "high" to "Высокий")
                .forEachIndexed { index, (key, title) ->
                    SegmentedButton(selected = contrast == key, onClick = { setContrast(key) },
                        shape = SegmentedButtonDefaults.itemShape(index, 3)) { Text(title, fontSize = 12.sp) }
                }
        }
        Text("Акцентный цвет", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AccentPalettes.all.forEachIndexed { index, color ->
                Surface(onClick = { setPalette(index) }, modifier = Modifier.size(39.dp)
                    .then(if (palette == index) Modifier.border(2.dp,
                        MaterialTheme.colorScheme.onSurface, RoundedCornerShape(50)) else Modifier),
                    color = color, shape = RoundedCornerShape(50),
                    border = if (palette == index) BorderStroke(2.dp, MaterialTheme.colorScheme.surface) else null) {
                    if (palette == index) Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Check, "Выбранный акцент", tint = Color.White)
                    }
                }
            }
        }
        HorizontalDivider()
        SettingsSwitch("Таджвид", tajweed, setTajweed)
        SettingsSwitch("Автоматическое перелистывание по проверенным таймингам", autoFlip, setAutoFlip)
        SettingsSwitch("Не выключать экран", keepAwake, setKeepAwake)
                }
                "audio" -> {
        Text("Аудиоплееры аятов",style=MaterialTheme.typography.titleMedium)
        SettingsSwitch("Отдельный плеер для Дневника хафиза",separateHafiz,setSeparateHafiz)
        Text(if(separateHafiz) "Тафсир и Дневник хафиза сохраняют своё воспроизведение отдельно."
             else "Тафсир и Дневник хафиза используют общий плеер.",
             style=MaterialTheme.typography.bodySmall)
        HorizontalDivider()
        Text("Шаг перемотки аудио", style = MaterialTheme.typography.titleMedium)
        var intervalSeconds by remember { mutableIntStateOf(prefs.hadrSeekIntervalSeconds) }
        var customSeconds by remember { mutableStateOf(intervalSeconds.toString()) }
        var intervalUnit by remember { mutableStateOf("с") }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(5 to "5 секунд", 10 to "10 секунд").forEach { (seconds, label) ->
                FilterChip(selected = intervalSeconds == seconds, onClick = {
                    intervalSeconds = seconds
                    prefs.hadrSeekIntervalSeconds = seconds
                }, label = { Text(label) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(value = customSeconds,
                onValueChange = { customSeconds = it.filter(Char::isDigit).take(5) },
                label = { Text("Свой шаг") }, singleLine = true,
                modifier = Modifier.weight(1f).then(textFocus.fieldModifier("seek_step")),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = {
                    focusManager.clearFocus(); keyboard?.hide()
                }))
            var unitMenu by remember { mutableStateOf(false) }
            Box {
                TextButton(onClick = { unitMenu = true }) { Text(when (intervalUnit) {
                    "ч" -> "Часы"; "м" -> "Минуты"; else -> "Секунды"
                }) }
                DropdownMenu(expanded = unitMenu, onDismissRequest = { unitMenu = false }) {
                    listOf("с" to "Секунды", "м" to "Минуты", "ч" to "Часы").forEach { (u, name) ->
                        DropdownMenuItem(text = { Text(name) }, onClick = {
                            intervalUnit = u; unitMenu = false
                        })
                    }
                }
            }
            val factor = when (intervalUnit) { "ч" -> 3600; "м" -> 60; else -> 1 }
            val newSeconds = (customSeconds.toLongOrNull() ?: 0L) * factor
            TextButton(onClick = {
                intervalSeconds = newSeconds.toInt()
                prefs.hadrSeekIntervalSeconds = intervalSeconds
            }, enabled = newSeconds in 1L..86400L) { Text("OK") }
        }
        // Separate stored limits. They do not reset text/tajweed preferences.
        HorizontalDivider()
        Q7HPersonSettingsButton(reciters)
        HorizontalDivider()
        Text("Повторения при прослушивании", style = MaterialTheme.typography.titleMedium)
        Q7HRepeatCountSetting(
            title = "PERSON: повторов одного аята каждым выбранным чтецом",
            value = prefs.allRecitersRepeatCount,
            default = 1,
            onSave = { prefs.allRecitersRepeatCount = it },
            focusTracker = textFocus, fieldId = "reciters_n",
            onDoneEditing = { focusManager.clearFocus(); keyboard?.hide() }
        )
        Q7HRepeatCountSetting(
            title = "Тафсир: режим N (число чтений аята)",
            value = prefs.ayahRepeatN,
            default = 3,
            onSave = { prefs.ayahRepeatN = it },
            focusTracker = textFocus, fieldId = "ayah_n",
            onDoneEditing = { focusManager.clearFocus(); keyboard?.hide() }
        )
        Q7HRepeatCountSetting(
            title = "Коран за 7 часов: режим N (сура, страница, джуз, хизб, манзиль)",
            value = prefs.hadrRepeatN,
            default = 3,
            onSave = { prefs.hadrRepeatN = it },
            focusTracker = textFocus, fieldId = "hadr_n",
            onDoneEditing = { focusManager.clearFocus(); keyboard?.hide() }
        )
        Text("Число от 1 до 1000 — общее количество воспроизведений, включая первое. " +
            "После N чтений выбранный аят или раздел останавливается. " +
            "Для разделов быстрого чтения нужны тайминги начала и конца; " +
            "для ещё не размеченных разделов повтор недоступен.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        // Tafsir display settings remain immediately below audio settings.
        HorizontalDivider()

                }
                "text" -> {
        val context = androidx.compose.ui.platform.LocalContext.current
        val tafsirDisplay = remember(context.applicationContext) {
            SharedTafsirDisplayOptions.get(context.applicationContext)
        }
        val hafizDisplay = remember(context.applicationContext) {
            SharedHafizDisplayOptions.get(context.applicationContext)
        }
        Q7HReadingSettingsSection(tafsirDisplay, hafizDisplay)
        HorizontalDivider()
        Q7HSliderRtlSettingsSection()
        HorizontalDivider()

                }
                "panels" -> {
        Q7HSheetVisibilitySettings()
        HorizontalDivider()
        Q7HAdditionalReaderSettings()
        HorizontalDivider()
        Q7HJumpNavigationSettings(prefs)
        HorizontalDivider()

                }
                "actions" -> {
        Q7HReaderGestureSettings(prefs)
        HorizontalDivider()
        Q7HQuickActionSettings()

                }
                "backup" -> {
        Q7HBackupSettings()

                }
            }
        }
        Spacer(Modifier.height(20.dp))
    }
}
/**
 * Read-only legend of the EIGHT official QPC/QCF V4 colour groups.
 * This UI does not modify the font palette, tajweed detection, or user settings.
 * Colours are taken from the QFC4 tajweed palette reference.
 */
private data class Q7HTajweedLegendRule(
    val color: Color,
    val title: String
)

private val q7hTajweedLegendRules = listOf(
    Q7HTajweedLegendRule(Color(0xFF999999), "Не произносится"),
    Q7HTajweedLegendRule(Color(0xFFDED537), "Мадд — удлинение (2 хараката)"),
    Q7HTajweedLegendRule(Color(0xFFFE7D03), "Мадд жаиз — допустимое удлинение (2, 4 или 6 харакатов)"),
    Q7HTajweedLegendRule(Color(0xFFFF4D8E), "Мадд важиб — обязательное удлинение (4–5 харакатов)"),
    Q7HTajweedLegendRule(Color(0xFFE30000), "Мадд лазим — обязательное удлинение (6 харакатов)"),
    Q7HTajweedLegendRule(Color(0xFF26B55D), "Гунна и ихфа — носовое звучание (удлинение на 2 хараката)"),
    Q7HTajweedLegendRule(Color(0xFF00DEFF), "Калькаля — отрывистый отзвук"),
    Q7HTajweedLegendRule(Color(0xFF3C84D5), "Тафхим — твёрдое произношение"),
)

@Composable
internal fun Q7HTajweedColorLegend() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Таджвид", style = MaterialTheme.typography.headlineSmall)
        Text("Цвета таджвида · QPC V4", style = MaterialTheme.typography.titleMedium)
        Text(
            "Памятка по цветам оригинального таджвида. Эти цвета встроены в шрифт " +
                "и не меняются в настройках приложения.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ElevatedCard(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(13.dp)
            ) {
                q7hTajweedLegendRules.forEach { rule ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(22.dp),
                            color = rule.color,
                            shape = RoundedCornerShape(50),
                            border = BorderStroke(
                                1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                            )
                        ) {}
                        Text(
                            rule.title,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
        Text(
            "Харакат — мера длительности звука. Памятка отображает закреплённые обозначения правил; " +
                "оригинальный QPC V4 использует встроенную палитру для каждой темы.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Q7HTajweedReference()
    }
}

/** Numeric editor; commits only validated 1..1000 values. */
@Composable
private fun Q7HRepeatCountSetting(
    title: String, value: Int, default: Int, onSave: (Int) -> Unit,
    focusTracker: Q7HSettingsFocusTracker, fieldId: String,
    onDoneEditing: () -> Unit
) {
    var saved by remember { mutableIntStateOf(value.coerceIn(1, 1000)) }
    var input by remember { mutableStateOf(saved.toString()) }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it.filter(Char::isDigit).take(4) },
                singleLine = true,
                label = { Text("1–1000") },
                isError = (input.toIntOrNull() ?: 0) !in 1..1000,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onDoneEditing() }),
                modifier = Modifier.weight(1f).then(focusTracker.fieldModifier(fieldId))
            )
            val candidate = input.toIntOrNull()
            TextButton(onClick = {
                val n = candidate ?: return@TextButton
                onSave(n)
                saved = n
            }, enabled = candidate != null && candidate in 1..1000 && candidate != saved) {
                Text("OK")
            }
            IconButton(onClick = {
                saved = default
                input = default.toString()
                onSave(default)
            }) { Icon(Icons.Default.Refresh, "Сбросить значение до $default") }
        }
    }
}

@Composable
private fun SettingsSwitch(label: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(checked = enabled, onCheckedChange = onChange)
    }
}
/** Persist a reader viewport. Audio uses its own active-item positioning. */
@Composable
private fun PersistLazyViewport(state: LazyListState, prefs: UserPreferences, key: String) {
    LaunchedEffect(state, key) {
        snapshotFlow { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }
            .distinctUntilChanged()
            .collectLatest { (index, offset) ->
                delay(180) // avoid writing SharedPreferences on every drag frame
                prefs.savePanelViewport(key, index, offset)
            }
    }
    DisposableEffect(state, key) {
        onDispose {
            prefs.savePanelViewport(key, state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
        }
    }
}
@Composable
private fun PersistSettingsViewport(state: androidx.compose.foundation.ScrollState, prefs: UserPreferences) {
    LaunchedEffect(state) {
        snapshotFlow { state.value }
            .distinctUntilChanged()
            .collectLatest { offset ->
                delay(180)
                prefs.savePanelViewport("settings", 0, offset)
            }
    }
    DisposableEffect(state) {
        onDispose { prefs.savePanelViewport("settings", 0, state.value) }
    }
}
/** Russian 1 слово, 2 слова, 5 слов, 11 слов, 21 слово, 22 слова. */
internal fun russianWordCount(count: Int): String {
    val lastTwo = count % 100
    val suffix = when {
        lastTwo in 11..14 -> "слов"
        count % 10 == 1 -> "слово"
        count % 10 in 2..4 -> "слова"
        else -> "слов"
    }
    return "$count $suffix"
}
