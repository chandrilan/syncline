package io.github.chandrilan.syncline.sync

import android.app.AlarmManager
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import android.os.SystemClock
import android.provider.MediaStore
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkRequest
import androidx.work.await
import androidx.work.workDataOf
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * The only place that asks Android to do something later: runs, schedules and watching for new files.
 * Everything planned goes through WorkManager, which keeps it across restarts. Runs started by hand become
 * user initiated data transfers from Android 14 on, which have no time limit.
 *
 * Never wait for WorkManager with a blocked thread. It works on the same few threads as the app, one per processor.
 */
class SyncScheduler(
    private val context: Context,
    private val database: SyncDatabase,
    private val runner: SyncRunner,
    private val notifications: Notifications,
    /** The text of rclone.conf. */
    private val configuration: () -> String,
    private val watcher: Watcher,
    private val places: BackupPlaces,
) {
    private val work get() = WorkManager.getInstance(context)
    private val alarms get() = context.getSystemService(AlarmManager::class.java)
    private val lock = Mutex()

    /**
     * Stores a new run and asks Android to carry it out. A run of the task that still waits counts as this
     * one if it does not wait for more, so a task that is offline for a week does not pile up runs.
     *
     * @return the id of the run
     */
    suspend fun request(
        taskId: Long, trigger: Trigger, preview: Boolean = false, wifiOnly: Boolean = false, chargingOnly: Boolean = false,
    ): Long = lock.withLock {
        runner.recover()
        val task = requireNotNull(database.tasks().get(taskId)) { "unknown task $taskId" }
        val run = RunEntity(
            taskId = taskId, trigger = trigger, preview = preview, setup = task.approvalKey().takeIf { preview },
            wifiOnly = wifiOnly, chargingOnly = chargingOnly, state = RunState.Waiting, startedAt = System.currentTimeMillis(),
        )
        val planned = planned(taskId)
        val plan = Overlap.of(run, database.runs().unfinished(taskId), planned)
        for (old in plan.drop) drop(old)
        plan.use?.let { return@withLock it.id }
        val stored = run.copy(id = database.runs().add(run))
        if (trigger != Trigger.Manual || !transfer(stored)) enqueue(stored, Duration.ZERO)
        stored.id
    }

    /** Carries out a run that Android just started, then plans what follows. */
    suspend fun perform(runId: Long) {
        database.runs().get(runId)?.let { watcher.performing(it) }
        guard()
        val result = try {
            runner.execute(runId)
        } finally {
            withContext(NonCancellable) { if (!database.runs().isAnyRunning()) alarms.cancel(guardIntent()) }
        } ?: return
        val retryIn = result.retryIn
        if (retryIn != null) {
            // Not if the user stopped it in the meantime.
            lock.withLock { if (database.runs().get(runId)?.state == RunState.Waiting) enqueue(result.run, retryIn) }
            return
        }
        // The user may have deleted the task while it was at work.
        if (database.tasks().get(result.task.id) == null) return
        val news = Policy.isProblem(result.run) && Policy.isNews(result.run, database.runs().lastNews(result.task.id, runId))
        if (news) database.runs().setTold(runId)
        notifications.report(result.task, result.run, news)
        followUp(result.run)
    }

    private suspend fun followUp(run: RunEntity) {
        if (run.preview || run.state != RunState.Succeeded) return
        val next = database.tasks().get(run.taskId)?.followUp?.let { database.tasks().get(it) } ?: return
        if (!next.paused) request(next.id, Trigger.FollowUp, wifiOnly = run.wifiOnly, chargingOnly = run.chargingOnly)
    }

    /**
     * Has the app woken some minutes later, as long as something is running. If Android ends the app in the middle of
     * a run, its JobScheduler sometimes keeps the run as active and neither starts it again nor anything else of the
     * app. Seen on Android 14, 16, 17 and the beta of 18. That is why this is an alarm and not work of WorkManager,
     * which would be stuck in the same place. It is not exact and needs no permission.
     */
    private fun guard() = alarms.setAndAllowWhileIdle(
        AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + GUARD_DELAY_MILLIS, guardIntent(),
    )

    private fun guardIntent() = GuardReceiver.intent(context, GuardReceiver.RUN)

    /** Called when an alarm wakes the app. */
    suspend fun check() {
        if (startOverdue() || resume() || database.runs().isAnyRunning()) guard()
    }

    /**
     * Has the app woken some minutes after the next schedule is due, in case Android forgets to start it. The beta of
     * Android 18 sometimes sets no alarm for work that waits for a time, and it then waits until someone opens the app.
     */
    private suspend fun wakeForNext() {
        val next = database.schedules().all().filter { it.enabled }.mapNotNull { it.nextAt }.minOrNull()
        if (next == null) GuardReceiver.forget(context, GuardReceiver.SCHEDULE) else GuardReceiver.wake(context, GuardReceiver.SCHEDULE, next)
    }

    /**
     * Starts schedules that are due but that Android did not start.
     *
     * @return whether there were any
     */
    private suspend fun startOverdue(): Boolean {
        suspend fun overdue() = database.schedules().all().filter { ScheduleTimes.isOverdue(it, Instant.now()) }
        val any = overdue().isNotEmpty()
        // Android may have woken the app for just that schedule.
        if (any) delay(START_SECONDS.seconds)
        val forgotten = overdue()
        for (schedule in forgotten) makeUp(schedule)
        // Also if the alarm came for a schedule that was started in time.
        wakeForNext()
        return forgotten.isNotEmpty()
    }

    /**
     * Starts runs again that are owed but that nobody will start.
     *
     * @return whether there were any
     */
    suspend fun resume(): Boolean {
        runner.recover()
        if (database.runs().waiting().isEmpty()) return false
        // Android may have woken the app for just that run.
        delay(START_SECONDS.seconds)
        return lock.withLock {
            val lost = database.runs().waiting().filter { !isPlanned(it) }
            for (run in lost) {
                jobs()?.cancel(run.id.toInt())
                enqueue(run, Duration.ZERO)
            }
            lost.isNotEmpty()
        }
    }

    /** Whether WorkManager has the run, or a data transfer that has a reason to wait. */
    private suspend fun isPlanned(run: RunEntity): Boolean {
        if (work.getWorkInfosByTagFlow(runName(run.id)).first().any { !it.state.isFinished }) return true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        return jobs()?.getPendingJobReason(run.id.toInt()) == JobScheduler.PENDING_JOB_REASON_CONSTRAINT_CONNECTIVITY
    }

    /** Stops the running run of the task and forgets the waiting ones. */
    suspend fun stop(taskId: Long) = lock.withLock {
        work.cancelAllWorkByTag(taskTag(taskId)).await()
        for (run in database.runs().unfinished(taskId)) {
            jobs()?.cancel(run.id.toInt())
            if (run.state == RunState.Waiting) database.runs().update(run.copy(state = RunState.Interrupted, finishedAt = System.currentTimeMillis()))
        }
    }

    private suspend fun drop(run: RunEntity) {
        work.cancelUniqueWork(runName(run.id)).await()
        jobs()?.cancel(run.id.toInt())
        database.runs().update(run.copy(state = RunState.Interrupted, finishedAt = System.currentTimeMillis()))
    }

    /** The runs of the task that Android will start, or start again. */
    private suspend fun planned(taskId: Long): Set<Long> {
        val works = work.getWorkInfosByTagFlow(taskTag(taskId)).first().filter { !it.state.isFinished }
        return works.flatMap { it.tags }.mapNotNull { it.removePrefix(RUN_NAME).toLongOrNull() }.toSet() +
            jobs()?.allPendingJobs.orEmpty().map { it.id.toLong() }
    }

    private suspend fun enqueue(run: RunEntity, delay: Duration) {
        val constraints = Constraints.Builder()
            // Without a network the run waits for one.
            .setRequiredNetworkType(if (run.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresCharging(run.chargingOnly)
            .build()
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(workDataOf(SyncWorker.RUN to run.id))
            .addTag(runName(run.id))
            .addTag(taskTag(run.taskId))
            .setConstraints(constraints)
            .setInitialDelay(delay.inWholeMilliseconds, TimeUnit.MILLISECONDS)
            // For runs that Android stops. By default the pause doubles every time, up to five hours, so a Wi-Fi that
            // comes and goes would hold up a run long after it is stable again.
            .setBackoffCriteria(BackoffPolicy.LINEAR, WorkRequest.MIN_BACKOFF_MILLIS, TimeUnit.MILLISECONDS)
            .build()
        // Appended, because the run that asks for its own retry is still at work.
        work.enqueueUniqueWork(runName(run.id), ExistingWorkPolicy.APPEND_OR_REPLACE, request).await()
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
        work.cancelUniqueWork(scheduleName(schedule.id)).await()
        wakeForNext()
    }

    /** Called when a schedule is due. */
    suspend fun due(scheduleId: Long) {
        val schedule = database.schedules().get(scheduleId) ?: return
        if (!schedule.enabled) return
        if (database.tasks().get(schedule.taskId)?.paused == false) start(schedule)
        // Appended, because the work that calls this has the same name.
        plan(schedule, ExistingWorkPolicy.APPEND_OR_REPLACE)
    }

    private suspend fun start(schedule: ScheduleEntity) {
        watcher.due(schedule)
        request(schedule.taskId, Trigger.Schedule, wifiOnly = schedule.wifiOnly, chargingOnly = schedule.chargingOnly)
    }

    /** After the clock or the time zone changed. */
    suspend fun planAgain() {
        for (schedule in database.schedules().all()) makeUp(schedule)
    }

    /** Plans anew. That forgets a start that Android still owes, as after a night switched off, so it comes first. */
    private suspend fun makeUp(schedule: ScheduleEntity) {
        val paused = database.tasks().get(schedule.taskId)?.paused == true
        if (!paused && ScheduleTimes.isOverdue(schedule, Instant.now())) start(schedule)
        plan(schedule, ExistingWorkPolicy.REPLACE)
    }

    private suspend fun plan(schedule: ScheduleEntity, policy: ExistingWorkPolicy) {
        if (!schedule.enabled) {
            work.cancelUniqueWork(scheduleName(schedule.id)).await()
            database.schedules().update(schedule.copy(nextAt = null))
            wakeForNext()
            return
        }
        val now = Instant.now()
        val next = ScheduleTimes.next(schedule, now, ZoneId.systemDefault()).toEpochMilli()
        database.schedules().update(schedule.copy(nextAt = next))
        val request = OneTimeWorkRequestBuilder<ScheduleWorker>()
            .setInputData(workDataOf(ScheduleWorker.SCHEDULE to schedule.id))
            .setInitialDelay(next - now.toEpochMilli(), TimeUnit.MILLISECONDS)
            .build()
        wakeForNext()
        work.enqueueUniqueWork(scheduleName(schedule.id), policy, request).await()
    }

    // New files

    /** Starts or stops watching the local folder, as the task says. */
    suspend fun watch(task: TaskEntity, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        if (!task.watch) {
            work.cancelUniqueWork(watchName(task.id)).await()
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
        work.enqueueUniqueWork(watchName(task.id), policy, request).await()
    }

    /** Called when something changed in the shared storage. */
    suspend fun changed(taskId: Long) {
        val task = database.tasks().get(taskId) ?: return
        if (!task.watch) return
        // Android watches again once this work has ended. The run lists the folder later than that, so it sees
        // what appears in between.
        watch(task, ExistingWorkPolicy.APPEND_OR_REPLACE)
        if (!task.paused) request(taskId, Trigger.NewFiles, wifiOnly = task.watchWifiOnly, chargingOnly = task.watchChargingOnly)
    }

    // Tasks

    /** Adds a task with the safety net that it needs. */
    suspend fun add(task: TaskEntity, keepBackups: Boolean = true): Long {
        places.decide(task.remote)
        val id = database.tasks().add(task)
        val safe = withBackups(task.copy(id = id), keepBackups)
        database.tasks().update(safe)
        watch(safe)
        return id
    }

    /** Two-way tasks cannot do without. */
    private fun withBackups(task: TaskEntity, keep: Boolean): TaskEntity =
        if (!keep && task.direction != Direction.TwoWay) task.copy(localBackup = null, remoteBackup = null)
        else Safety.withBackups(task, key = task.id.toString(), inShares = !places.applies(task.remote), place = places.current(task.remote))

    /** Stores a changed task. Whoever changed what a preview showed has to agree to a new one. */
    suspend fun update(task: TaskEntity, keepBackups: Boolean) {
        val old = requireNotNull(database.tasks().get(task.id)) { "unknown task ${task.id}" }
        require(task.followUp == null || FollowUps.isAllowed(task.id, task.followUp, database.tasks().all())) { "the tasks would never end" }
        // Backups have to lie on the same storage as the folder.
        val moved = old.remote != task.remote || old.remotePath != task.remotePath || old.localPath != task.localPath
        val safe = withBackups(if (moved) task.copy(localBackup = null, remoteBackup = null) else task, keepBackups)
        database.tasks().update(safe)
        watch(safe)
    }

    /** Merges both sides of a two-way task again with the next run. Deletes nothing, but deleted files come back. */
    suspend fun mergeAgain(taskId: Long, askFirst: Boolean) {
        val task = database.tasks().get(taskId) ?: return
        stop(taskId)
        runner.forgetCommonState(task)
        if (askFirst) database.tasks().update(task.askAgain())
    }

    suspend fun delete(task: TaskEntity) {
        stop(task.id)
        work.cancelUniqueWork(watchName(task.id)).await()
        for (schedule in database.schedules().all().filter { it.taskId == task.id }) remove(schedule)
        database.tasks().forgetFollowUp(task.id)
        database.tasks().delete(task)
        runner.forget(task)
        notifications.forget(task.id)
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
        notifications.tidy(database.tasks().all().map { it.id }.toSet())
        for (schedule in database.schedules().all().filter { it.enabled }) {
            val planned = work.getWorkInfosForUniqueWorkFlow(scheduleName(schedule.id)).first().any { !it.state.isFinished }
            if (!planned) makeUp(schedule)
        }
        // Android forgets alarms when it restarts.
        wakeForNext()
        val daily = PeriodicWorkRequestBuilder<WatcherWorker>(1, TimeUnit.DAYS).build()
        work.enqueueUniquePeriodicWork("watcher", ExistingPeriodicWorkPolicy.KEEP, daily).await()
        for (task in database.tasks().all().filter { it.watch }) watch(task, ExistingWorkPolicy.KEEP)
        resume()
    }

    private fun taskTag(id: Long) = "task-$id"

    /** Every run on its own, or one that waits for the charger would hold up all that come after it. */
    private fun runName(id: Long) = "$RUN_NAME$id"
    private fun scheduleName(id: Long) = "schedule-$id"
    private fun watchName(id: Long) = "watch-$id"

    private companion object {
        const val RUN_NAME = "run-"
        const val GUARD_DELAY_MILLIS = 180_000L

        /** Android gives a receiver ten seconds. */
        const val START_SECONDS = 4
        const val WATCH_DELAY_SECONDS = 30L
        const val WATCH_MAX_DELAY_MINUTES = 5L
    }
}
