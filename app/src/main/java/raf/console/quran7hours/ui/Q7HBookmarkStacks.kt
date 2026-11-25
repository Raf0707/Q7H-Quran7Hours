package raf.console.quran7hours.ui

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import raf.console.quran7hours.data.BookmarkType
import raf.console.quran7hours.data.q7hPrimaryBookmarkId
import raf.console.quran7hours.data.q7hOrderedBookmarkTypes
import raf.console.quran7hours.data.Q7HBackupSchedule

/** Store category IDs, not list indexes; independent of the bookmark records. */
internal object Q7HBookmarkPrimary {
    private val changes = mutableStateMapOf<String, Long>()
    private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("q7h_ayah_bookmarks_primary_v1", Context.MODE_PRIVATE)
    fun page(page: Int) = "page:$page"
    fun ayah(surah: Int, ayah: Int) = "ayah:$surah:$ayah"
    fun choose(context: Context, key: String, id: Long) {
        changes[key] = id
        prefs(context).edit().putLong(key,id).apply()
        Q7HBackupSchedule.requestSnapshot(context.applicationContext)
    }
    fun primary(context: Context, key: String, types: List<BookmarkType>): BookmarkType? {
        if (types.isEmpty()) return null
        val id = changes[key] ?: prefs(context).getLong(key, -1L)
        val chosen = q7hPrimaryBookmarkId(types.map { it.id }, id)
        return types.firstOrNull { it.id == chosen }
    }
}

/** The foreground icon is the primary mark; offset layers never enlarge the row. */
@Composable
internal fun Q7HBookmarkStack(types: List<BookmarkType>, primary: BookmarkType?, modifier: Modifier = Modifier) {
    if (primary == null) {
        Icon(Icons.Default.BookmarkBorder, "Закладка", modifier.size(24.dp))
        return
    }
    val layers = remember(types, primary) { (listOf(primary) + q7hOrderedBookmarkTypes(types).filter { it.id != primary.id }).take(3).asReversed() }
    // The Mushaf toolbar itself is RTL. The stack and its +N label are a fixed
    // visual unit and must look exactly like the verse-card icon in LTR.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(modifier.size(36.dp, 28.dp), contentAlignment = Alignment.Center) {
            layers.forEachIndexed { index, type ->
                val depth = layers.lastIndex - index
                Box(Modifier.offset(x = (depth * 5 - (layers.size - 1) * 2).dp, y = (-depth * 2).dp)
                    .size(24.dp), contentAlignment = Alignment.Center) {
                    LearningBookmarkIcon(type.icon, Color(type.color.toInt()), Modifier.size(24.dp))
                }
            }
            if (types.size > 3) Text("+${types.size - 3}", Modifier.align(Alignment.BottomEnd),
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Used in both drawer lists. All categories, including hidden stack layers, are selectable. */
@Composable
internal fun Q7HBookmarkPrimaryPicker(types: List<BookmarkType>, primaryKey: String) {
    val context = LocalContext.current
    val primary = Q7HBookmarkPrimary.primary(context, primaryKey, types)
    val orderedTypes = remember(types) { q7hOrderedBookmarkTypes(types) }
    var open by remember(primaryKey) { mutableStateOf(false) }
    IconButton(onClick = { open = true }) { Q7HBookmarkStack(types, primary) }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("Основная закладка") },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                itemsIndexed(orderedTypes, key = { _, type -> type.id }) { index, type ->
                    if (index == 0 || (orderedTypes[index - 1].icon == "bookmark" && type.icon != "bookmark")) {
                        if (index > 0) HorizontalDivider()
                        Text(if (type.icon == "bookmark") "Цветные закладки" else "Функциональные закладки",
                            Modifier.padding(horizontal = 8.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
                    }
                    Row(Modifier.fillMaxWidth().clickable {
                        Q7HBookmarkPrimary.choose(context, primaryKey, type.id); open = false
                    }.padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = primary?.id == type.id, onClick = {
                            Q7HBookmarkPrimary.choose(context, primaryKey, type.id); open = false
                        })
                        LearningBookmarkIcon(type.icon, Color(type.color.toInt()), Modifier.size(24.dp))
                        Spacer(Modifier.width(8.dp)); Text(type.name, Modifier.weight(1f))
                    }
                }
                if (types.isEmpty()) item { Text("Нет назначенных категорий") }
            }
        }, confirmButton = { TextButton(onClick = { open = false }) { Text("Закрыть") } })
}

@Composable
internal fun Q7HBookmarkFilter(types: List<BookmarkType>, selected: Set<Long>, onSelected: (Set<Long>) -> Unit,
    descending: Boolean, onDescending: (Boolean) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(emptySet<Long>()) }
    val orderedTypes = remember(types) { q7hOrderedBookmarkTypes(types) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { draft = selected; open = true }, modifier = Modifier.weight(1f)) {
            Icon(Icons.Default.FilterList, null); Spacer(Modifier.width(6.dp))
            Text(if (selected.isEmpty()) "Все закладки" else "Категории: ${selected.size}", maxLines = 1)
        }
        IconButton(onClick = { onDescending(!descending) }) {
            Icon(if (descending) Icons.Default.ArrowDownward else Icons.Default.ArrowUpward,
                if (descending) "По убыванию; изменить" else "По возрастанию; изменить")
        }
    }
    if (open) AlertDialog(onDismissRequest = { open = false }, title = { Text("Выбор закладок") },
        text = {
            Column {
                Text("Показывать записи хотя бы с одной выбранной категорией.", style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.fillMaxWidth().heightIn(max = 350.dp)) {
                    itemsIndexed(orderedTypes, key = { _, type -> type.id }) { index, type ->
                    if (index == 0 || (orderedTypes[index - 1].icon == "bookmark" && type.icon != "bookmark")) {
                        if (index > 0) HorizontalDivider()
                        Text(if (type.icon == "bookmark") "Цветные закладки" else "Функциональные закладки",
                            Modifier.padding(horizontal = 8.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge)
                    }
                        val toggle = { draft = if (type.id in draft) draft - type.id else draft + type.id }
                        Row(Modifier.fillMaxWidth().clickable { toggle() }, verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = type.id in draft, onCheckedChange = { toggle() })
                            LearningBookmarkIcon(type.icon, Color(type.color.toInt()), Modifier.size(24.dp))
                            Spacer(Modifier.width(8.dp)); Text(type.name, Modifier.weight(1f))
                        }
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { onSelected(draft); open = false }) { Text("Применить") } },
        dismissButton = { TextButton(onClick = { onSelected(emptySet()); open = false }) { Text("Все закладки") } })
}
