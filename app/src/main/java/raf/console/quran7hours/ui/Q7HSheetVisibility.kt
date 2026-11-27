package raf.console.quran7hours.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.util.WeakHashMap

internal class Q7HSheetVisibilityPreferences(context: Context) {
    private val p=context.applicationContext.getSharedPreferences("q7h_reader_sections",Context.MODE_PRIVATE)
    var value by mutableStateOf(Q7HVisibleSections(
        audio=p.getBoolean("audio",true),tafsir=p.getBoolean("tafsir",true),
        hafiz=p.getBoolean("hafiz",true),tajweed=p.getBoolean("tajweed",true)))
        private set
    var order by mutableStateOf(Q7HSheetPolicy.order(p.getString("section_order", null)))
        private set
    // null means reopen the last section, not a hardcoded default.
    var fixedSection by mutableStateOf(SheetSection.entries.firstOrNull {
        it.name==p.getString("fixed_section", null)
    })
        private set
    fun visibleOrder(): List<SheetSection> = Q7HSheetPolicy.visible(order,value)
    fun openingSection(last: SheetSection): SheetSection =
        Q7HSheetPolicy.opening(last,fixedSection,order,value)
    fun setOpening(section: SheetSection?) {
        fixedSection=section
        p.edit().putString("fixed_section",section?.name).apply()
    }
    fun move(index:Int,delta:Int) {
        val other=index+delta
        if(index !in order.indices || other !in order.indices) return
        val next=order.toMutableList()
        val old=next[index];next[index]=next[other];next[other]=old
        order=next.toList()
        p.edit().putString("section_order",order.joinToString(","){it.name}).apply()
    }
    fun resetOrder() {
        order=SheetSection.entries.toList()
        p.edit().remove("section_order").apply()
    }
    fun set(section: SheetSection, visible:Boolean) {
        value=when(section) {
            SheetSection.AUDIO -> value.copy(audio=visible)
            SheetSection.TAFSIR -> value.copy(tafsir=visible)
            SheetSection.HAFIZ -> value.copy(hafiz=visible)
            SheetSection.TAJWEED -> value.copy(tajweed=visible)
            SheetSection.SETTINGS -> value
        }
        p.edit().putBoolean("audio",value.audio).putBoolean("tafsir",value.tafsir)
            .putBoolean("hafiz",value.hafiz).putBoolean("tajweed",value.tajweed).apply()
        if(fixedSection?.let { !value.includes(it) }==true) setOpening(null)
    }
}

internal object SharedQ7HSheetVisibility {
    private val instances=WeakHashMap<Context,Q7HSheetVisibilityPreferences>()
    fun get(context:Context):Q7HSheetVisibilityPreferences=synchronized(instances){
        val app=context.applicationContext
        instances.getOrPut(app){Q7HSheetVisibilityPreferences(app)}
    }
}

@Composable
internal fun Q7HTajweedSectionSettings() {
    val context=LocalContext.current
    val state=remember(context.applicationContext){SharedQ7HSheetVisibility.get(context)}
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        Column(Modifier.weight(1f)) {
            Text("Показывать раздел «Таджвид»")
            Text("Правила, цвета и знаки остановки с примерами из Корана.",style=MaterialTheme.typography.bodySmall)
        }
        Switch(checked=state.value.tajweed,onCheckedChange={state.set(SheetSection.TAJWEED,it)})
    }
    Text("Порядок разделов и способ открытия панели можно изменить в разделе «Панели и навигация».",
        style=MaterialTheme.typography.bodySmall)
}

@Composable
internal fun Q7HSheetVisibilitySettings() {
    val context=LocalContext.current
    val state=remember(context.applicationContext){SharedQ7HSheetVisibility.get(context)}
    Text("Разделы выдвижной панели",style=MaterialTheme.typography.titleMedium)
    Text("Включайте нужные разделы и меняйте их порядок стрелками.",style=MaterialTheme.typography.bodySmall)
    state.order.forEachIndexed { index,section ->
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            Checkbox(checked=state.value.includes(section),enabled=section!=SheetSection.SETTINGS,
                onCheckedChange={state.set(section,it)})
            Column(Modifier.weight(1f)) {
                Text(section.title())
                if(section==SheetSection.SETTINGS) Text("Всегда доступны",style=MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick={state.move(index,-1)},enabled=index>0){Icon(Icons.Default.ArrowUpward,"Переместить раньше")}
            IconButton(onClick={state.move(index,1)},enabled=index<state.order.lastIndex){Icon(Icons.Default.ArrowDownward,"Переместить позже")}
        }
    }
    TextButton(onClick=state::resetOrder){Text("Восстановить порядок разделов")}
    HorizontalDivider()
    Text("При открытии панели",style=MaterialTheme.typography.titleMedium)
    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
        RadioButton(selected=state.fixedSection==null,onClick={state.setOpening(null)})
        Text("Открывать последний выбранный раздел")
    }
    Text("Всегда открывать определённый раздел:",style=MaterialTheme.typography.bodySmall)
    state.visibleOrder().forEach { section ->
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically){
            RadioButton(selected=state.fixedSection==section,onClick={state.setOpening(section)})
            Text(section.title())
        }
    }
    Text("Если фиксированный раздел скрыт, включится режим последнего раздела. Если последний раздел скрыт, откроется первый доступный.",style=MaterialTheme.typography.bodySmall)
}
