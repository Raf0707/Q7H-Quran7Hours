package raf.console.quran7hours.data

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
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

/** WorkManager owns the transfer across Activity destruction, backgrounding and process death. */
class Q7HResourceInstallWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    companion object {
        const val UNIQUE = "q7h_assets_v3_foreground_download"
        private const val CHANNEL = "q7h_asset_install_v3"
        private const val ID = 7143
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
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel(
            CHANNEL, "Ресурсы Quran7Hours", NotificationManager.IMPORTANCE_LOW))
    }
    private fun notification(title: String, message: String, progress: Int? = null): Notification {
        channel()
        val intent = Intent(applicationContext, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pending = PendingIntent.getActivity(applicationContext, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(raf.console.quran7hours.R.drawable.ic_quran)
            .setContentTitle(title).setContentText(message)
            .setOnlyAlertOnce(true).setContentIntent(pending)
            .setOngoing(progress != null).setAutoCancel(progress == null)
            .apply { if (progress != null) setProgress(100, progress.coerceIn(0,100), false) }
            .build()
    }
    private fun foreground(title: String, msg: String, progress: Int?): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(ID,
            notification(title, msg, progress), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        else ForegroundInfo(ID, notification(title, msg, progress))
    private fun canNotify(): Boolean = Build.VERSION.SDK_INT < 33 ||
        applicationContext.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    override suspend fun doWork(): Result {
        if (complete(applicationContext)) return Result.success()
        try {
            setForeground(foreground("Quran7Hours — установка ресурсов",
                "Скачивание продолжится в фоне", 0))
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            prefs(applicationContext).edit().putString("state", "ERROR")
                .putString("message", "Android не разрешил фоновую передачу: ${e.localizedMessage}").apply()
            return if (runAttemptCount < 3) Result.retry()
                else Result.failure(workDataOf("error" to "Не удалось запустить фоновую передачу ресурсов"))
        }
        val manager = AssetPackManager(applicationContext)
        var lastNotice = 0L
        try {
            if (!manager.ready()) {
                manager.install { p ->
                    prefs(applicationContext).edit()
                        .putString("state",p.state).putLong("bytes",p.bytes)
                        .putLong("total",p.expectedBytes).putInt("installed",p.installed)
                        .putInt("count",p.packCount).putInt("network",p.activeDownloads)
                        .putInt("extract",p.activeExtracts).putLong("rate",p.transferBytesPerSecond)
                        .putLong("eta",p.etaSeconds ?: -1L).putString("message",p.description).apply()
                    val now = System.currentTimeMillis()
                    if (canNotify() && now - lastNotice > 3000L) {
                        lastNotice = now
                        val percent = if (p.expectedBytes > 0L)
                            (100L * p.bytes / p.expectedBytes).toInt() else 0
                        nm.notify(ID, notification("Quran7Hours — загрузка ($percent%)",
                            p.description.ifBlank { "Загрузка и проверка пакетов" }, percent))
                    }
                }
            }
            if (!manager.ready()) throw IOException("Пакеты не прошли проверку")
            // Install is complete; compaction is best effort and may need additional space.
            try { manager.compactAndCleanup { p ->
                prefs(applicationContext).edit().putString("state",p.state)
                    .putString("message",p.description).apply()
            } } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("Q7HInstall", "Compaction deferred", e)
            }
            markReady(applicationContext)
            prefs(applicationContext).edit().putString("state","READY").apply()
            nm.cancel(ID)
            if (canNotify()) nm.notify(ID+1, notification("Quran7Hours готов",
                "Все ресурсы установлены. Можно продолжить чтение."))
            return Result.success()
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            android.util.Log.e("Q7HInstall", "Download incomplete", e)
            prefs(applicationContext).edit().putString("state","ERROR")
                .putString("message", e.localizedMessage ?: "Ошибка загрузки").apply()
            val permanent = e.message.orEmpty().contains("HTTP 404") ||
                e.message.orEmpty().contains("HTTP 401") ||
                e.message.orEmpty().contains("SHA-256 манифеста")
            return if (!permanent && runAttemptCount < 4) Result.retry()
                else Result.failure(workDataOf("error" to (e.localizedMessage ?: "Ошибка загрузки")))
        }
    }
}
