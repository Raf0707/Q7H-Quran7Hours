package raf.console.quran7hours.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import raf.console.quran7hours.data.LearningDatabase

/** Pages containing persisted Paint strokes, queried from the existing LearningDatabase. */
@Composable
internal fun Q7HGraphicNotesDrawer(db: LearningDatabase, onOpenGraphic: (Int) -> Unit) {
    var refresh by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
            var graphicPages by remember(db, refresh) { mutableStateOf<List<Pair<Int,Int>>?>(null) }
            var loadError by remember(db, refresh) { mutableStateOf<String?>(null) }
            LaunchedEffect(db, refresh) {
                try { graphicPages = withContext(Dispatchers.IO) { db.graphicPageCounts() } }
                catch (cancel: kotlinx.coroutines.CancellationException) { throw cancel }
                catch (failure: Exception) { loadError = failure.localizedMessage ?: "Не удалось загрузить заметки" }
            }
            Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                Text("Страницы с пометками: ${graphicPages?.size ?: "…"}",
                    modifier=Modifier.weight(1f),style=MaterialTheme.typography.titleSmall)
                IconButton(onClick={refresh++}){
                    Icon(Icons.Default.Refresh,"Обновить список")
                }
            }
            if (loadError != null) {
                Text(loadError.orEmpty(), Modifier.padding(16.dp), color=MaterialTheme.colorScheme.error)
                TextButton(onClick={refresh++}) { Text("Повторить") }
            } else if (graphicPages == null) {
                Q7HDrawerLoading("Загрузка графических заметок…", Modifier.weight(1f))
            } else if (graphicPages!!.isEmpty()) {
                Text("Графических пометок пока нет.",modifier=Modifier.padding(16.dp),
                    color=MaterialTheme.colorScheme.onSurfaceVariant)
            } else LazyColumn(contentPadding=PaddingValues(12.dp),
                verticalArrangement=Arrangement.spacedBy(7.dp)) {
                items(graphicPages!!,key={it.first}) { (page,count) ->
                    Surface(onClick={onOpenGraphic(page)},shape=MaterialTheme.shapes.medium,
                        color=MaterialTheme.colorScheme.surfaceVariant,modifier=Modifier.fillMaxWidth()){
                        Row(Modifier.fillMaxWidth().padding(12.dp),verticalAlignment=Alignment.CenterVertically){
                            Icon(Icons.Default.Brush,"Графические пометки")
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)){
                                Text("Страница $page",style=MaterialTheme.typography.titleSmall)
                                Text("Штрихов: $count",style=MaterialTheme.typography.labelSmall)
                            }
                            Icon(Icons.Default.ChevronRight,"Открыть")
                        }
                    }
                }
            }
    }
}
