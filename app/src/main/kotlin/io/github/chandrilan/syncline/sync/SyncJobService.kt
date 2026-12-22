package io.github.chandrilan.syncline.sync

import android.annotation.SuppressLint
import android.app.job.JobParameters
import android.app.job.JobService
import io.github.chandrilan.syncline.SynclineApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch

/** A run that the user started by hand, as a user initiated data transfer. Android 14 and newer. */
@SuppressLint("NewApi", "SpecifyJobSchedulerIdRange")
class SyncJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val runs = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        val app = application as SynclineApp
        val runId = params.extras.getLong(SyncWorker.RUN)
        val id = Notifications.progressId(runId)
        setNotification(params, id, app.notifications.progress(null, null), JOB_END_NOTIFICATION_POLICY_REMOVE)
        runs[params.jobId] = scope.launch {
            val progress = launch {
                val task = app.database.runs().get(runId)?.let { app.database.tasks().get(it.taskId) }
                app.notifications.follow(app.database.runs().observeRun(runId), task, id)
            }
            app.scheduler.perform(runId)
            progress.cancelAndJoin()
            jobFinished(params, false)
        }
        return true
    }

    /** @return true to have the run started again, unless the user or the app stopped it */
    override fun onStopJob(params: JobParameters): Boolean {
        runs.remove(params.jobId)?.cancel()
        return params.stopReason != JobParameters.STOP_REASON_USER &&
            params.stopReason != JobParameters.STOP_REASON_CANCELLED_BY_APP
    }
}
