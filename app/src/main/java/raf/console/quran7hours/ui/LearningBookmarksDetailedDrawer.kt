package raf.console.quran7hours.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import raf.console.quran7hours.data.LearningBookmark
import raf.console.quran7hours.data.q7hPageBookmarkGroups
import raf.console.quran7hours.data.QuranNavigationPageSource

/**
 * Rich bookmarks list. We intentionally use exactly the same page metadata
 * provider as the Contents and Go To navigation, rather than maintaining
 * separate page, surah, ayah, juz or hizb tables.
 *
 * This is display-only: LearningDatabase, the bookmark IDs, page navigation,
 * colors and note/delete actions remain unchanged.
 */
@Composable
internal fun LearningBookmarksDetailedDrawer(
    bookmarks: List<LearningBookmark>,
    onOpen: (Int) -> Unit,
    onRemove: (Long) -> Unit,
    onNote: (LearningBookmark) -> Unit,
    selectedTypes: Set<Long> = emptySet(),
    descending: Boolean = false
) {
    val context = LocalContext.current.applicationContext
    var sourceError by remember(context) { mutableStateOf<String?>(null) }
    var sourceRetry by remember(context) { mutableIntStateOf(0) }
    val pageSource by produceState<QuranNavigationPageSource?>(
        raf.console.quran7hours.data.Q7HNavigationCatalogCache.cachedSource(), context, sourceRetry
    ) {
        sourceError = null
        try { value = raf.console.quran7hours.data.Q7HNavigationCatalogCache.source(context) }
        catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
        catch (failure: Exception) { sourceError = failure.localizedMessage ?: "Не удалось загрузить каталог" }
    }
    var preparedGroups by remember(bookmarks, selectedTypes, descending) {
        mutableStateOf<List<List<LearningBookmark>>?>(null)
    }
    LaunchedEffect(bookmarks, selectedTypes, descending) {
        preparedGroups = withContext(Dispatchers.Default) {
            q7hPageBookmarkGroups(bookmarks, selectedTypes, descending)
        }
    }
    Column(modifier = Modifier.fillMaxSize()) {
        val groups = preparedGroups
        if (sourceError != null) {
            Text(sourceError.orEmpty(), Modifier.padding(16.dp), color=MaterialTheme.colorScheme.error)
            TextButton(onClick={sourceRetry++}) { Text("Повторить") }
            return@Column
        }
        if (groups == null || (groups.isNotEmpty() && pageSource == null)) {
            Q7HDrawerLoading("Загрузка закладок…", Modifier.weight(1f))
            return@Column
        }
        Text(
            text = "Страницы с закладками (${groups.size})",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp)
        )
        if (groups.isEmpty()) {
            Text(
                text = if (selectedTypes.isEmpty()) "Нажмите значок закладки на странице Корана, чтобы сохранить её." else "Нет страниц с выбранными закладками.",
                modifier = Modifier.padding(16.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(groups, key = { it.first().page }) { marks ->
                val page = marks.first().page
                val types = remember(marks) { marks.map { it.type } }
                val primaryKey = Q7HBookmarkPrimary.page(page)
                val primary = Q7HBookmarkPrimary.primary(context, primaryKey, types)
                val mark = marks.firstOrNull { it.typeId == primary?.id } ?: marks.first()
                val details by produceState(
                    initialValue = "Загрузка данных о сурах и аятах…",
                    key1 = page,
                    key2 = pageSource
                ) {
                    try {
                        value = pageSource?.let { source ->
                            withContext(Dispatchers.IO) { source.summary(page) }
                        } ?: "Подготовка каталога…"
                    } catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                    catch (_: Exception) { value = "Не удалось загрузить сведения о странице" }
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f).clickable { onOpen(mark.page) },
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Q7HBookmarkPrimaryPicker(types, primaryKey)
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Страница ${mark.page}",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = mark.type.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color(mark.type.color.toInt())
                                    )
                                }
                            }
                            // QuranNavigationPageSource.summary() includes the names and
                            // ayah ranges of ALL surahs that occur on this page, the juz
                            // quarter, hizb half, manzil and possible sajdah-tilawah.
                            if (details == "Загрузка данных о сурах и аятах…" || details == "Подготовка каталога…") {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                            Text(
                                text = details,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (mark.type.purpose.isNotBlank()) {
                                Text(
                                    text = mark.type.purpose,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Открыть страницу",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Default.ChevronRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(onClick = { onNote(mark) }) {
                                Icon(Icons.Default.NoteAdd, contentDescription = "Заметка для страницы ${mark.page}")
                            }
                            IconButton(onClick = { onRemove(mark.id) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Удалить основную закладку: ${mark.type.name}")
                            }
                        }
                    }
                }
            }
        }
    }
}
