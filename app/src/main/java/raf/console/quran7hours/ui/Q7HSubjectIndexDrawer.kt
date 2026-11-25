package raf.console.quran7hours.ui

import android.content.Context
import android.util.AtomicFile
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import raf.console.quran7hours.data.Q7HSubjectIndex
import raf.console.quran7hours.data.QuranCatalog
import raf.console.quran7hours.data.SubjectTopic
import raf.console.quran7hours.data.UserPreferences
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream

private const val ASSET_DIR = "q7h_subject_index"
private fun localSubjectFile(context: Context) = AtomicFile(File(context.filesDir, "q7h_subject_index.tsv"))
private fun readIndex(input: InputStream): ByteArray = input.use { stream ->
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = stream.read(buffer)
        if (count < 0) break
        require(out.size() + count <= Q7HSubjectIndex.MAX_BYTES) { "Файл указателя больше 2 МиБ" }
        out.write(buffer, 0, count)
    }
    out.toByteArray()
}
private fun readBundledTopics(context: Context): List<SubjectTopic> {
    val assets = context.assets
    val filenames = assets.list(ASSET_DIR).orEmpty().filter { it.endsWith(".tsv") && it != "crosschecked.tsv" }.sorted()
    require(filenames.isNotEmpty()) { "Встроенный указатель отсутствует" }
    return filenames.flatMap { name ->
        Q7HSubjectIndex.parse(readIndex(assets.open("$ASSET_DIR/$name")).toString(Charsets.UTF_8))
    }
}
private fun cleanGroup(name: String): String = name.removePrefix("Q7H · ").removePrefix("Q7H: ").trim()
private fun mergeTopics(topics: List<SubjectTopic>): List<SubjectTopic> =
    topics.filterNot { it.source.contains("сверенные ссылки", ignoreCase = true) }
        .groupBy { cleanGroup(it.source) to it.title }.map { (key, group) ->
        SubjectTopic(key.first, key.second, group.flatMap { it.verses }.distinct()
            .sortedWith(compareBy({ it.surah }, { it.ayah })))
    }.sortedWith(compareBy({ it.title.lowercase() }, { it.source }))
private fun topicKey(topic: SubjectTopic) = "${topic.source.length}:${topic.source}${topic.title}"

/** A native, offline-first topic index. No WebView, network requests or background crawling. */
@Composable
internal fun Q7HSubjectIndexDrawer(onOpenPage: (Int, Int) -> Unit, onOpenAyah: (Int, Int) -> Unit) {
    val context = LocalContext.current.applicationContext
    var topics by remember { mutableStateOf<List<SubjectTopic>>(emptyList()) }
    var busy by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    val prefs = remember(context) { UserPreferences(context) }
    var search by rememberSaveable { mutableStateOf(prefs.navigationDrawerSubjectSearch) }
    var selectedSource by rememberSaveable { mutableStateOf(prefs.navigationDrawerSubjectGroup) }
    var chosenKey by rememberSaveable { mutableStateOf(prefs.navigationDrawerSubjectTopic) }
    val topicsListState = rememberLazyListState()
    val versesListState = key(chosenKey) { rememberLazyListState() }
    fun selectSource(source: String) {
        selectedSource = source
        prefs.navigationDrawerSubjectGroup = source
    }
    fun selectTopic(topic: String?) {
        chosenKey = topic
        prefs.navigationDrawerSubjectTopic = topic
    }
    // Save the search once when leaving the index, not on every keystroke.
    val latestSearch = rememberUpdatedState(search)
    DisposableEffect(prefs) {
        onDispose { prefs.navigationDrawerSubjectSearch = latestSearch.value }
    }
    var sourceMenu by remember { mutableStateOf(false) }
    LaunchedEffect(context, retry) {
        busy = true; error = null
        try {
            val loaded = withContext(Dispatchers.IO) {
                val bundled = readBundledTopics(context)
                val file = localSubjectFile(context)
                val imported = if (!file.baseFile.exists()) emptyList()
                else Q7HSubjectIndex.parse(readIndex(file.openRead()).toString(Charsets.UTF_8))
                bundled + imported
            }
            topics = withContext(Dispatchers.Default) { mergeTopics(loaded) }
            // A removed or renamed topic must not leave the user stuck in a dead view.
            if (chosenKey != null && topics.none { topicKey(it) == chosenKey }) selectTopic(null)
        } catch (cancel: CancellationException) { throw cancel }
        catch (failure: Exception) { error = failure.localizedMessage ?: "Не удалось открыть указатель" }
        finally { busy = false }
    }
    val sources = remember(topics) { topics.map { it.source }.distinct().sorted() }
    // Restore an older saved filter with the renamed group, or clear a retired group.
    LaunchedEffect(sources) {
        if (sources.isNotEmpty()) {
            val restored = cleanGroup(selectedSource).takeIf { it in sources } ?: ""
            if (restored != selectedSource) selectSource(restored)
        }
    }
    var filtered by remember(topics, search, selectedSource) { mutableStateOf<List<SubjectTopic>?>(null) }
    LaunchedEffect(topics, search, selectedSource) {
        filtered = withContext(Dispatchers.Default) {
            val q = search.trim()
            val reference = if (q.contains(':')) runCatching { Q7HSubjectIndex.references(q).singleOrNull() }.getOrNull() else null
            topics.filter { topic ->
                (selectedSource.isEmpty() || selectedSource == topic.source) &&
                    (q.isEmpty() || topic.title.contains(q, true) || topic.source.contains(q, true) ||
                        (reference != null && reference in topic.verses))
            }
        }
    }
    val chosen = remember(topics, chosenKey) { topics.firstOrNull { topicKey(it) == chosenKey } }
    Column(Modifier.fillMaxSize().padding(horizontal = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { message ->
            Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { retry++ }, enabled = !busy) { Text("Повторить загрузку") }
        }
        if (chosen == null && chosenKey != null && busy) {
            // Do not briefly show the topic list when restoring a selected topic.
            Q7HDrawerLoading("Загрузка указателя…", Modifier.weight(1f))
        } else if (chosen == null) {
            OutlinedTextField(value = search, onValueChange = { search = it.take(150) },
                label = { Text("Поиск темы или номера аята") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            Box(Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { sourceMenu = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(selectedSource.ifEmpty { "Все разделы" }, modifier = Modifier.weight(1f), maxLines = 2)
                    Icon(Icons.Default.ArrowDropDown, "Выбрать раздел")
                }
                DropdownMenu(expanded = sourceMenu, onDismissRequest = { sourceMenu = false }) {
                    DropdownMenuItem(text = { Text("Все разделы") }, onClick = { selectSource(""); sourceMenu = false })
                    sources.forEach { source ->
                        DropdownMenuItem(text = { Text(source) }, onClick = { selectSource(source); sourceMenu = false })
                    }
                }
            }
            val rows = filtered
            if (busy || rows == null) {
                Q7HDrawerLoading(if (busy) "Загрузка указателя…" else "Поиск тем…", Modifier.weight(1f))
            } else if (rows.isEmpty() && error == null) Text("Темы не найдены", style = MaterialTheme.typography.bodySmall)
            if (!busy && rows != null) LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = topicsListState) {
                items(if (busy) emptyList() else rows.orEmpty(), key = ::topicKey) { item ->
                    ListItem(headlineContent = { Text(item.title) }, supportingContent = { Text("${item.source} · аятов: ${item.verses.size}") },
                        trailingContent = { Icon(Icons.Default.ChevronRight, null) }, modifier = Modifier.clickable { selectTopic(topicKey(item)) })
                    HorizontalDivider()
                }
            }
        } else {
            TextButton(onClick = { selectTopic(null) }) { Icon(Icons.Default.ArrowBack, null); Spacer(Modifier.width(6.dp)); Text("Все темы") }
            Text(chosen.title, style = MaterialTheme.typography.titleMedium)
            Text("${chosen.source} · аятов: ${chosen.verses.size}", style = MaterialTheme.typography.labelSmall)
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = versesListState) {
                items(chosen.verses, key = { "${it.surah}:${it.ayah}" }) { ref ->
                    ListItem(headlineContent = { Text("Аят ${ref.surah}:${ref.ayah}") },
                        supportingContent = { Text(QuranCatalog.surahNames[ref.surah - 1]) },
                        modifier = Modifier.clickable { onOpenAyah(ref.surah, ref.ayah) })
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { onOpenPage(ref.surah, ref.ayah) }) { Text("На страницу") }
                        TextButton(onClick = { onOpenAyah(ref.surah, ref.ayah) }) { Text("К аяту") }
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
