package io.github.chandrilan.syncline.sync

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.data.TaskEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

private val Context.scheduler get() = (applicationContext as SynclineApp).scheduler

/** A planned run. When Android stops it, WorkManager starts it again and the run continues. */
class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SynclineApp
        val runId = inputData.getLong(RUN, 0)
        val run = app.database.runs().get(runId) ?: return Result.success()
        val task = app.database.tasks().get(run.taskId)
        if (!enterForeground(app, runId, task)) {
            app.scheduler.perform(runId)
            return Result.success()
        }
        // WorkManager does not stop work with a foreground service when its conditions end, so this does.
        return coroutineScope {
            val sync = async { app.scheduler.perform(runId) }
            val watch = launch {
                while (conditionsHold(run.wifiOnly, run.chargingOnly)) delay(CHECK_EVERY_MILLIS)
                sync.cancel()
            }
            val progress = launch { app.notifications.follow(app.database.runs().observeRun(runId), task, Notifications.progressId(runId)) }
            try {
                sync.await()
                Result.success()
            } catch (e: CancellationException) {
                // Only the watcher stopped it: try again once the conditions are back.
                ensureActive()
                Result.retry()
            } finally {
                watch.cancel()
                progress.cancel()
            }
        }
    }

    /**
     * Without a foreground service a run gets about ten minutes and is then continued later. Android only
     * allows one for a visible app or one without battery restrictions. Asking at other times fails without a
     * word, and WorkManager then no longer stops the work when it should.
     */
    private suspend fun enterForeground(app: SynclineApp, run: Long, task: TaskEntity?): Boolean {
        val process = ActivityManager.RunningAppProcessInfo().also(ActivityManager::getMyMemoryState)
        val visible = process.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
        val unrestricted = app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName)
        if (!visible && !unrestricted) return false
        return try {
            setForeground(
                ForegroundInfo(
                    Notifications.progressId(run), app.notifications.progress(task, null), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
                ),
            )
            true
        } catch (_: IllegalStateException) {
            false
        }
    }

    private fun conditionsHold(wifiOnly: Boolean, chargingOnly: Boolean): Boolean {
        if (chargingOnly && !applicationContext.getSystemService(BatteryManager::class.java).isCharging) return false
        if (!wifiOnly) return true
        val network = applicationContext.getSystemService(ConnectivityManager::class.java)
        return network.getNetworkCapabilities(network.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED) == true
    }

    companion object {
        const val RUN = "run"
        private const val CHECK_EVERY_MILLIS = 5_000L
    }
}

/** Fires when a schedule is due, then plans the next time. */
class ScheduleWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        applicationContext.scheduler.due(inputData.getLong(SCHEDULE, 0))
        return Result.success()
    }

    companion object {
        const val SCHEDULE = "schedule"
    }
}

/** Looks after the runs once a day, see [Watcher.lookAround]. That Android starts the app for it already helps. */
class WatcherWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        (applicationContext as SynclineApp).watcher.lookAround()
        return Result.success()
    }
}

/** Fires when files changed, then watches again. */
class WatchWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        applicationContext.scheduler.changed(inputData.getLong(TASK, 0))
        return Result.success()
    }

    companion object {
        const val TASK = "task"
    }
}

/** Looks after the runs while one is at work, see [SyncScheduler.check]. */
class GuardWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        applicationContext.scheduler.check()
        return Result.success()
    }
}
