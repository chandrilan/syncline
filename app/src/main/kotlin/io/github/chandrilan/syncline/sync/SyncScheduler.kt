package io.github.chandrilan.syncline.sync

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.time.Duration

/**
 * The only place that asks Android to do something later: runs, schedules and watching for new files.
 * Everything planned goes through WorkManager, which keeps it across restarts. Runs started by hand become
 * user initiated data transfers from Android 14 on, which have no time limit.
 */
class SyncScheduler(
    private val context: Context,
    private val database: SyncDatabase,
    private val runner: SyncRunner,
    private val notifications: Notifications,
) {
    private val work get() = WorkManager.getInstance(context)
    private val lock = Mutex()

    /**
     * Stores a new run and asks Android to carry it out. A run of the task that still waits counts as this
     * one, so a task that is offline for a week does not pile up runs.
     *
     * @return the id of the run
     */
    suspend fun request(
        taskId: Long, trigger: Trigger, preview: Boolean = false, wifiOnly: Boolean = false, chargingOnly: Boolean = false,
    ): Long = lock.withLock {
        runner.recover()
        val task = requireNotNull(database.tasks().get(taskId)) { "unknown task $taskId" }
        val latest = database.runs().latest(taskId)
        if (latest != null && latest.preview == preview) {
            when {
                latest.state == RunState.Running && trigger == Trigger.Manual -> return@withLock latest.id
                latest.state != RunState.Waiting -> Unit
                // The user does not want to wait for whatever the waiting run waits for.
                trigger == Trigger.Manual -> drop(latest)
                isPlanned(latest) -> return@withLock latest.id
                else -> drop(latest)
            }
        }
        val run = RunEntity(
            taskId = taskId, trigger = trigger, preview = preview, setup = task.approvalKey().takeIf { preview },
            wifiOnly = wifiOnly, chargingOnly = chargingOnly, state = RunState.Waiting, startedAt = System.currentTimeMillis(),
        )
        val stored = run.copy(id = database.runs().add(run))
        if (trigger != Trigger.Manual || !transfer(stored)) enqueue(stored, Duration.ZERO)
        stored.id
    }

    /** Carries out a run that Android just started, then plans what follows. */
    suspend fun perform(runId: Long) {
        val result = runner.execute(runId) ?: return
        val retryIn = result.retryIn
        if (retryIn != null) enqueue(result.run, retryIn) else notifications.report(result.task, result.run)
    }

    /** Stops the running run of the task and forgets the waiting ones. */
    suspend fun stop(taskId: Long) {
        work.cancelUniqueWork(taskName(taskId)).result.get()
        val latest = database.runs().latest(taskId) ?: return
        jobs()?.cancel(latest.id.toInt())
        if (latest.state == RunState.Waiting) drop(latest)
    }

    private suspend fun drop(run: RunEntity) {
        work.cancelUniqueWork(taskName(run.taskId)).result.get()
        jobs()?.cancel(run.id.toInt())
        database.runs().update(run.copy(state = RunState.Interrupted, finishedAt = System.currentTimeMillis()))
    }

    private suspend fun isPlanned(run: RunEntity): Boolean =
        jobs()?.getPendingJob(run.id.toInt()) != null ||
            work.getWorkInfosByTagFlow(runTag(run.id)).first().any { !it.state.isFinished }

    private fun enqueue(run: RunEntity, delay: Duration) {
        val constraints = Constraints.Builder()
            // Without a network the run waits for one.
            .setRequiredNetworkType(if (run.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresCharging(run.chargingOnly)
            .build()
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(workDataOf(SyncWorker.RUN to run.id))
            .addTag(runTag(run.id))
            .setConstraints(constraints)
            .setInitialDelay(delay.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            .build()
        // Appended, because the run that asks for its own retry is still at work.
        work.enqueueUniqueWork(taskName(run.taskId), ExistingWorkPolicy.APPEND_OR_REPLACE, request).result.get()
    }

    /** Their own namespace, or their ids could clash with those of WorkManager. */
    private fun jobs(): JobScheduler? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) null
        else context.getSystemService(JobScheduler::class.java).forNamespace("transfer")

    /**
     * Starts a user initiated data transfer. Android only allows that while the app is visible.
     *
     * @return false if it has to be done another way
     */
    private fun transfer(run: RunEntity): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        val job = JobInfo.Builder(run.id.toInt(), ComponentName(context, SyncJobService::class.java))
            .setUserInitiated(true)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setEstimatedNetworkBytes(JobInfo.NETWORK_BYTES_UNKNOWN.toLong(), JobInfo.NETWORK_BYTES_UNKNOWN.toLong())
            .setPersisted(true)
            .setExtras(PersistableBundle().apply { putLong(SyncWorker.RUN, run.id) })
            .build()
        return try {
            jobs()?.schedule(job) == JobScheduler.RESULT_SUCCESS
        } catch (_: IllegalStateException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    // Schedules

    suspend fun save(schedule: ScheduleEntity): Long {
        val id = if (schedule.id == 0L) database.schedules().add(schedule) else schedule.id.also { database.schedules().update(schedule) }
        plan(schedule.copy(id = id, nextAt = null), ExistingWorkPolicy.REPLACE)
        return id
    }

    suspend fun remove(schedule: ScheduleEntity) {
        database.schedules().delete(schedule)
        work.cancelUniqueWork(scheduleName(schedule.id)).result.get()
    }

    /** Called when a schedule is due. */
    suspend fun due(scheduleId: Long) {
        val schedule = database.schedules().get(scheduleId) ?: return
        if (!schedule.enabled) return
        request(schedule.taskId, Trigger.Schedule, wifiOnly = schedule.wifiOnly, chargingOnly = schedule.chargingOnly)
        // Appended, because the work that calls this has the same name.
        plan(schedule, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    /** After the clock or the time zone changed. */
    suspend fun planAgain() {
        for (schedule in database.schedules().all()) plan(schedule.copy(nextAt = null), ExistingWorkPolicy.REPLACE)
    }

    private suspend fun plan(schedule: ScheduleEntity, policy: ExistingWorkPolicy) {
        if (!schedule.enabled) {
            work.cancelUniqueWork(scheduleName(schedule.id)).result.get()
            database.schedules().update(schedule.copy(nextAt = null))
            return
        }
        val now = Instant.now()
        val next = ScheduleTimes.next(schedule, now, ZoneId.systemDefault()).toEpochMilli()
        database.schedules().update(schedule.copy(nextAt = next))
        val request = OneTimeWorkRequestBuilder<ScheduleWorker>()
            .setInputData(workDataOf(ScheduleWorker.SCHEDULE to schedule.id))
            .setInitialDelay(next - now.toEpochMilli(), TimeUnit.MILLISECONDS)
            .build()
        work.enqueueUniqueWork(scheduleName(schedule.id), policy, request).result.get()
    }

    // New files

    /** Starts or stops watching the local folder, as the task says. */
    fun watch(task: TaskEntity, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        if (!task.watch) {
            work.cancelUniqueWork(watchName(task.id)).result.get()
            return
        }
        // Android reports changes of the whole shared storage, not of one folder. A run that finds nothing
        // new takes seconds.
        val constraints = Constraints.Builder()
            .addContentUriTrigger(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL), true)
            .setTriggerContentUpdateDelay(WATCH_DELAY_SECONDS, TimeUnit.SECONDS)
            .setTriggerContentMaxDelay(WATCH_MAX_DELAY_MINUTES, TimeUnit.MINUTES)
            .build()
        val request = OneTimeWorkRequestBuilder<WatchWorker>()
            .setInputData(workDataOf(WatchWorker.TASK to task.id))
            .setConstraints(constraints)
            .build()
        work.enqueueUniqueWork(watchName(task.id), policy, request).result.get()
    }

    /** Called when something changed in the shared storage. */
    suspend fun changed(taskId: Long) {
        val task = database.tasks().get(taskId) ?: return
        if (!task.watch) return
        // Watch again first, so that nothing slips through while this change is handled.
        watch(task, ExistingWorkPolicy.APPEND_OR_REPLACE)
        request(taskId, Trigger.NewFiles, wifiOnly = task.watchWifiOnly, chargingOnly = task.watchChargingOnly)
    }

    // Tasks

    /** Adds a task with the safety net that it needs. */
    suspend fun add(task: TaskEntity): Long {
        val id = database.tasks().add(task)
        val safe = Safety.withBackups(task.copy(id = id), key = id.toString())
        database.tasks().update(safe)
        watch(safe)
        return id
    }

    suspend fun delete(task: TaskEntity) {
        stop(task.id)
        work.cancelUniqueWork(watchName(task.id)).result.get()
        for (schedule in database.schedules().all().filter { it.taskId == task.id }) remove(schedule)
        database.tasks().delete(task)
    }

    /** The user saw this preview and wants the task to run that way. */
    suspend fun approve(previewId: Long) {
        val run = database.runs().get(previewId) ?: return
        val task = database.tasks().get(run.taskId) ?: return
        require(run.preview && run.state == RunState.Succeeded && run.setup == task.approvalKey()) {
            "only a preview of the task as it is now can be agreed to"
        }
        database.tasks().update(task.copy(approvedSetup = run.setup))
    }

    /** The user saw how much a run would delete and wants that. */
    suspend fun approveDeletes(runId: Long) {
        val run = database.runs().get(runId) ?: return
        val task = database.tasks().get(run.taskId) ?: return
        database.tasks().update(task.copy(approvedDeletes = maxOf(run.reasonDeletes ?: 0, run.deleted)))
    }

    /** Puts back whatever got lost, for example after the app was force stopped. */
    suspend fun reconcile() {
        runner.recover()
        for (schedule in database.schedules().all().filter { it.enabled }) {
            val planned = work.getWorkInfosForUniqueWorkFlow(scheduleName(schedule.id)).first().any { !it.state.isFinished }
            if (!planned) plan(schedule, ExistingWorkPolicy.REPLACE)
        }
        for (task in database.tasks().all().filter { it.watch }) watch(task, ExistingWorkPolicy.KEEP)
    }

    private fun taskName(id: Long) = "task-$id"
    private fun runTag(id: Long) = "run-$id"
    private fun scheduleName(id: Long) = "schedule-$id"
    private fun watchName(id: Long) = "watch-$id"

    private companion object {
        const val WATCH_DELAY_SECONDS = 30L
        const val WATCH_MAX_DELAY_MINUTES = 5L
    }
}
