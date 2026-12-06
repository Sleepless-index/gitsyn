package app.gitsync.work

import android.content.Context
import androidx.work.*
import app.gitsync.data.LogEntry
import app.gitsync.data.Prefs
import app.gitsync.data.Store
import app.gitsync.git.GitOps
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val store = Store(applicationContext)
        val p = store.prefs()
        for (e in store.repos().filter { it.autoSync }) {
            try {
                val msg = GitOps.sync(e, store.token(e.id), e.nameFor(p), e.emailFor(p))
                store.updateRepo(e.id) { it.copy(lastSynced = System.currentTimeMillis()) }
                store.addLog(LogEntry(System.currentTimeMillis(), e.name, "Auto sync", true, msg))
            } catch (t: Throwable) {
                store.addLog(LogEntry(System.currentTimeMillis(), e.name, "Auto sync", false, t.message ?: "failed"))
            }
        }
        Result.success()
    }
}

object Scheduler {
    private const val NAME = "gitsync_auto"

    fun apply(ctx: Context, p: Prefs) {
        val wm = WorkManager.getInstance(ctx)
        if (!p.autoSync) {
            wm.cancelUniqueWork(NAME)
            return
        }
        val req = PeriodicWorkRequestBuilder<SyncWorker>(maxOf(15, p.intervalMin).toLong(), TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(if (p.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                    .build()
            ).build()
        wm.enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.UPDATE, req)
    }
}
