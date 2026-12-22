package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.SyncEngine
import io.github.chandrilan.syncline.engine.SyncOutcome
import io.github.chandrilan.syncline.engine.rclone.RcloneStats
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration

/**
 * Carries out one stored run: asks the rules, runs the engine and writes state, progress and history to the
 * database.
 */
class SyncRunner(
    private val database: SyncDatabase,
    private val engine: SyncEngine,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val running = ConcurrentHashMap.newKeySet<Long>()
    private val recovery = Mutex()
    private var recovered = false

    /** @param run the run as it ended up, @param retryIn when to carry it out again */
    data class Result(val task: TaskEntity, val run: RunEntity, val retryIn: Duration?)

    /** Closes runs that the last process of the app left open. */
    suspend fun recover() = recovery.withLock {
        if (!recovered) {
            database.runs().closeLeftovers(now())
            recovered = true
        }
    }

    /** @return null if there is nothing to do, because the run is over or gone */
    suspend fun execute(runId: Long): Result? {
        recover()
        // Android may start the same work twice in a row, never let both run it.
        if (!running.add(runId)) return null
        try {
            var run = database.runs().get(runId) ?: return null
            if (run.state != RunState.Waiting && run.state != RunState.Interrupted) return null
            val task = database.tasks().get(run.taskId) ?: return null
            run = run.copy(state = RunState.Running, finishedAt = null, reason = null, message = null, bytes = 0, transfers = 0)
            database.runs().update(run)

            val refused = when {
                task.loginRejected && run.trigger != Trigger.Manual -> Reason.LoginRejected
                !run.preview && task.needsPreview() -> Reason.NeedsPreview
                else -> null
            }
            var done = if (refused != null) {
                run.copy(state = RunState.Blocked, finishedAt = now(), reason = refused)
            } else {
                carryOut(task, run)
            }
            val retryIn = if (refused == null) Policy.retryIn(done) else null
            if (retryIn != null) done = done.copy(state = RunState.Waiting, finishedAt = null, attempt = run.attempt + 1)
            database.runs().update(done)
            database.runs().prune(task.id, HISTORY)
            return Result(task, done, retryIn)
        } finally {
            running.remove(runId)
        }
    }

    private suspend fun carryOut(task: TaskEntity, run: RunEntity): RunEntity {
        val outcome: SyncOutcome
        try {
            outcome = withProgress(run.id) { report ->
                val syncTask = task.toSyncTask()
                if (run.preview) engine.preview(syncTask, task.options()) else engine.sync(syncTask, task.options(), report)
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                val latest = database.runs().get(run.id)
                if (latest != null) database.runs().update(latest.copy(state = RunState.Interrupted, finishedAt = now()))
            }
            throw e
        } catch (e: IllegalArgumentException) {
            return run.copy(state = RunState.Failed, finishedAt = now(), reason = Reason.Other, message = e.message)
        }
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
    private suspend fun <T> withProgress(runId: Long, block: suspend ((RcloneStats) -> Unit) -> T): T = coroutineScope {
        val stats = Channel<RcloneStats>(Channel.CONFLATED)
        val writer = launch {
            for (s in stats) database.runs().progress(runId, s.bytes, s.totalBytes, s.transfers, s.totalTransfers)
        }
        try {
            block { stats.trySend(it) }
        } finally {
            stats.close()
            writer.join()
        }
    }

    private companion object {
        const val HISTORY = 100
    }
}
