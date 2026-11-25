package raf.console.quran7hours.ui

import android.app.Activity
import android.Manifest
import android.os.Build
import android.content.pm.PackageManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import raf.console.quran7hours.data.Q7HResourceInstallWorker
import androidx.work.WorkManager
import androidx.work.WorkInfo
import kotlinx.coroutines.delay
import raf.console.quran7hours.data.AssetPackManager
import raf.console.quran7hours.data.Q7HBackupManager
import raf.console.quran7hours.data.Q7HBackupSchedule
import raf.console.quran7hours.data.Q7HReserveCopy
import java.util.Locale

/** Restore first, then download on IO. Reader and Media3 never start on incomplete resources. */
@Composable
fun AssetInstallGate(reader: @Composable () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val manager = remember(app) { AssetPackManager(app) }
    val flow = remember(app) { app.getSharedPreferences("q7h_install_flow", Context.MODE_PRIVATE) }
    var accepted by remember { mutableStateOf(flow.getBoolean("continue", false)) }
    var restoreError by remember { mutableStateOf(flow.getString("restore_error", "").orEmpty()) }
    var retry by remember { mutableIntStateOf(0) }
    // Fast O(1) startup: validated install marker + actual audio and manifest.
    // Full manifest integrity scan happened on installation, not at every opening.
    var ready by remember { mutableStateOf(Q7HResourceInstallWorker.complete(app)) }
    var checking by remember { mutableStateOf(!ready) }
    var progress by remember { mutableStateOf<AssetPackManager.Progress?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var importBusy by remember { mutableStateOf(false) }
    var importMessage by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()) { /* download also works if declined */ }
    LaunchedEffect(accepted, ready) {
        if (accepted && !ready && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED &&
            !flow.getBoolean("notifications_asked_v17", false)) {
            flow.edit().putBoolean("notifications_asked_v17",true).apply()
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val legacyPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (!granted) importMessage = "На Android 8–9 без доступа к хранилищу резервная копия не сможет обновляться в Загрузках."
    }
    val openBackup = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importBusy = true
            // Independent IO coroutine: the downloader can continue while the backup is checked.
            accepted = true
            flow.edit().putBoolean("continue",true).apply()
            scope.launch {
                try {
                    val count = withContext(Dispatchers.IO) { Q7HBackupManager.stageImport(app,uri) }
                    val canUpdate = Q7HReserveCopy.rememberWritableImport(app,uri)
                    if (!canUpdate) importMessage = "Для последующего обновления старого файла может потребоваться снова выбрать его в системном проводнике."
                    restoreError = ""
                    flow.edit().remove("restore_error").apply()
                    importMessage = "Проверено $count пользовательских файлов. Применяем копию до открытия баз данных…" +
                        if (canUpdate) "" else " Для последующего обновления прежнего файла может понадобиться повторный выбор."
                    (context as? Activity)?.recreate()
                } catch (failure: Exception) {
                    importMessage = "Не удалось восстановить копию: ${failure.localizedMessage}"
                } finally {importBusy = false}
            }
        }
    }

    // Installation is owned by WorkManager, not by this Compose screen. It runs
    // while Activity is stopped, and resumes .part transfers after process death.
    LaunchedEffect(accepted, retry) {
        if (ready) return@LaunchedEffect
        checking = true
        error = null
        val alreadyInstalled = withContext(Dispatchers.IO) { manager.ready() }
        if (alreadyInstalled) {
            // One-time migration for installs created before the fast-ready marker.
            // Never compact resources while the reading UI holds open files.
            try { withContext(Dispatchers.IO) {
                manager.compactAndCleanup { p -> progress = p }
            } } catch (failure: Exception) {
                if (failure is kotlinx.coroutines.CancellationException) throw failure
                android.util.Log.w("Q7HStorage", "Compaction postponed; originals retained", failure)
            }
            Q7HResourceInstallWorker.markReady(app)
            Q7HResourceInstallWorker.notifyRecoveredCompletion(app)
            ready = true
            checking = false
            return@LaunchedEffect
        }
        checking = false
        if (!accepted) return@LaunchedEffect
        if (retry > 0) Q7HResourceInstallWorker.retry(app)
        else Q7HResourceInstallWorker.enqueue(app)
        while (!ready) {
            val p = Q7HResourceInstallWorker.progress(app)
            if (p != null) progress = p
            if (Q7HResourceInstallWorker.complete(app)) {
                ready = true
                error = null
                break
            }
            val works = withContext(Dispatchers.IO) {
                WorkManager.getInstance(app).getWorkInfosForUniqueWork(
                    Q7HResourceInstallWorker.UNIQUE).get()
            }
            val failed = works.firstOrNull { it.state == WorkInfo.State.FAILED }
            if (failed != null) {
                error = failed.outputData.getString("error")
                    ?: p?.description ?: "Не удалось установить ресурсы"
                break
            }
            delay(1100L)
        }
    }

    LaunchedEffect(ready, importBusy, restoreError) {
        if (ready && !checking && !importBusy && restoreError.isEmpty() &&
            !Q7HBackupManager.hasPendingImport(app) && !Q7HBackupManager.hasUnfinishedRollback(app)) {
            flow.edit().putBoolean("user_data_ready",true).apply()
            Q7HBackupSchedule.refresh(app)
            Q7HBackupSchedule.startWatching(app)
        }
    }
    if (ready && !checking && !importBusy && restoreError.isEmpty() &&
            !Q7HBackupManager.hasPendingImport(app) && !Q7HBackupManager.hasUnfinishedRollback(app)) {reader();return}
    MaterialTheme {
        Surface(Modifier.fillMaxSize(),color=MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Spacer(Modifier.height(14.dp))
                Icon(Icons.Default.CloudDownload,null,modifier=Modifier.size(44.dp),
                    tint=MaterialTheme.colorScheme.primary)
                Text("Quran7Hours · подготовка ресурсов",style=MaterialTheme.typography.headlineSmall,
                    textAlign=TextAlign.Center)
                Text("Перед первым чтением необходимо установить проверенные страницы Мусхафа, " +
                    "шрифты, словарь, тафсир и семичасовое аудио. После установки они доступны офлайн.",
                    style=MaterialTheme.typography.bodyMedium,textAlign=TextAlign.Center)
                HorizontalDivider()
                Text("Восстановление пользовательских данных",style=MaterialTheme.typography.titleMedium)
                if (restoreError.isNotBlank()) {
                    Text("ВНИМАНИЕ: восстановление не завершилось: $restoreError",
                        color=MaterialTheme.colorScheme.error,textAlign=TextAlign.Center)
                    Text("Исходный файл reserve_copy.json не удалён. Выберите его повторно или начните без восстановления.",
                        style=MaterialTheme.typography.bodySmall,textAlign=TextAlign.Center)
                    if (Q7HBackupManager.hasUnfinishedRollback(app)) {
                        Text("Сохранён журнал незавершённого отката. Не очищайте данные приложения; перезапустите его и проверьте восстановление.",
                            color=MaterialTheme.colorScheme.error,textAlign=TextAlign.Center)
                    } else OutlinedButton(onClick={
                        flow.edit().remove("restore_error").apply()
                        restoreError = ""
                    }) {Text("Продолжить без восстановления")}
                }
                Text("Удалили приложение или очистили его данные? Ваша резервная копия находится по пути:",
                    textAlign=TextAlign.Center)
                Text(Q7HReserveCopy.publicPath(),style=MaterialTheme.typography.bodyMedium,
                    color=MaterialTheme.colorScheme.primary,textAlign=TextAlign.Center)
                Text("Выберите reserve_copy.json через системный проводник перед чтением: " +
                    "вернутся настройки, страничные и аятные закладки, текстовые и графические пометки. " +
                    "Восстановление выполняется отдельно от скачивания пакетов.",
                    style=MaterialTheme.typography.bodySmall,textAlign=TextAlign.Center)
                OutlinedButton(onClick={openBackup.launch(arrayOf("application/json","application/zip","*/*"))},
                    enabled=!importBusy) {Text("Загрузить резервную копию")}
                if (importBusy) {CircularProgressIndicator();Text("Проверяем резервную копию…")}
                if (importMessage.isNotBlank()) Text(importMessage,textAlign=TextAlign.Center,
                    color=if (importMessage.startsWith("Не удалось")) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.primary)
                if (Build.VERSION.SDK_INT < 29 &&
                    context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
                    Text("Android 8–9: необходимо разрешение на запись в общие Загрузки/Q7H.",
                        color=MaterialTheme.colorScheme.error,textAlign=TextAlign.Center)
                    OutlinedButton(onClick={legacyPermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)}) {
                        Text("Разрешить резервное копирование")
                    }
                }
                if (accepted && Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED) {
                    Text("Загрузка работает и без разрешения, но Android не покажет её прогресс " +
                        "и сообщение о завершении в шторке уведомлений.",
                        style=MaterialTheme.typography.bodySmall,
                        color=MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign=TextAlign.Center)
                    OutlinedButton(onClick = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, app.packageName)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        app.startActivity(intent)
                    }) { Text("Разрешить уведомления") }
                }
                HorizontalDivider()
                if (!accepted) {
                    Text("Если резервной копии нет, можно начать установку без восстановления.",
                        style=MaterialTheme.typography.bodySmall,textAlign=TextAlign.Center)
                    Button(onClick={flow.edit().putBoolean("continue",true).apply();accepted=true}) {
                        Text("Скачать ресурсы без восстановления")
                    }
                } else if(checking) {
                    CircularProgressIndicator()
                    Text(if (progress?.state == "COMPACT")
                        progress?.description.orEmpty() else "Проверяем уже установленные данные…")
                } else if(error!=null) {
                    Text(error.orEmpty(),color=MaterialTheme.colorScheme.error,textAlign=TextAlign.Center)
                    Button(onClick={retry++}) {Text("Продолжить загрузку")}
                } else {
                    val p=progress
                    if (p==null) {CircularProgressIndicator();Text("Подключение к GitHub Releases…")}
                    else {
                        Text("Установлено ${p.installed} из ${p.packCount} пакетов",
                            style=MaterialTheme.typography.titleMedium)
                        Text(when (p.state) {
                            "COMPACT" -> "Оптимизируем хранение ресурсов"
                            "ASSEMBLE" -> "Собираем и проверяем MP3"
                            "EXTRACT" -> "Скачивание и распаковка"
                            "DOWNLOAD" -> "Скачивание и проверка"
                            else -> "Подготовка"
                        })
                        LinearProgressIndicator(progress={if(p.expectedBytes>0)
                            (p.bytes.toFloat()/p.expectedBytes).coerceIn(0f,1f) else 0f},
                            modifier=Modifier.fillMaxWidth())
                        Text("${mib(p.bytes)} / ${mib(p.expectedBytes)} МиБ",
                            style=MaterialTheme.typography.bodyMedium)
                        Text("Скорость: ${mib(p.transferBytesPerSecond)} МиБ/с · " +
                            "в работе загрузок ${p.activeDownloads}, распаковок ${p.activeExtracts}",
                            style=MaterialTheme.typography.bodySmall,textAlign=TextAlign.Center)
                        Text("Осталось: ${p.etaSeconds?.let(::timeText) ?: "вычисляем…"}",
                            style=MaterialTheme.typography.bodySmall)
                        if(p.description.isNotBlank()) Text(p.description)
                        Text("При закрытии приложения или потере сети скачанные части сохраняются. " +
                            "После восстановления сети загрузка продолжится с доступного места.",
                            style=MaterialTheme.typography.bodySmall,textAlign=TextAlign.Center)
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}
private fun mib(bytes: Long): String = String.format(Locale.ROOT,"%.1f",bytes/1048576.0)
private fun timeText(seconds: Long): String {
    val h=seconds/3600;val m=seconds%3600/60;val s=seconds%60
    return if(h>0) "${h} ч ${m} мин" else if(m>0) "${m} мин ${s} с" else "${s} с"
}
