package raf.console.quran7hours.data

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.workDataOf
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/** Settings live in SharedPreferences and are therefore included in user backup snapshots. */
internal object Q7HBackupSchedule {
    const val SETTINGS = "q7h_automatic_backup_v2"
    private const val PERIODIC = "q7h_periodic_user_backup_v2"
    private const val INITIAL = "q7h_initial_user_backup_v2"
    private const val CHANGES = "q7h_user_data_changed_v2"
    private val watched = mutableListOf<Pair<SharedPreferences,SharedPreferences.OnSharedPreferenceChangeListener>>()
    private var observing = false
    private val enqueueScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val requestLock = Any()
    private var enqueueJob: Job? = null
    private val changeRevision = AtomicLong(0L)
    internal fun revision(): Long = changeRevision.get()

    internal fun ensureFollowup(context: Context) {
        val request = OneTimeWorkRequestBuilder<Q7HBackupWorker>()
            .setInputData(workDataOf("reason" to "change"))
            .setInitialDelay(2, TimeUnit.SECONDS)
            .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build())
            .build()
        // A mutation that happened DURING the snapshot must not be lost by
        // KEEP semantics. Chain a second backup after the running worker.
        WorkManager.getInstance(context.applicationContext)
            .enqueueUniqueWork(CHANGES, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    /** Installs strong references to listeners AFTER the entry-stage restore decision. */
    @Synchronized fun startWatching(context: Context) {
        if (observing) return
        val app=context.applicationContext
        val known=listOf("q7h_compose", "LastPagePrefs", SETTINGS, "q7h_tafsir_display",
            "q7h_hafiz_display", "q7h_hafiz_repetitions", "q7h_individual_slider_rtl",
            "q7h_reader_sections", "q7h_actions_settings", "q7h_learning_settings",
            "q7h_ayah_bookmarks", "q7h_smart_ayah", "q7h_ink_settings", "q7h_person_mode")
        val fromDisk=java.io.File(app.applicationInfo.dataDir,"shared_prefs")
            .listFiles()?.map { it.name.removeSuffix(".xml") }.orEmpty()
        (known+fromDisk).distinct().filter { it.isNotBlank() && !it.startsWith("androidx.work") }.forEach { name ->
            val pref=app.getSharedPreferences(name,Context.MODE_PRIVATE)
            val listener=SharedPreferences.OnSharedPreferenceChangeListener { _,key ->
                // A page swipe is not a user-settings edit. The page position
                // still persists locally and enters the next backup on stop or
                // scheduled snapshot, without a full ZIP export for every swipe.
                if (key in setOf("last_success", "last_error", "hadrPositionMs", "page", "last_page_key") ||
                    key?.startsWith("q7h_backup_internal") == true) return@OnSharedPreferenceChangeListener
                requestSnapshot(app)
            }
            pref.registerOnSharedPreferenceChangeListener(listener)
            watched.add(pref to listener)
        }
        observing=true
        requestSnapshot(app)
    }

    /**
     * Coalesce bursts of changes without calling WorkManager's SQLite scheduler
     * on the UI thread. Existing Room writes remain immediate and durable;
     * only the external backup export is delayed by a small debounce window.
     * WorkManager KEEP lets the first running backup finish rather than
     * repeatedly cancelling/restarting expensive ZIP and database snapshots.
     */
    fun requestSnapshot(context: Context) {
        val app = context.applicationContext
        if (hasPendingOrRestoring(app)) return
        changeRevision.incrementAndGet()
        synchronized(requestLock) {
            enqueueJob?.cancel()
            enqueueJob = enqueueScope.launch {
                delay(2400L)
                if (hasPendingOrRestoring(app)) return@launch
                val request = OneTimeWorkRequestBuilder<Q7HBackupWorker>()
                    .setInputData(workDataOf("reason" to "change"))
                    .setInitialDelay(2, TimeUnit.SECONDS)
                    .setConstraints(Constraints.Builder().setRequiresStorageNotLow(true).build())
                    .build()
                WorkManager.getInstance(app)
                    .enqueueUniqueWork(CHANGES, ExistingWorkPolicy.KEEP, request)
            }
        }
    }
    private fun hasPendingOrRestoring(context: Context)=Q7HBackupManager.hasPendingImport(context)

    private val validIntervals = setOf(1L, 3L, 6L, 12L, 24L, 72L, 168L, 720L)

    private fun p(context:Context) =
        context.applicationContext.getSharedPreferences(SETTINGS,Context.MODE_PRIVATE)

    fun enabled(context:Context):Boolean = p(context).getBoolean("enabled",false)
    fun intervalHours(context:Context):Long = p(context).getLong("interval_hours",24L)
        .takeIf { it in validIntervals } ?: 24L
    fun keepCount(context:Context):Int = p(context).getInt("keep_count",5).coerceIn(1,20)
    fun lastSuccess(context:Context):Long = p(context).getLong("last_success",0L)
    fun lastError(context:Context):String = p(context).getString("last_error","").orEmpty()

    fun setEnabled(context:Context, active:Boolean) {
        p(context).edit().putBoolean("enabled",active).apply()
        refresh(context, makeFirstCopy=active)
    }
    fun setIntervalHours(context:Context, hours:Long) {
        require(hours in validIntervals)
        p(context).edit().putLong("interval_hours",hours).apply()
        refresh(context)
    }
    fun setKeepCount(context:Context,count:Int) {
        require(count in 1..20)
        p(context).edit().putInt("keep_count",count).apply()
    }

    /** Called on Activity startup AFTER any pending restore was applied. */
    fun refresh(context:Context, makeFirstCopy:Boolean=false) {
        val work=WorkManager.getInstance(context.applicationContext)
        if (!enabled(context)) {
            work.cancelUniqueWork(PERIODIC)
            work.cancelUniqueWork(INITIAL)
            return
        }
        val constraints=Constraints.Builder().setRequiresStorageNotLow(true).build()
        val periodic=PeriodicWorkRequestBuilder<Q7HBackupWorker>(intervalHours(context),TimeUnit.HOURS)
            .setConstraints(constraints).build()
        work.enqueueUniquePeriodicWork(PERIODIC,ExistingPeriodicWorkPolicy.UPDATE,periodic)
        if (makeFirstCopy) {
            work.enqueueUniqueWork(INITIAL,ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<Q7HBackupWorker>()
                    .setConstraints(constraints).build())
        }
    }

    internal fun reportSuccess(context:Context) {
        p(context).edit().putLong("last_success",System.currentTimeMillis())
            .remove("last_error").apply()
    }
    internal fun reportError(context:Context, message:String) {
        p(context).edit().putString("last_error",message.take(200)).apply()
    }
}

/** Deferrable periodic local snapshots; no Internet access and no notification permission. */
internal class Q7HBackupWorker(context:Context, parameters:WorkerParameters)
    : CoroutineWorker(context,parameters) {
    override suspend fun doWork():Result = withContext(Dispatchers.IO) {
        val app=applicationContext
        if ((!Q7HBackupSchedule.enabled(app) && inputData.getString("reason") != "change") ||
            Q7HBackupManager.hasPendingImport(app)) {
            return@withContext Result.success()
        }
        try {
            val before = Q7HBackupSchedule.revision()
            // A successful export is published to Downloads only after ZIP completion.
            Q7HBackupManager.export(app,automatic=true,keepAutomatic=Q7HBackupSchedule.keepCount(app))
            Q7HBackupSchedule.reportSuccess(app)
            if (Q7HBackupSchedule.revision() != before) {
                Q7HBackupSchedule.ensureFollowup(app)
            }
            Result.success()
        } catch(error:Exception) {
            Log.e("Q7HBackup","Automatic backup failed",error)
            Q7HBackupSchedule.reportError(app,error.localizedMessage ?: "Не удалось сохранить копию")
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }
}
