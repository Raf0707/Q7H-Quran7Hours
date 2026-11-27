package raf.console.quran7hours.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import raf.console.quran7hours.data.Q7HReaderGesturePolicy
import raf.console.quran7hours.data.UserPreferences

internal object Q7HReaderActionLabels {
    val names = linkedMapOf(
        "menu" to "Меню быстрых действий", "toggle" to "Выделить / снять выделение",
        "select" to "Выделить аят", "bookmark" to "Выделить аят и добавить в закладки",
        "tafsir" to "Открыть аят в тафсире", "play" to "Воспроизвести аят",
        "tafsir_play" to "Открыть аят в тафсире и воспроизвести",
        "palette" to "Изменить цвет аята", "clear" to "Снять выделение",
        "settings" to "Настроить панель быстрых действий",
        "cover_word" to "Скрыть / открыть слово", "cover_ayah" to "Скрыть / открыть аят",
        "eraser" to "Активировать ластик", "drawing" to "Открыть графическую панель",
        "controls" to "Показать / скрыть основные кнопки", "navigation" to "Сменить режим навигации",
        "off" to "Выключено"
    ).apply { Q7HInkToolLabels.names.forEach { (id, name) -> put("tool:$id", "Инструмент: $name") } }
}

@Composable
internal fun Q7HReaderGestureSettings(prefs: UserPreferences) {
    // Observe the existing shared settings revision so choices update instantly.
    @Suppress("UNUSED_VARIABLE") val revision = prefs.inkSmartSettingsRevision
    Text("Жесты в Мусхафе", style=MaterialTheme.typography.titleMedium)
    Text("Одинарное касание показывает или скрывает навигацию. Остальные жесты можно назначать независимо.", style=MaterialTheme.typography.bodySmall)
    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Автоматически добавлять выделенные аяты в закладки")
            Text("После нового выделения двойным касанием открывается выбор цвета закладки. Само выделение сохраняется даже при отмене выбора.",style=MaterialTheme.typography.bodySmall)
        }
        Switch(checked=prefs.readerAutoBookmark,onCheckedChange={prefs.readerAutoBookmark=it})
    }
    Q7HReaderActionPicker("Двойное касание",prefs.readerDoubleAction){prefs.readerDoubleAction=it}
    Q7HReaderActionPicker("Тройное касание",prefs.readerTripleAction){prefs.readerTripleAction=it}
    Q7HReaderActionPicker("Долгое нажатие",prefs.readerLongAction){prefs.readerLongAction=it}
    Text("При обычной паре «выделение / палитра» двойное касание остаётся мгновенным. Для других действий и выбора закладки приложение кратко ждёт третьего касания, чтобы не выполнить два действия сразу.",style=MaterialTheme.typography.bodySmall)
    HorizontalDivider()
    Text("Дополнительное удержание по таймеру",style=MaterialTheme.typography.titleMedium)
    Q7HReaderActionPicker("Действие по истечении таймера",prefs.readerTimedGestureAction){prefs.readerTimedGestureAction=it}
    if(prefs.readerTimedGestureAction!="off") {
        val seconds=prefs.readerTimedGestureMs/1000f
        Text("Дополнительное удержание: ${"%.1f".format(seconds)} с")
        Slider(value=seconds,onValueChange={prefs.readerTimedGestureMs=(it*1000f).toLong()},valueRange=1.5f..10f,steps=16)
        Text("Таймер начинается после порога долгого нажатия. Отпустите палец до конца отсчёта — выполнится обычное долгое действие; удерживайте до конца — только действие таймера.",style=MaterialTheme.typography.bodySmall)
        Text("Положение индикатора")
        Row(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            listOf("left" to "Слева", "right" to "Справа", "top" to "Сверху").forEach { (id,label) ->
                FilterChip(selected=prefs.inkSmartCountdownSide==id,onClick={prefs.inkSmartCountdownSide=id},label={Text(label)})
            }
        }
    }
    Text("Карандаш, маркер, рамка и текст открывают графическую панель с выбранным инструментом. Сокрытие слова или аята и умное выделение выполняются непосредственно в точке жеста.",style=MaterialTheme.typography.bodySmall)
    OutlinedButton(onClick={
        prefs.readerDoubleAction="toggle";prefs.readerTripleAction="palette";prefs.readerLongAction="menu"
        prefs.readerTimedGestureAction="off";prefs.readerTimedGestureMs=2500L; prefs.readerAutoBookmark=false
    }) { Text("Восстановить жесты по умолчанию") }
}

@Composable
private fun Q7HReaderActionPicker(title:String, selected:String, onSelect:(String)->Unit) {
    var open by remember { mutableStateOf(false) }
    Text(title,style=MaterialTheme.typography.labelLarge)
    Box {
        OutlinedButton(onClick={open=true},modifier=Modifier.fillMaxWidth()) {
            Text(Q7HReaderActionLabels.names[selected] ?: selected,Modifier.weight(1f))
            Icon(Icons.Default.ArrowDropDown,null)
        }
        DropdownMenu(expanded=open,onDismissRequest={open=false},modifier=Modifier.heightIn(max=420.dp)) {
            Q7HReaderActionLabels.names.forEach { (id,name) ->
                DropdownMenuItem(text={Text(if(id==selected) "✓ $name" else name)},onClick={open=false;onSelect(id)})
            }
        }
    }
}

internal data class Q7HReaderActionMenu(val surah:Int,val ayah:Int,val highlighted:Boolean,val execute:(String)->Unit)

@Composable
internal fun Q7HReaderActionPopup(menu:Q7HReaderActionMenu,onDismiss:()->Unit) {
    AlertDialog(onDismissRequest=onDismiss,title={Text("Аят ${menu.surah}:${menu.ayah}")},text={
        Column(Modifier.fillMaxWidth().heightIn(max=440.dp).verticalScroll(rememberScrollState())) {
            Q7HReaderGesturePolicy.popupActions(menu.highlighted).forEach { action ->
                TextButton(onClick={onDismiss();menu.execute(action)},modifier=Modifier.fillMaxWidth()) {
                    Text(Q7HReaderActionLabels.names.getValue(action),modifier=Modifier.fillMaxWidth())
                }
            }
        }
    },confirmButton={TextButton(onClick=onDismiss){Text("Закрыть")}})
}
