package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.Problem
import io.github.chandrilan.syncline.engine.SyncEngine
import io.github.chandrilan.syncline.engine.SyncOutcome
import io.github.chandrilan.syncline.engine.SyncProgress
import io.github.chandrilan.syncline.rclone.RunLogs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Carries out one stored run: asks the rules, runs the engine and writes state, progress and history to the
 * database.
 */
class SyncRunner(
    private val database: SyncDatabase,
    private val engine: SyncEngine,
    private val logs: RunLogs? = null,
    private val now: () -> Long = System::currentTimeMillis,
    private val onSuccess: (TaskEntity) -> Unit = {},
) {
    private val running = ConcurrentHashMap.newKeySet<Long>()
    private val recovery = Mutex()
    private var recovered = false

    private val moving = MutableStateFlow<Map<Long, SyncProgress>>(emptyMap())

    /** What the runs at work are doing right now, by their ids. Too much and too short-lived for the database. */
    val live: StateFlow<Map<Long, SyncProgress>> get() = moving

    /** @param run the run as it ended up, @param retryIn when to carry it out again */
    data class Result(val task: TaskEntity, val run: RunEntity, val retryIn: Duration?)

    /** Has runs wait again that the last process of the app left open. */
    suspend fun recover() = recovery.withLock {
        if (!recovered) {
            database.runs().closeLeftovers()
            recovered = true
        }
    }

    /** Lets the next run of a two-way task merge both sides again, see [SyncEngine.reset]. */
    fun forgetCommonState(task: TaskEntity) = engine.reset(task.toSyncTask())

    /** @return null if there is nothing to do, because the run is over or gone */
    suspend fun execute(runId: Long): Result? {
        recover()
        // Android may start the work again while rclone still tidies up after a stop. Giving up here would lose the run.
        while (!running.add(runId)) delay(500.milliseconds)
        try {
            return carryOut(runId)
        } catch (e: CancellationException) {
            // Whenever it comes: a run that still counts as running would block those started by hand.
            withContext(NonCancellable) {
                val run = database.runs().get(runId)
                if (run?.state == RunState.Running) database.runs().update(run.copy(state = RunState.Interrupted, finishedAt = now()))
            }
            throw e
        } finally {
            running.remove(runId)
        }
    }

    private suspend fun carryOut(runId: Long): Result? {
        var run = database.runs().get(runId) ?: return null
        if (run.state != RunState.Waiting && run.state != RunState.Interrupted) return null
        val task = database.tasks().get(run.taskId) ?: return null
        run = run.copy(state = RunState.Running, finishedAt = null, reason = null, message = null, bytes = 0, totalBytes = 0, transfers = 0, totalTransfers = 0)
        database.runs().update(run)

        val refused = when {
            task.loginRejected && run.trigger != Trigger.Manual -> Reason.LoginRejected
            !run.preview && task.needsPreview() -> Reason.NeedsPreview
            else -> null
        }
        val outcome = if (refused == null) sync(task, run) else null
        // What has happened is written down, even if the run is stopped right now.
        return withContext(NonCancellable) {
            var done = if (outcome == null) run.copy(state = RunState.Blocked, finishedAt = now(), reason = refused) else outcome.store(task, run)
            val retryIn = if (refused == null) Policy.retryIn(done) else null
            if (retryIn != null) done = done.copy(state = RunState.Waiting, finishedAt = null, attempt = Policy.attemptsAfter(done))
            database.runs().update(done)
            database.runs().prune(task.id, HISTORY)
            logs?.keep(database.runs().ids())
            if (done.state == RunState.Succeeded && !done.preview) onSuccess(task)
            Result(task, done, retryIn)
        }
    }

    private suspend fun sync(task: TaskEntity, run: RunEntity): SyncOutcome = withProgress(run.id) { report ->
        try {
            val syncTask = task.toSyncTask()
            withContext(RunLogs.OfRun(run.id)) {
                if (run.preview) engine.preview(syncTask, task.options()) else engine.sync(syncTask, task.options(), report)
            }
        } catch (e: IllegalArgumentException) {
            SyncOutcome.Failed(Problem.Other(e.message ?: "invalid task"))
        }
    }

    private suspend fun SyncOutcome.store(task: TaskEntity, run: RunEntity): RunEntity {
        val outcome = this
        database.runs().addChanges(outcome.changeRows(run.id))
        // Read again for the progress that was stored in between.
        val done = (database.runs().get(run.id) ?: run).finished(outcome, now())
        if (done.reason == Reason.LoginRejected) database.tasks().setLoginRejected(task.remote, true)
        if (done.state == RunState.Succeeded) {
            database.tasks().setLoginRejected(task.remote, false)
            // An agreement to deletions is for one run only.
            val latest = database.tasks().get(task.id)
            if (!run.preview && latest?.approvedDeletes != null) database.tasks().update(latest.copy(approvedDeletes = null))
        }
        return done
    }

    /** Runs [block] and stores the progress that it reports from a background thread. */
    private suspend fun <T> withProgress(runId: Long, block: suspend ((SyncProgress) -> Unit) -> T): T = coroutineScope {
        val stats = Channel<SyncProgress>(Channel.CONFLATED)
        val writer = launch {
            for (s in stats) database.runs().progress(runId, s.bytes, s.totalBytes, s.files, s.totalFiles)
        }
        try {
            block {
                stats.trySend(it)
                moving.update { all -> all + (runId to it) }
            }
        } finally {
            moving.update { it - runId }
            stats.close()
            writer.join()
        }
    }

    private companion object {
        const val HISTORY = 100
    }
}
