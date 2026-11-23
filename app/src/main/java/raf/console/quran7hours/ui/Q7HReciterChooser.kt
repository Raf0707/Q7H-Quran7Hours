package raf.console.quran7hours.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import raf.console.quran7hours.media.Reciter

/** A virtualized voice chooser. Never compose all 43 DropdownMenuItems at once. */
@Composable
internal fun Q7HReciterChooser(
    visible: Boolean,
    reciters: List<Reciter>,
    selected: String,
    error: String,
    personMode: Boolean,
    onPerson: () -> Unit,
    onSelected: (Reciter) -> Unit,
    onDismiss: () -> Unit
) {
    if (!visible) return
    var search by remember { mutableStateOf("") }
    val filtered = remember(reciters, search) {
        reciters.filter { search.isBlank() ||
            it.title.contains(search, ignoreCase = true) ||
            it.repository.contains(search, ignoreCase = true) }
    }
    val availableHeight = (LocalConfiguration.current.screenHeightDp - 128).coerceAtLeast(220).dp
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Выберите чтеца", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(value = search, onValueChange = { search = it },
                    singleLine = true, label = { Text("Поиск чтеца") },
                    modifier = Modifier.fillMaxWidth())
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = availableHeight),
                    contentPadding = PaddingValues(bottom = 4.dp)
                ) {
                    if (personMode) item(key = "person_config") {
                        ListItem(
                            headlineContent = { Text("PERSON · участники и порядок") },
                            leadingContent = { Icon(Icons.Default.Edit, null) },
                            modifier = Modifier.clickable { onPerson() }
                        )
                        HorizontalDivider()
                    }
                    if (reciters.isEmpty()) item(key = "empty") {
                        Text(error.ifBlank { "Каталог чтецов пока недоступен" },
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(12.dp))
                    }
                    items(filtered, key = { it.repository }) { voice ->
                        ListItem(
                            headlineContent = { Text(voice.title) },
                            trailingContent = {
                                if (voice.repository == selected)
                                    Icon(Icons.Default.Check, "Выбран")
                            },
                            modifier = Modifier.clickable { onSelected(voice) }
                        )
                    }
                }
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                    Text("Закрыть")
                }
            }
        }
    }
}
