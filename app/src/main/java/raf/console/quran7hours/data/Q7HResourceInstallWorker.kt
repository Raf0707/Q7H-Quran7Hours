package raf.console.quran7hours.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.os.SystemClock
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Constraints
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import androidx.work.workDataOf
import raf.console.quran7hours.ui.MainActivity
import java.io.File
import java.io.IOException
import java.util.Locale

/** WorkManager owns the transfer across Activity destruction, backgrounding and process death. */
class Q7HResourceInstallWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        const val UNIQUE = "q7h_assets_v3_foreground_download"
        private const val CHANNEL = "q7h_asset_install_v3"
        private const val RESULT_CHANNEL = "q7h_asset_install_result_v1"
        private const val ID = 7143
        private const val COMPLETE_ID = ID + 1
        private const val FAILURE_ID = ID + 2
        private const val KEY = "q7h_resource_worker_v17"
        private fun prefs(context: Context) = context.getSharedPreferences(KEY, Context.MODE_PRIVATE)
        fun complete(context: Context): Boolean {
            if (!prefs(context).getBoolean("ready", false)) return false
            val mp3 = AssetPackManager.audioFile(context)
            val root = AssetPackManager.storageRoot(context)
            val manifest = File(root.parentFile, ".q7h_manifest_v3.json")
            // Constant-time sentinel; full SHA/manifest scan occurs during installation.
            return mp3.isFile && mp3.length() > 10_000_000L &&
                manifest.isFile && File(root, ".q7h_complete/audio.ok").isFile
        }
        fun markReady(context: Context) { prefs(context).edit().putBoolean("ready", true).commit() }

        /** Recovery path: the assets were verified before the worker could write its ready flag. */
        fun notifyRecoveredCompletion(context: Context) {
            if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
                NotificationChannel(RESULT_CHANNEL, "Завершение загрузки Quran7Hours", NotificationManager.IMPORTANCE_DEFAULT))
            val intent = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val pending = PendingIntent.getActivity(context, 0, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            try {
                manager.notify(COMPLETE_ID, NotificationCompat.Builder(context, RESULT_CHANNEL)
                    .setSmallIcon(raf.console.quran7hours.R.drawable.ic_quran)
                    .setContentTitle("Quran7Hours — ресурсы готовы")
                    .setContentText("Установка завершена. Можно читать Коран офлайн.")
                    .setContentIntent(pending).setAutoCancel(true)
                    .setCategory(NotificationCompat.CATEGORY_STATUS).build())
            } catch (e: RuntimeException) {
                // A notification restriction must never turn a verified install into a retry.
                android.util.Log.w("Q7HInstall", "Completion notification unavailable", e)
            }
        }
        fun progress(context: Context): AssetPackManager.Progress? {
            val p = prefs(context)
            if (!p.contains("total")) return null
            return AssetPackManager.Progress(
                p.getString("state", "DOWNLOAD").orEmpty(), p.getLong("bytes", 0),
                p.getLong("total", 0), p.getInt("installed", 0), p.getInt("count", 0),
                p.getInt("network", 0), p.getInt("extract", 0), p.getLong("rate", 0),
                p.getString("message", "").orEmpty(), p.getLong("eta", -1).takeIf { it >= 0 }
            )
        }
        fun enqueue(context: Context) {
            if (complete(context)) return
            val request = OneTimeWorkRequestBuilder<Q7HResourceInstallWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE, ExistingWorkPolicy.KEEP, request)
        }
        fun retry(context: Context) {
            if (complete(context)) return
            val request = OneTimeWorkRequestBuilder<Q7HResourceInstallWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE, ExistingWorkPolicy.REPLACE, request)
        }
    }

    private val nm = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
    private fun channel() {
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(
                CHANNEL, "Скачивание ресурсов Quran7Hours", NotificationManager.IMPORTANCE_LOW))
            nm.createNotificationChannel(NotificationChannel(
                RESULT_CHANNEL, "Завершение загрузки Quran7Hours", NotificationManager.IMPORTANCE_DEFAULT))
        }
    }

    private fun openApp(): PendingIntent {
        val intent = Intent(applicationContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(applicationContext, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun notification(title: String, message: String, progress: Int? = null,
                             indeterminate: Boolean = false): Notification {
        channel()
        return NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(raf.console.quran7hours.R.drawable.ic_quran)
            .setContentTitle(title).setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOnlyAlertOnce(true).setContentIntent(openApp())
            .setOngoing(true).setPriority(NotificationCompat.PRIORITY_LOW)
            .apply {
                if (indeterminate) setProgress(0, 0, true)
                else if (progress != null) setProgress(100, progress.coerceIn(0, 100), false)
            }
            .build()
    }

    private fun foreground(title: String, msg: String, progress: Int? = null,
                           indeterminate: Boolean = false): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(ID,
            notification(title, msg, progress, indeterminate), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(ID, notification(title, msg, progress, indeterminate))

    private fun canNotify(): Boolean = Build.VERSION.SDK_INT < 33 ||
        applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Download percentage concerns the ZIP transfer; assembling and optimizing have separate stages. */
    private fun progressLabel(p: AssetPackManager.Progress): Triple<String, String, Int?> {
        if (p.state == "COMPACT") return Triple(
            "Quran7Hours — оптимизация ресурсов",
            "Архив ${p.installed.coerceAtMost(p.packCount)} из ${p.packCount}. ${p.description}", null)
        if (p.state == "ASSEMBLE") return Triple(
            "Quran7Hours — соединение аудио",
            "Соединяем 7 частей MP3 и проверяем целостность", null)
        if (p.state == "READY") return Triple(
            "Quran7Hours — завершаем установку",
            "Скачивание проверено. Подготавливаем ресурсы к чтению", null)
        val percent = if (p.expectedBytes > 0) ((p.bytes.coerceAtLeast(0) * 100L) /
            p.expectedBytes).coerceIn(0, 100).toInt() else null
        val amount = if (p.expectedBytes > 0L) {
            val downloaded = String.format(Locale.ROOT, "%.1f", p.bytes / 1048576.0)
            val total = String.format(Locale.ROOT, "%.1f", p.expectedBytes / 1048576.0)
            "$downloaded / $total МиБ"
        } else "Подключаемся к серверу…"
        val status = if (p.state == "EXTRACT") "Распаковка и проверка" else "Скачивание"
        return Triple("Quran7Hours — $status" + (percent?.let { " ($it%)" } ?: ""),
            "$amount · готово пакетов ${p.installed}/${p.packCount}", percent)
    }

    /** Rate-limit disk writes and OS notifications independently of download buffer speed. */
    private val progressLock = Any()
    private var lastStoredAt = 0L
    private var lastShownAt = 0L
    private var lastStage = ""

    private fun publishProgress(p: AssetPackManager.Progress) {
        val now = SystemClock.elapsedRealtime()
        synchronized(progressLock) {
            val stageChanged = lastStage != p.state
            val record = stageChanged || now - lastStoredAt >= 1100L
            val show = stageChanged || now - lastShownAt >= 2400L
            if (record) {
                prefs(applicationContext).edit()
                    .putString("state", p.state).putLong("bytes", p.bytes)
                    .putLong("total", p.expectedBytes).putInt("installed", p.installed)
                    .putInt("count", p.packCount).putInt("network", p.activeDownloads)
                    .putInt("extract", p.activeExtracts).putLong("rate", p.transferBytesPerSecond)
                    .putLong("eta", p.etaSeconds ?: -1L).putString("message", p.description)
                    .apply()
                lastStoredAt = now
            }
            if (show && canNotify()) {
                val (title, message, percent) = progressLabel(p)
                try {
                    nm.notify(ID, notification(title, message, percent, percent == null))
                } catch (failure: Exception) {
                    android.util.Log.w("Q7HInstall", "Progress notification unavailable", failure)
                }
                lastShownAt = now
            }
            lastStage = p.state
        }
    }

    private fun notifyFailure(message: String) {
        if (!canNotify()) return
        channel()
        try {
            nm.notify(FAILURE_ID, NotificationCompat.Builder(applicationContext, RESULT_CHANNEL)
                .setSmallIcon(raf.console.quran7hours.R.drawable.ic_quran)
                .setContentTitle("Quran7Hours — загрузка не завершена")
                .setContentText(message).setContentIntent(openApp()).setAutoCancel(true)
                .setCategory(NotificationCompat.CATEGORY_ERROR).build())
        } catch (e: RuntimeException) {
            android.util.Log.w("Q7HInstall", "Failure notification unavailable", e)
        }
    }

    override suspend fun doWork(): Result {
        if (complete(applicationContext)) return Result.success()
        try {
            setForeground(foreground("Quran7Hours — установка ресурсов",
                "Скачивание продолжится при сворачивании приложения", indeterminate = true))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            prefs(applicationContext).edit().putString("state", "ERROR")
                .putString("message", "Android не разрешил фоновую передачу: ${e.localizedMessage}").apply()
            if (runAttemptCount >= 3) notifyFailure("Не удалось запустить фоновую загрузку")
            return if (runAttemptCount < 3) Result.retry()
                else Result.failure(workDataOf("error" to "Не удалось запустить фоновую передачу ресурсов"))
        }
        val manager = AssetPackManager(applicationContext)
        try {
            if (!manager.ready()) {
                manager.install(::publishProgress)
            }
            if (!manager.ready()) throw IOException("Пакеты не прошли проверку")
            // Install is complete; compaction is best effort and may need additional space.
            try { manager.compactAndCleanup(::publishProgress) } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("Q7HInstall", "Compaction deferred", e)
            }
            markReady(applicationContext)
            prefs(applicationContext).edit().putString("state","READY").apply()
            // WorkManager owns the active foreground notification until this Worker ends.
            // The separate result notification remains in the shade after completion.
            notifyRecoveredCompletion(applicationContext)
            return Result.success()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            android.util.Log.e("Q7HInstall", "Download incomplete", e)
            prefs(applicationContext).edit().putString("state","ERROR")
                .putString("message", e.localizedMessage ?: "Ошибка загрузки").apply()
            val permanent = e.message.orEmpty().contains("HTTP 404") ||
                e.message.orEmpty().contains("HTTP 401") ||
                e.message.orEmpty().contains("SHA-256 манифеста")
            if (permanent || runAttemptCount >= 4)
                notifyFailure(e.localizedMessage ?: "Откройте приложение для продолжения загрузки")
            return if (!permanent && runAttemptCount < 4) Result.retry()
                else Result.failure(workDataOf("error" to (e.localizedMessage ?: "Ошибка загрузки")))
        }
    }
}
