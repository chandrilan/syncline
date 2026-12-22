package io.github.chandrilan.syncline.sync

import android.content.Context
import android.content.pm.ServiceInfo
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import io.github.chandrilan.syncline.SynclineApp

private val Context.scheduler get() = (applicationContext as SynclineApp).scheduler

/** A planned run. When Android stops it, WorkManager starts it again and the run continues. */
class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        // Without a foreground service a run gets ten minutes. Android only lets one start in some states of
        // the app, so it is taken when offered and the run goes on in pieces otherwise.
        try {
            val notifications = (applicationContext as SynclineApp).notifications
            setForeground(
                ForegroundInfo(Notifications.PROGRESS_ID, notifications.progress(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC),
            )
        } catch (_: IllegalStateException) {
            // Not allowed now.
        }
        applicationContext.scheduler.perform(inputData.getLong(RUN, 0))
        return Result.success()
    }

    companion object {
        const val RUN = "run"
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
