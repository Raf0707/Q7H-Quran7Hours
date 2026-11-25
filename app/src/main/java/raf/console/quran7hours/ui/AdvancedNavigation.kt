package raf.console.quran7hours.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import android.content.Context
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import raf.console.quran7hours.data.Q7HSurahTitles
import kotlin.math.roundToInt
import raf.console.quran7hours.data.CatalogDetails
import raf.console.quran7hours.data.QuranCatalog
import raf.console.quran7hours.data.QuranNavigationIndex
import raf.console.quran7hours.data.QuranNavigationPageSource
import raf.console.quran7hours.data.UserPreferences

private typealias Ref = QuranNavigationIndex.Ref

private enum class NavKind { MANZIL, JUZ, HIZB, HALF, SURAH, PAGE }
private data class NavNode(
    val kind: NavKind,
    val number: Int,
    val from: Int,
    val until: Int,
    val caption: String = ""
) {
    val key: String get() = "${kind.name}:$number:$from:$until:$caption"
}

/** Unique per tree path; one physical page can belong to two adjacent surahs. */
private data class VisibleNavRow(
    val node: NavNode,
    val depth: Int,
    val uniqueKey: String,
    val details: String = "",
    val surahPageRange: String = ""
)

/** Reuse the parsed 604-page index between drawer openings; never parse it on the UI thread. */
private object NavigationSourceCache {
    suspend fun obtain(context: Context): QuranNavigationPageSource =
        raf.console.quran7hours.data.Q7HNavigationCatalogCache.source(context)
    val details = ConcurrentHashMap<String, Pair<String, String>>()
}

private fun range(start: Ref, end: Ref): Pair<Int, Int> =
    QuranNavigationIndex.absolute(start) to QuranNavigationIndex.absolute(end)

private fun segmentNodes(kind: NavKind, manzilStarts: List<Ref>): List<NavNode> = when (kind) {
    NavKind.JUZ -> (1..30).map { n ->
        val (a,b) = range(QuranNavigationIndex.startOfJuz(n), QuranNavigationIndex.endOfJuz(n))
        NavNode(kind,n,a,b)
    }
    NavKind.HIZB -> (1..60).map { n ->
        val (a,b) = range(QuranNavigationIndex.startOfHizb(n), QuranNavigationIndex.endOfHizb(n))
        NavNode(kind,n,a,b)
    }
    NavKind.HALF -> (1..120).map { n ->
        val (a,b) = range(QuranNavigationIndex.startOfHalf(n), QuranNavigationIndex.endOfHalf(n))
        NavNode(kind,n,a,b)
    }
    NavKind.SURAH -> (1..114).map { n ->
        val (a,b) = range(Ref(n,1),Ref(n,QuranCatalog.ayahCounts[n-1]))
        NavNode(kind,n,a,b)
    }
    NavKind.MANZIL -> manzilStarts.mapIndexed { i, ref ->
        val end = manzilStarts.getOrNull(i+1)?.let(QuranNavigationIndex::lastBefore) ?: Ref(114,6)
        val (a,b) = range(ref,end)
        NavNode(kind,i+1,a,b)
    }
    NavKind.PAGE -> (1..604).map { NavNode(NavKind.PAGE,it,0,0) }
}

private fun clipped(nodes: List<NavNode>, parent: NavNode): List<NavNode> =
    nodes.mapNotNull { node ->
        val a = maxOf(node.from,parent.from)
        val b = minOf(node.until,parent.until)
        if (a <= b) node.copy(from=a,until=b) else null
    }

private fun nodeTitle(node: NavNode, mode: String): String = when (node.kind) {
    NavKind.MANZIL -> "Манзиль ${node.number}"
    NavKind.JUZ -> "Джуз ${node.number}"
    NavKind.HIZB -> "Хизб ${node.number}"
    NavKind.HALF -> {
        if (mode == "juz") "Четверть ${(node.number-1)%4+1}/4 · Хизб ${(node.number-1)/2+1}, ${(node.number-1)%2+1}/2"
        else "Половина ${(node.number-1)%2+1}/2 · Хизб ${(node.number-1)/2+1}"
    }
    NavKind.SURAH -> "Сура ${node.number}. ${QuranCatalog.surahNames[node.number-1]}"
    NavKind.PAGE -> "Страница ${node.number}"
}

/** Juz and Hizb trees use true verse boundaries; no 5-page approximations. */
private fun childKind(parent: NavKind, mode: String): NavKind? = when {
    mode == "juz" -> if (parent == NavKind.JUZ) NavKind.HALF else null
    mode == "hizb" -> if (parent == NavKind.HIZB) NavKind.HALF else null
    mode != "tree" -> null
    parent == NavKind.MANZIL -> NavKind.JUZ
    parent == NavKind.JUZ -> NavKind.HIZB
    parent == NavKind.HIZB -> NavKind.HALF
    parent == NavKind.HALF -> NavKind.SURAH
    parent == NavKind.SURAH -> NavKind.PAGE
    else -> null
}

/** Build exactly the same children for scrolling, highlighting, and flattening. */
private suspend fun navigationChildren(
    node: NavNode,
    mode: String,
    pages: QuranNavigationPageSource,
    starts: List<Ref>,
    candidates: MutableMap<NavKind, List<NavNode>>
): List<NavNode> {
    val child = childKind(node.kind, mode) ?: return emptyList()
    if (child == NavKind.PAGE) {
        val first = pages.pageOf(QuranNavigationIndex.ref(node.from)) ?: return emptyList()
        val last = pages.pageOf(QuranNavigationIndex.ref(node.until)) ?: return emptyList()
        if (first > last) return emptyList()
        return (first..last).map { NavNode(NavKind.PAGE, it, 0, 0) }
    }
    return clipped(candidates.getOrPut(child) { segmentNodes(child, starts) }, node)
}

private fun matchesCurrent(node: NavNode, currentPage: Int, absolute: Int): Boolean =
    if (node.kind == NavKind.PAGE) node.number == currentPage
    else absolute in node.from..node.until

private data class NavigationFocus(val expandedKeys: List<String>, val targetKey: String)

/** Follow the actual verse boundaries, not approximate page ranges. */
private suspend fun navigationFocus(
    roots: List<NavNode>, mode: String, currentPage: Int, absolute: Int,
    pages: QuranNavigationPageSource, starts: List<Ref>
): NavigationFocus? {
    val candidates = HashMap<NavKind, List<NavNode>>()
    var level = roots
    var parent = ""
    val expandedKeys = ArrayList<String>(6)
    var target: String? = null
    for (depth in 0..6) {
        val selected = level.firstOrNull { matchesCurrent(it, currentPage, absolute) }
            ?: break
        val key = if (parent.isEmpty()) selected.key else "$parent/${selected.key}"
        target = key
        val children = navigationChildren(selected, mode, pages, starts, candidates)
        if (children.none { matchesCurrent(it, currentPage, absolute) }) return NavigationFocus(expandedKeys, key)
        expandedKeys.add(key)
        parent = key
        level = children
    }
    return target?.let { NavigationFocus(expandedKeys, it) }
}

/** Compute row metadata once on IO, not from each LazyColumn item during scrolling. */
private suspend fun navigationDetails(node: NavNode, pages: QuranNavigationPageSource): Pair<String, String> =
    NavigationSourceCache.details[node.key] ?: run {
        val computed = if (node.kind == NavKind.PAGE) {
            pages.summary(node.number) to ""
        } else {
            val a = QuranNavigationIndex.ref(node.from)
            val b = QuranNavigationIndex.ref(node.until)
            val startPage = pages.pageOf(a)
            val endPage = pages.pageOf(b)
            val sajdas = QuranNavigationIndex.sajdaTilawah.filter {
                QuranNavigationIndex.absolute(it) in node.from..node.until
            }.sortedBy(QuranNavigationIndex::absolute)
            val detail = buildString {
                append("${a.surah}:${a.ayah} — ${b.surah}:${b.ayah}")
                if (startPage != null && endPage != null) append(" · стр. $startPage–$endPage")
                if (sajdas.isNotEmpty()) append("\nСаджда-тилява: ")
                    .append(sajdas.joinToString { "после $it" })
            }
            val surahPages = if (node.kind == NavKind.SURAH) {
                "${Q7HSurahTitles.countLabel(QuranCatalog.ayahCounts[node.number - 1])} · " +
                    "стр. ${startPage ?: "…"}–${endPage ?: "…"}"
            } else ""
            detail to surahPages
        }
        NavigationSourceCache.details.putIfAbsent(node.key, computed) ?: computed
    }

private suspend fun buildVisibleNavigation(
    roots: List<NavNode>, mode: String, expandedKeys: Set<String>,
    pages: QuranNavigationPageSource, starts: List<Ref>
): List<VisibleNavRow> {
    val result = ArrayList<VisibleNavRow>(roots.size + 16)
    val candidates = HashMap<NavKind, List<NavNode>>()
    suspend fun add(node: NavNode, depth: Int, parent: String) {
        val uniqueKey = if (parent.isEmpty()) node.key else "$parent/${node.key}"
        val (detail, pagesLabel) = navigationDetails(node, pages)
        result.add(VisibleNavRow(node, depth, uniqueKey, detail, pagesLabel))
        if (uniqueKey in expandedKeys) {
            navigationChildren(node, mode, pages, starts, candidates)
                .forEach { add(it, depth + 1, uniqueKey) }
        }
    }
    roots.forEach { add(it, 0, "") }
    return result
}

@Composable
private fun NavigationNodes(
    kind: NavKind,
    mode: String,
    currentPage: Int,
    pages: QuranNavigationPageSource,
    onPage: (Int) -> Unit,
    onAyah: (Int,Int) -> Unit,
    modifier: Modifier = Modifier,
    selectedNumber: Int = 0,
    focusedRef: Ref? = null,
    isVisible: Boolean = true
) {
    val starts = remember { listOf(1, 5, 10, 17, 26, 37, 50).map { Ref(it, 1) } }
    val roots = remember(kind) { segmentNodes(kind, starts) }
    val targetPage = (if (kind == NavKind.PAGE && selectedNumber in 1..604)
        selectedNumber else currentPage).coerceIn(1, 604)
    val verse = remember(pages, targetPage, focusedRef) {
        focusedRef ?: pages.v4.first(targetPage) ?: Ref(1, 1)
    }
    val targetAbsolute = remember(verse) { QuranNavigationIndex.absolute(verse) }
    val expanded = remember(kind, mode) { mutableStateMapOf<String, Boolean>() }
    // An immutable snapshot is passed to IO; no mutable Compose state crosses threads.
    val expandedKeys = expanded.filterValues { it }.keys.toSet()
    var preparedRows by remember(roots, mode, pages) {
        mutableStateOf<List<VisibleNavRow>?>(null)
    }
    var completedKeys by remember(roots, mode, pages) { mutableStateOf<Set<String>?>(null) }
    var rowsBusy by remember(roots, mode, expandedKeys, pages) { mutableStateOf(true) }
    var rowsError by remember(roots, mode, expandedKeys, pages) { mutableStateOf<String?>(null) }
    LaunchedEffect(roots, mode, expandedKeys, pages) {
        try {
            preparedRows = withContext(Dispatchers.IO) {
                buildVisibleNavigation(roots, mode, expandedKeys, pages, starts)
            }
            completedKeys = expandedKeys
        } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch (failure: Exception) {
            rowsError = failure.localizedMessage ?: "Не удалось загрузить содержание"
            completedKeys = expandedKeys
        }
        finally { rowsBusy = false }
    }
    val visibleRows = preparedRows.orEmpty()
    val state = rememberLazyListState()

    // Re-opening Contents repositions the list even if the page number did not change.
    // When the tree is selected, expand *only* the ancestors of the current ayah.
    // User-driven expanding/collapsing or scrolling must not trigger a second auto-scroll.
    LaunchedEffect(isVisible, kind, mode, targetPage, targetAbsolute, selectedNumber, pages) {
        if (!isVisible || roots.isEmpty()) return@LaunchedEffect
        val focus = withContext(Dispatchers.IO) {
            navigationFocus(roots, mode, targetPage, targetAbsolute, pages, starts)
        } ?: return@LaunchedEffect
        if (mode == "tree") {
            expanded.clear()
            focus.expandedKeys.forEach { expanded[it] = true }
        }
        // Wait for the actual prepared rows, not an arbitrary timeout on slower phones.
        val rows = snapshotFlow {
            if (completedKeys == expanded.filterValues { it }.keys.toSet()) preparedRows.orEmpty() else null
        }.first { it != null }.orEmpty()
        val index = rows.indexOfFirst { it.uniqueKey == focus.targetKey }
            .takeIf { it >= 0 }
            ?: rows.indexOfFirst { it.node.kind == kind && matchesCurrent(it.node, targetPage, targetAbsolute) }
        if (index >= 0) state.scrollToItem(index)
    }

    Column(modifier.fillMaxWidth()) {
        if (rowsError != null) Text(rowsError.orEmpty(), Modifier.padding(12.dp), color=MaterialTheme.colorScheme.error)
        if (rowsBusy && visibleRows.isNotEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
        Box(Modifier.weight(1f).fillMaxWidth()) {
    LazyColumn(
        state = state, modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 20.dp)
    ) {
        items(visibleRows, key = { it.uniqueKey }, contentType = { it.node.kind }) { row ->
            NavigationNodeRow(
                row = row, mode = mode, expanded = expanded,
                onPage = onPage, onAyah = onAyah,
                active = matchesCurrent(row.node, targetPage, targetAbsolute)
            )
        }
    }
            if (rowsBusy && visibleRows.isEmpty()) Q7HDrawerLoading("Загрузка содержания…", Modifier.align(Alignment.Center))
        }
    }
}

@Composable
private fun NavigationNodeRow(
    row: VisibleNavRow,
    mode: String,
    expanded: MutableMap<String,Boolean>,
    onPage: (Int) -> Unit,
    onAyah: (Int,Int) -> Unit,
    active: Boolean
) {
    val node = row.node
    val next = childKind(node.kind, mode)
    val isExpanded = expanded[row.uniqueKey] == true
    Column(Modifier.fillMaxWidth()) {
        Surface(
            onClick = {
                if (node.kind == NavKind.PAGE) onPage(node.number)
                else QuranNavigationIndex.ref(node.from).let { onAyah(it.surah, it.ayah) }
            },
            modifier = Modifier.fillMaxWidth().padding(
                start = (row.depth * 13).dp, end = 4.dp, top = 2.dp, bottom = 2.dp
            ),
            color = if (active) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(12.dp)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start=11.dp,end=3.dp,top=9.dp,bottom=9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (row.depth == 0) {
                    Text("${node.number}", modifier = Modifier.width(31.dp),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                } else {
                    Icon(Icons.Default.SubdirectoryArrowRight,null,Modifier.size(19.dp),
                        tint=MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(5.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(nodeTitle(node,mode), style=MaterialTheme.typography.bodyMedium,
                        fontWeight=if (active) FontWeight.Bold else FontWeight.Medium)
                    if (node.kind == NavKind.SURAH) {
                        Text(Q7HSurahTitles.translation(node.number),
                            style=MaterialTheme.typography.bodySmall,
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(row.surahPageRange,
                            style=MaterialTheme.typography.labelSmall,
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                        val sajdas = remember(node.number) {
                            QuranNavigationIndex.sajdaTilawah.filter { it.surah == node.number }
                        }
                        if (sajdas.isNotEmpty()) Text(
                            "Саджда-тилява: ${sajdas.joinToString { "после ${it.surah}:${it.ayah}" }}",
                            style=MaterialTheme.typography.labelSmall,
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text(row.details,style=MaterialTheme.typography.labelSmall,
                            color=MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (next != null) {
                    IconButton(onClick={expanded[row.uniqueKey]=!isExpanded}) {
                        Icon(if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ChevronRight,
                            if (isExpanded) "Свернуть" else "Раскрыть")
                    }
                } else {
                    Icon(Icons.Default.ChevronRight,null,
                        Modifier.padding(end=10.dp).size(18.dp),
                        tint=MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** Contents: Tree (first), Surahs (default), Pages, Juz, Hizb, Manzil. */
@Composable
internal fun NavigationContent(
    segment: QuranCatalog.Segment,
    onSegment: (QuranCatalog.Segment) -> Unit,
    currentPage: Int,
    highlightedSurah: Int?,
    descriptions: CatalogDetails,
    onClick: (QuranCatalog.Segment,Int) -> Unit,
    onJumpAyah: (Int,Int) -> Unit,
    highlightedAyah: Int? = null,
    isVisible: Boolean = true,
    onJumpAyahPage: (Int, Int) -> Unit = onJumpAyah,
    onJumpAyahInTafsir: (Int, Int) -> Unit = onJumpAyah
) {
    val context = LocalContext.current
    var navigationError by remember { mutableStateOf<String?>(null) }
    val pages by produceState<QuranNavigationPageSource?>(
        raf.console.quran7hours.data.Q7HNavigationCatalogCache.cachedSource(), context.applicationContext
    ) {
        try {
            value = withContext(Dispatchers.IO) {
                NavigationSourceCache.obtain(context.applicationContext)
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch (failure: Exception) {
            navigationError = failure.localizedMessage ?: "Не удалось открыть индекс навигации"
        }
    }
    val navigationPrefs = remember(context.applicationContext) { UserPreferences(context.applicationContext) }
    var tree by rememberSaveable { mutableStateOf(navigationPrefs.navigationDrawerTree) }
    var treeRoot by rememberSaveable { mutableStateOf(navigationPrefs.navigationDrawerTreeRoot.name) }
    var jump by remember { mutableStateOf(false) }
    val kind = if (tree) NavKind.valueOf(treeRoot) else when (segment) {
        QuranCatalog.Segment.SURAH -> NavKind.SURAH
        QuranCatalog.Segment.PAGE -> NavKind.PAGE
        QuranCatalog.Segment.JUZ -> NavKind.JUZ
        QuranCatalog.Segment.HIZB -> NavKind.HIZB
        QuranCatalog.Segment.MANZIL -> NavKind.MANZIL
    }
    // The reading position must not follow the currently playing audio surah.
    // On a shared page, preserve the user's selected ayah when it is on that page.
    val focused = remember(pages, currentPage, highlightedSurah, highlightedAyah) {
        val onPage = pages?.v4?.verses(currentPage).orEmpty()
        onPage.firstOrNull { it.surah == highlightedSurah && it.ayah == highlightedAyah }
            ?: onPage.firstOrNull { it.surah == highlightedSurah }
            ?: onPage.firstOrNull()
    }
    val selected = remember(kind, currentPage, focused) {
        when (kind) {
            NavKind.SURAH -> focused?.surah ?: 1
            NavKind.PAGE -> currentPage
            NavKind.JUZ -> focused?.let { QuranNavigationIndex.position(it).juz } ?: 1
            NavKind.HIZB -> focused?.let { QuranNavigationIndex.position(it).hizb } ?: 1
            NavKind.MANZIL -> listOf(1,5,10,17,26,37,50)
                .indexOfLast { it <= (focused?.surah ?: 1) }.coerceAtLeast(0) + 1
            NavKind.HALF -> focused?.let { QuranNavigationIndex.halfFor(it) } ?: 1
        }
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedButton(onClick={jump=true},
            modifier=Modifier.fillMaxWidth().padding(horizontal=12.dp,vertical=5.dp)) {
            Icon(Icons.Default.FindInPage,null); Spacer(Modifier.width(8.dp)); Text("Перейти")
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=8.dp),
            horizontalArrangement=Arrangement.spacedBy(5.dp)) {
            FilterChip(selected=tree,onClick={tree=true; navigationPrefs.navigationDrawerTree=true},label={Text("Дерево")})
            QuranCatalog.Segment.entries.forEach { opt ->
                FilterChip(selected=!tree && segment==opt,onClick={tree=false; navigationPrefs.navigationDrawerTree=false; navigationPrefs.navigationDrawerSegment=opt; onSegment(opt)},
                    label={Text(opt.title)})
            }
        }
        if (tree) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal=8.dp),
                horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                listOf(NavKind.MANZIL,NavKind.JUZ,NavKind.HIZB,NavKind.SURAH,NavKind.PAGE).forEach { k ->
                    FilterChip(selected=treeRoot==k.name,onClick={treeRoot=k.name; navigationPrefs.navigationDrawerTreeRoot=QuranCatalog.Segment.valueOf(k.name)},
                        label={Text(when(k){
                            NavKind.MANZIL->"От манзилей";NavKind.JUZ->"От джузов"
                            NavKind.HIZB->"От хизбов";NavKind.SURAH->"От сур";else->"Страницы"
                        })})
                }
            }
        }
        val source = pages
        if (source != null) {
            NavigationNodes(kind=kind,mode=if (tree) "tree" else segment.name.lowercase(),
                currentPage=currentPage,pages=source,
                onPage={onClick(QuranCatalog.Segment.PAGE,it)},onAyah=onJumpAyah,
                modifier=Modifier.weight(1f),selectedNumber=selected,
                focusedRef=focused, isVisible=isVisible)
        } else {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment=Alignment.Center) {
                if (navigationError != null) Text(navigationError!!)
                else Q7HDrawerLoading("Загрузка содержания…")
            }
        }
    }
    if (jump) PageJumpDialog(currentPage,descriptions,{jump=false},
        {n->jump=false;onClick(QuranCatalog.Segment.PAGE,n)},
        {s,a->jump=false;onJumpAyah(s,a)}, prefetched = pages,
        onGoAyahPage = { s,a -> jump=false; onJumpAyahPage(s,a) },
        onGoAyahInTafsir = { s,a -> jump=false; onJumpAyahInTafsir(s,a) })
}

/** Page index loading is suspend/IO-bound: never invoke it inside remember{}. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PageJumpDialog(
    initialPage: Int,
    descriptions: CatalogDetails,
    onDismiss: () -> Unit,
    onGo: (Int) -> Unit,
    onGoAyah: (Int,Int) -> Unit,
    prefetched: QuranNavigationPageSource? = null,
    onGoAyahPage: (Int, Int) -> Unit = onGoAyah,
    onGoAyahInTafsir: (Int, Int) -> Unit = onGoAyah
) {
    val appContext = LocalContext.current.applicationContext
    var retryKey by remember { mutableIntStateOf(0) }
    var loadError by remember { mutableStateOf<String?>(null) }
    val initialPages = remember(appContext, prefetched) {
        prefetched ?: raf.console.quran7hours.data.Q7HNavigationCatalogCache.cachedSource()
    }
    val pages by produceState<QuranNavigationPageSource?>(initialPages, appContext, initialPages, retryKey) {
        if (initialPages != null) {
            value = initialPages
        } else {
            loadError = null
            try {
                // obtain() delegates to Dispatchers.IO and uses the process-wide cache.
                value = NavigationSourceCache.obtain(appContext)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                loadError = failure.localizedMessage ?: "Не удалось открыть индекс навигации"
            }
        }
    }
    val navigationPrefs = remember(appContext) { UserPreferences(appContext) }
    val initialMode = remember(appContext) { navigationPrefs.jumpInitialSegment().name.lowercase() }
    PageJumpDialogReady(initialPage, descriptions, onDismiss, onGo, onGoAyah,
        pages, initialMode, loadError, onRetry = { retryKey++ },
        onGoAyahPage = onGoAyahPage, onGoAyahInTafsir = onGoAyahInTafsir)
}

/** One stable dialog for both loading and ready states; no temporary modal. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PageJumpDialogReady(
    initialPage: Int,
    descriptions: CatalogDetails,
    onDismiss: () -> Unit,
    onGo: (Int) -> Unit,
    onGoAyah: (Int,Int) -> Unit,
    pages: QuranNavigationPageSource?,
    initialMode: String,
    loadError: String?,
    onRetry: () -> Unit,
    onGoAyahPage: (Int, Int) -> Unit,
    onGoAyahInTafsir: (Int, Int) -> Unit
) {
    val focusManager=LocalFocusManager.current
    val keyboard=LocalSoftwareKeyboardController.current
    val blankClicks=remember { MutableInteractionSource() }
    var mode by rememberSaveable { mutableStateOf(initialMode) }
    var ayahInTafsir by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable(initialPage){mutableStateOf(initialPage.toString())}
    var surah by rememberSaveable(initialPage){mutableIntStateOf(QuranCatalog.segmentForPage(QuranCatalog.Segment.SURAH,initialPage))}
    var ayah by rememberSaveable(initialPage) { mutableIntStateOf(1) }
    var explicitlySelected by rememberSaveable(initialPage) { mutableStateOf(false) }
    // Navigation page source uses the actual Azan.ru verses on this physical page.
    // Do not default to first ayah of the surah when a page starts mid-surah.
    LaunchedEffect(initialPage, pages) {
        val firstAyah = pages?.first(initialPage)
        if (!explicitlySelected && firstAyah != null) {
            surah = firstAyah.surah
            ayah = firstAyah.ayah
        }
    }
    val page=input.toIntOrNull()?.takeIf{it in 1..604}
    val ayahPage by produceState<Int?>(null,surah,ayah,pages){
        value=pages?.pageOf(Ref(surah,ayah))
    }
    val selectedPage=if(mode=="ayah") ayahPage else page
    val preview by produceState("Загрузка сведений…",selectedPage,pages){
        value=if (pages == null) "Загрузка сведений…" else selectedPage?.let{pages.summary(it)} ?: "Введите допустимое значение"
    }
    // A short, max-three-line header makes measuring all 604 summaries unnecessary.
    val modes=listOf("surah" to "Суры", "ayah" to "Аят","page" to "Страница","juz" to "Джуз",
        "hizb" to "Хизб","manzil" to "Манзиль")
    // An AlertDialog has a generous maximum height on modern phones. Reserve
    // the space BETWEEN the summary and the fields, never between the fields and
    // the bottom navigation tabs. The actual window height also matters on tablets.
    val screenHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
    // In landscape, 310dp may exceed the entire available dialog height.
    // Short screens keep a compact scrollable body; tall tablets use the cap.
    val contentHeight = (screenHeight - 190).coerceIn(140, 490).dp
    AlertDialog(
        onDismissRequest=onDismiss,
        title={Text("Перейти")},
        text={
            val ctx=androidx.compose.ui.platform.LocalContext.current
            Q7HBottomNavSettings.load(ctx)
            val lower=Q7HBottomNavSettings.enabled
            Column(Modifier.fillMaxWidth().height(contentHeight)
                .clickable(interactionSource=blankClicks,indication=null) {
                    focusManager.clearFocus();keyboard?.hide()
                },verticalArrangement=Arrangement.spacedBy(7.dp)) {
                // Information stays at the TOP; controls are scrollable in the middle.
                Surface(color=MaterialTheme.colorScheme.surfaceVariant,
                    shape=androidx.compose.foundation.shape.RoundedCornerShape(12.dp)) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Text(if (pages == null) { if (loadError == null) "Подготовка навигации…" else "Индекс недоступен" } else preview,
                            style=MaterialTheme.typography.bodySmall,maxLines=3)
                        if (pages == null && loadError == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
                if (!lower) Q7HDialogNavModes(modes,mode) { mode=it }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    if (pages == null) {
                        if (loadError != null) Column(Modifier.align(Alignment.Center),
                            horizontalAlignment=Alignment.CenterHorizontally) {
                            Text(loadError, style=MaterialTheme.typography.bodySmall)
                            TextButton(onClick=onRetry) { Text("Повторить") }
                        }
                    } else if (mode in setOf("surah", "juz", "hizb", "manzil")) {
                        // These sections are lists, NOT bottom-anchored input forms.
                        // Start immediately below the top segments and use all
                        // remaining space instead of leaving a large empty gap.
                        val kind = when(mode) {
                            "surah" -> NavKind.SURAH
                            "juz" -> NavKind.JUZ
                            "hizb" -> NavKind.HIZB
                            else -> NavKind.MANZIL
                        }
                        Column(Modifier.fillMaxSize(),
                            verticalArrangement=Arrangement.spacedBy(7.dp)) {
                            Text(when(mode) {
                                "surah" -> "114 сур · переход к началу суры"
                                "juz" -> "30 джузов · стрелка раскрывает четыре четверти"
                                "hizb" -> "60 хизбов · стрелка раскрывает две половины"
                                else -> "7 манзилей · переход в начало манзиля"
                            },style=MaterialTheme.typography.labelSmall)
                            NavigationNodes(kind,mode,initialPage,pages,onGo,onGoAyah,
                                modifier=Modifier.fillMaxWidth().weight(1f),
                                selectedNumber=when(kind) {
                                    NavKind.SURAH->pages.v4.segmentForPage(QuranCatalog.Segment.SURAH,initialPage)
                                    NavKind.JUZ->pages.v4.segmentForPage(QuranCatalog.Segment.JUZ,initialPage)
                                    NavKind.HIZB->pages.v4.segmentForPage(QuranCatalog.Segment.HIZB,initialPage)
                                    else->pages.v4.segmentForPage(QuranCatalog.Segment.MANZIL,initialPage)
                                })
                        }
                    } else {
                        // Page/Ayah fields remain next to the lower control strip.
                        // The page table uses the rest of the available space.
                        if (mode=="page") NavigationNodes(
                            kind=NavKind.PAGE,
                            mode="page",
                            currentPage=page ?: initialPage,
                            pages=pages,
                            onPage={ selected ->
                                input=selected.toString()
                                focusManager.clearFocus(); keyboard?.hide()
                            },
                            onAyah={ s,a -> onGoAyah(s,a) },
                            modifier=Modifier.fillMaxSize().padding(bottom=182.dp),
                            selectedNumber=page ?: initialPage
                        )
                        Column(Modifier.fillMaxWidth().align(Alignment.BottomCenter)
                            .heightIn(max=if(mode=="page") 180.dp else 355.dp)
                            .verticalScroll(rememberScrollState()),
                            verticalArrangement=Arrangement.spacedBy(9.dp)) {
                            when(mode){
                    "ayah" -> {
                        var destinationExpanded by remember { mutableStateOf(false) }
                        Box(Modifier.fillMaxWidth()) {
                            OutlinedButton(onClick = { destinationExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                                Text(if (ayahInTafsir) "Перейти на аят" else "Перейти на страницу", modifier = Modifier.weight(1f))
                                Icon(Icons.Default.ArrowDropDown, "Выбрать способ перехода")
                            }
                            DropdownMenu(expanded = destinationExpanded, onDismissRequest = { destinationExpanded = false }) {
                                DropdownMenuItem(text = { Text("Перейти на страницу") }, onClick = { ayahInTafsir = false; destinationExpanded = false })
                                DropdownMenuItem(text = { Text("Перейти на аят") }, onClick = { ayahInTafsir = true; destinationExpanded = false })
                            }
                        }
                        NavigationNumberDropdown("Сура",surah,114,
                            {"$it. ${QuranCatalog.surahNames[it-1]}"}){
                            surah=it; ayah=1; explicitlySelected=true
                        }
                        Q7HDiscreteNavigationSlider(
                            value = surah, total = 114, label = "Сура",
                            directionKey = Q7HSliderKeys.NAV_SURAH,
                            onValue = { selected ->
                                if (surah != selected) {
                                    surah = selected
                                    ayah = 1
                                    explicitlySelected = true
                                }
                            }
                        )
                        NavigationNumberDropdown("Аят",ayah,QuranCatalog.ayahCounts[surah-1],
                            {"Аят $it"}){ayah=it; explicitlySelected=true}
                        Q7HDiscreteNavigationSlider(
                            value = ayah,
                            total = QuranCatalog.ayahCounts[surah - 1],
                            label = "Аят",
                            directionKey = Q7HSliderKeys.NAV_AYAH,
                            onValue = { selected -> ayah = selected; explicitlySelected = true }
                        )
                        Text("Страница: ${ayahPage ?: "…"}",fontWeight=FontWeight.SemiBold)
                        val selectedPosition = QuranNavigationIndex.position(Ref(surah,ayah))
                        Text("Выбранный аят: Джуз ${selectedPosition.juz}, ${selectedPosition.juzQuarter}/4 · " +
                            "Хизб ${selectedPosition.hizb}, ${selectedPosition.hizbHalf}/2" +
                            (ayahPage?.let { " · Манзиль ${pages.v4.segmentForPage(QuranCatalog.Segment.MANZIL,it)}" } ?: ""),
                            style=MaterialTheme.typography.bodySmall)
                    }
                    "page" -> {
                        OutlinedTextField(value=input,onValueChange={input=it.filter(Char::isDigit).take(3)},
                            modifier=Modifier.fillMaxWidth(),label={Text("Страница (1–604)")},
                            singleLine=true,isError=page==null,
                            keyboardOptions=KeyboardOptions(keyboardType=KeyboardType.Number))
                        Q7HDiscreteNavigationSlider(
                            value = page ?: initialPage,
                            total = 604,
                            label = "Страница",
                            directionKey = Q7HSliderKeys.NAV_PAGE,
                            onValue = { input = it.toString() }
                        )
                    }
                            }
                        }
                    }
                } // weighted area
                if (lower) Q7HDialogNavModes(modes,mode) { mode=it }
            }
        },
        confirmButton={
            if (mode=="page" || mode=="ayah") TextButton(
                onClick={
                    if (mode=="page") page?.let(onGo)
                    else if (ayahInTafsir) onGoAyahInTafsir(surah,ayah)
                    else onGoAyahPage(surah,ayah)
                },
                enabled=pages != null && (if(mode=="page") page!=null else ayahPage!=null)
            ){Text("Перейти")}
        },
        dismissButton={TextButton(onClick=onDismiss){Text("Отмена")}}
    )
}


/** Six navigation segments, including a dedicated surah list. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Q7HDialogNavModes(modes: List<Pair<String,String>>,selected:String,onSelect:(String)->Unit) {
    val tabScroll = rememberScrollState()
    val selectedIndex = modes.indexOfFirst { it.first == selected }.coerceAtLeast(0)
    LaunchedEffect(selectedIndex, tabScroll.maxValue) {
        val max = tabScroll.maxValue
        if (max > 0 && max < Int.MAX_VALUE) {
            tabScroll.scrollTo((max.toFloat() * selectedIndex / (modes.size - 1).coerceAtLeast(1)).roundToInt())
        }
    }
    Row(Modifier.fillMaxWidth().horizontalScroll(tabScroll)) {
        SingleChoiceSegmentedButtonRow(Modifier.width((95 * modes.size).dp)) {
            modes.forEachIndexed { i, (id,label) ->
                SegmentedButton(selected=selected==id,onClick={onSelect(id)},
                    shape=SegmentedButtonDefaults.itemShape(i,modes.size),
                    modifier=Modifier.weight(1f),icon={}) {
                    Text(label,maxLines=1,fontSize=11.sp)
                }
            }
        }
    }
}

/** The reference participates in measurement, but remains invisible. */
@Composable
private fun Q7HStableNavigationPreview(text: String, maximum: String) {
    Box(Modifier.fillMaxWidth()) {
        Text(maximum, color=Color.Transparent, style=MaterialTheme.typography.bodySmall,
            modifier=Modifier.fillMaxWidth())
        Text(text,style=MaterialTheme.typography.bodySmall,
            modifier=Modifier.fillMaxWidth().align(Alignment.TopStart))
    }
}

/** Direction, arrows, and tick order are controlled by this slider's own setting. */
@Composable
private fun Q7HDiscreteNavigationSlider(
    value: Int,
    total: Int,
    label: String,
    directionKey: String,
    onValue: (Int) -> Unit
) {
    val context = LocalContext.current
    val prefs = remember(context.applicationContext) { Q7HSliderDirections.get(context.applicationContext) }
    val rtl = prefs.rtl(directionKey)
    val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val safeTotal = total.coerceAtLeast(1)
    val number = value.coerceIn(1, safeTotal)
    Column(Modifier.fillMaxWidth()) {
        CompositionLocalProvider(LocalLayoutDirection provides direction) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconButton(onClick = { onValue((number - 1).coerceAtLeast(1)) }, enabled = number > 1) {
                    Icon(if (rtl) Icons.Default.ChevronRight else Icons.Default.ChevronLeft,
                        contentDescription = "$label: предыдущий")
                }
                Slider(
                    value = number.toFloat(),
                    onValueChange = { onValue(it.roundToInt().coerceIn(1, safeTotal)) },
                    valueRange = 1f..safeTotal.coerceAtLeast(2).toFloat(),
                    steps = (safeTotal - 2).coerceAtLeast(0),
                    enabled = safeTotal > 1,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { onValue((number + 1).coerceAtMost(safeTotal)) }, enabled = number < safeTotal) {
                    Icon(if (rtl) Icons.Default.ChevronLeft else Icons.Default.ChevronRight,
                        contentDescription = "$label: следующий")
                }
            }
        }
        Text("$label $number из $safeTotal", style = MaterialTheme.typography.labelSmall,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun NavigationNumberDropdown(
    title:String, value:Int, max:Int, label:(Int)->String, onSelect:(Int)->Unit
){
    var expanded by remember {mutableStateOf(false)}
    Box {
        OutlinedButton(onClick={expanded=true},modifier=Modifier.fillMaxWidth()){
            Text("$title: ${label(value)}",maxLines=1,modifier=Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown,null)
        }
        DropdownMenu(expanded=expanded,onDismissRequest={expanded=false},
            modifier=Modifier.widthIn(min=230.dp)){
            // DropdownMenu has built-in scrolling. Do not nest LazyColumn (intrinsic crash).
            (1..max).forEach { n ->
                DropdownMenuItem(text={Text(label(n),maxLines=1)},
                    onClick={onSelect(n);expanded=false})
            }
        }
    }
}


/** Default entry tab and optional synchronization with the drawer (tree root included). */
@Composable
internal fun Q7HJumpNavigationSettings(prefs: UserPreferences) {
    var defaultSegment by remember(prefs) { mutableStateOf(prefs.jumpDefaultSegment) }
    var sync by remember(prefs) { mutableStateOf(prefs.jumpSyncDrawer) }
    Text("Окно «Перейти»", style=MaterialTheme.typography.titleMedium)
    Text("Раздел по умолчанию", style=MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        QuranCatalog.Segment.entries.forEach { segment ->
            FilterChip(selected=defaultSegment==segment, enabled=!sync,
                onClick={ defaultSegment=segment; prefs.jumpDefaultSegment=segment },
                label={ Text(segment.title) })
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
        Text("Синхронизировать с боковым содержанием", modifier=Modifier.weight(1f),
            style=MaterialTheme.typography.bodyMedium)
        Switch(checked=sync, onCheckedChange={ sync=it; prefs.jumpSyncDrawer=it })
    }
    Text("В режиме дерева используется его корневой раздел. При выключенной синхронизации используется выбранный выше раздел.",
        style=MaterialTheme.typography.bodySmall, color=MaterialTheme.colorScheme.onSurfaceVariant)
}
