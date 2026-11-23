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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import raf.console.quran7hours.media.Reciter

/** Lightweight reciter picker; only visible rows are composed. No network/database IO. */
@Composable
internal fun Q7HFastReciterPicker(
    expanded: Boolean,
    reciters: List<Reciter>,
    error: String,
    selectedRepository: String,
    personMode: Boolean,
    onDismiss: () -> Unit,
    onPersonEditor: () -> Unit,
    onSelect: (Reciter) -> Unit
) {
    if (!expanded) return
    var search by remember { mutableStateOf("") }
    val visible = remember(reciters, search) {
        if (search.isBlank()) reciters else reciters.filter {
            it.title.contains(search, ignoreCase = true) ||
                it.repository.contains(search, ignoreCase = true)
        }
    }
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 5.dp
        ) {
            Column(Modifier.padding(vertical = 12.dp)) {
                Text("Выберите чтеца", style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp))
                if (personMode) {
                    TextButton(onClick = onPersonEditor,
                        modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Edit, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("PERSON · участники и порядок")
                    }
                    HorizontalDivider()
                }
                if (reciters.isEmpty()) {
                    Text(error.ifBlank { "Чтецы загружаются" },
                        modifier = Modifier.padding(18.dp))
                } else {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                        singleLine = true,
                        label = { Text("Поиск") }
                    )
                    LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 370.dp)) {
                        items(visible, key = { "${it.repository}/${it.branch}" }) { voice ->
                            Row(
                                modifier = Modifier.fillMaxWidth()
                                    .clickable { onSelect(voice) }
                                    .heightIn(min = 50.dp)
                                    .padding(horizontal = 18.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(voice.title, modifier = Modifier.weight(1f),
                                    style = MaterialTheme.typography.bodyMedium)
                                if (voice.repository == selectedRepository) {
                                    Icon(Icons.Default.Check, contentDescription = "Выбран")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
