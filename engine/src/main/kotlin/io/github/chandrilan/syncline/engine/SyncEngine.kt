package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.SyncState.Baseline
import io.github.chandrilan.syncline.engine.rclone.RcloneClient
import io.github.chandrilan.syncline.engine.rclone.RcloneCommand
import io.github.chandrilan.syncline.engine.rclone.RcloneStats
import java.io.IOException
import java.nio.file.Path
import java.time.Clock
import java.time.Instant
import java.time.format.DateTimeFormatter
import kotlin.io.path.createDirectories

/**
 * @property maxDeletePercent a run that would delete a larger share of the files on one side is refused
 * @property approvedDeletes the user has seen the preview and allowed this many deletions. Lifts every limit
 *   that only asks "are you sure?".
 */
public data class SyncOptions(val maxDeletePercent: Int = 50, val approvedDeletes: Int? = null) {
    init {
        require(maxDeletePercent in 0..100)
        require(approvedDeletes == null || approvedDeletes >= 0)
    }
}

/**
 * See [SyncEngine.inspect].
 *
 * @property command as rclone will get it. In a one-way run with deletions, the limit is only known after the plan.
 * @property common the last common state, null for one-way tasks, which have none
 * @property from when it was written
 * @property files how many files it holds
 */
public data class Inspection(val command: RcloneCommand, val common: Common?, val from: Instant?, val files: Int?) {
    public enum class Common { None, Empty, Usable, Unusable }
}

/**
 * Previews and runs tasks. The app needs one instance, because it also prevents two runs on the same folder.
 *
 * @param stateDir keeps the last common state of two-way tasks. Must survive cache cleaning.
 * @param hasStorageAccess whether Android shows the app what is in a folder, see [AndroidPaths]
 */
public class SyncEngine(
    private val rclone: RcloneClient,
    private val stateDir: Path,
    private val hasStorageAccess: (Path) -> Boolean = { true },
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    private val running = mutableListOf<SyncTask>()

    /** Finds out what [sync] would do, without changing anything. */
    public suspend fun preview(task: SyncTask, options: SyncOptions = SyncOptions()): SyncOutcome =
        exclusively(task) { Run(task, options) {}.preview() }

    /**
     * Runs the task. Cancelling stops rclone in an orderly way; the next run continues.
     *
     * @param onProgress called about once a second from a background thread
     */
    public suspend fun sync(
        task: SyncTask, options: SyncOptions = SyncOptions(), onProgress: (RcloneStats) -> Unit = {},
    ): SyncOutcome = exclusively(task) { Run(task, options, onProgress).sync() }

    /**
     * Forgets the last common state of a two-way task. The next run merges both sides again. That deletes
     * nothing, but files deleted on one side since then come back.
     */
    public fun reset(task: SyncTask) {
        SyncState(stateDir, task).forgetBaseline()
    }

    /** What the next run of [task] starts from, for people who want to know exactly. Changes nothing. */
    public fun inspect(task: SyncTask, options: SyncOptions = SyncOptions()): Inspection {
        val state = SyncState(stateDir, task)
        val twoWay = task.mode is SyncMode.TwoWay
        val baseline = if (twoWay) state.baseline() else Baseline.None
        val firstRun = baseline == Baseline.None || baseline == Baseline.Empty
        val command =
            if (twoWay) SyncCommands.twoWay(task, state.workDir, "…", dryRun = false, firstRun, options.maxDeletePercent, force = false)
            else SyncCommands.oneWay(task, "…", dryRun = false, maxDeletes = 0)
        val common = if (!twoWay) null else when (baseline) {
            Baseline.None -> Inspection.Common.None
            Baseline.Empty -> Inspection.Common.Empty
            Baseline.Usable -> Inspection.Common.Usable
            Baseline.Unusable -> Inspection.Common.Unusable
        }
        return Inspection(command, common, state.changed(), state.files())
    }

    /**
     * Lists both sides and tells what is not as [task] should have left it. Does not trust what a run says or
     * remembers, so it also finds what a run overlooked. Looks at names, sizes and change times, not into the files.
     *
     * Only means something right after a run. A file that came to the storage since then looks like a difference.
     *
     * @param since when the run started. Files that changed on the phone after that are left out.
     * @return null if the sides could not be compared
     */
    public suspend fun compare(task: SyncTask, since: Instant): Comparison? = exclusively(task, busy = null, broken = null) {
        // Without access every folder looks empty, and everything would differ.
        val readable = LocalFolderState.of(task.local, hasStorageAccess) in setOf(LocalFolderState.Filled, LocalFolderState.Empty, LocalFolderState.ReadOnly)
        val exit = if (readable) rclone.run(SyncCommands.compare(task)) else null
        if (exit == null || !exit.ok) null else Comparison.of(exit.output, task, since)
    }

    private suspend fun exclusively(task: SyncTask, block: suspend () -> SyncOutcome): SyncOutcome =
        exclusively(task, SyncOutcome.Blocked(BlockReason.AlreadyRunning), SyncOutcome.Failed(Problem.RcloneNotStarted), block)

    private suspend fun <T> exclusively(task: SyncTask, busy: T, broken: T, block: suspend () -> T): T {
        synchronized(running) {
            if (running.any { Rules.overlap(it, task) }) return busy
            running += task
        }
        try {
            return block()
        } catch (_: IOException) {
            return broken
        } finally {
            synchronized(running) { running.remove(task) }
        }
    }

    private inner class Run(val task: SyncTask, val options: SyncOptions, val onProgress: (RcloneStats) -> Unit) {
        private val state = SyncState(stateDir, task)
        private val target = if (task.mode is SyncMode.Upload) Side.Remote else Side.Local
        private val name = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss").format(clock.instant().atZone(clock.zone))
        private val baseline = if (task.mode is SyncMode.TwoWay) state.apply { recover(clock.instant()) }.baseline() else Baseline.None
        private val firstRun = baseline == Baseline.None || baseline == Baseline.Empty

        private fun checkStart(): BlockReason? =
            if (task.mode is SyncMode.TwoWay && state.isLocked(clock.instant())) BlockReason.Locked
            else if (baseline == Baseline.Unusable) BlockReason.BaselineUnusable
            else Rules.checkPathLength(task) ?: Rules.checkLocalFolder(
                LocalFolderState.of(task.local, hasStorageAccess), task.mode, hasBaseline = baseline == Baseline.Usable,
            )

        suspend fun preview(): SyncOutcome {
            checkStart()?.let { return SyncOutcome.Blocked(it) }
            if (task.mode !is SyncMode.TwoWay) return planOneWay().first
            val outcome = twoWay(dryRun = true, force = false)
            val reason = (outcome as? SyncOutcome.Blocked)?.reason
            // The first run would create the folder and then upload everything.
            if (firstRun && reason == BlockReason.FolderMissing(Side.Remote)) {
                return Run(task.copy(mode = SyncMode.Upload(delete = false)), options, onProgress).planOneWay().first
            }
            if (reason !is BlockReason.TooManyDeletes && reason !is BlockReason.EverythingChanged) return outcome
            // rclone stops before it prints the plan, but the user needs to see it to decide.
            val plan = twoWay(dryRun = true, force = true)
            return if (plan is SyncOutcome.Done && !isAcceptable(reason, plan.report)) SyncOutcome.Blocked(reason, plan.report) else plan
        }

        suspend fun sync(): SyncOutcome {
            checkStart()?.let { return SyncOutcome.Blocked(it) }
            val writesLocal = task.mode !is SyncMode.Upload
            if (writesLocal) {
                if (state.unfinished) SyncState.deletePartialFiles(task.local)
                state.unfinished = true
            }
            val outcome = if (task.mode is SyncMode.TwoWay) syncTwoWay() else syncOneWay()
            if (writesLocal && outcome !is SyncOutcome.Failed) state.unfinished = false
            return outcome
        }

        private suspend fun syncOneWay(): SyncOutcome {
            if (!task.mode.mayDelete) return oneWay(maxDeletes = 0)
            val (plan, count) = planOneWay()
            // The limit is what was planned, so nothing that vanishes in between can add to it.
            return if (plan is SyncOutcome.Done) oneWay(maxDeletes = count.deletes) else plan
        }

        private suspend fun planOneWay(): Pair<SyncOutcome, FileCount> {
            val reader = RunReader(task, dryRun = true)
            val deletes = task.mode.mayDelete
            val exit = run(SyncCommands.oneWay(task, name, dryRun = true, maxDeletes = 0), reader)
            val count = FileCount.of(exit.output, deletes)
            val outcome = outcome(exit.ok, reader, reader.report(exit.output))
            val refusal = Rules.checkDeletes(count, target, options.maxDeletePercent, options.approvedDeletes)
            return if (outcome is SyncOutcome.Done && refusal != null) SyncOutcome.Blocked(refusal, outcome.report) to count
            else outcome to count
        }

        private suspend fun oneWay(maxDeletes: Int): SyncOutcome {
            val reader = RunReader(task, dryRun = false)
            val exit = run(SyncCommands.oneWay(task, name, dryRun = false, maxDeletes), reader)
            return outcome(exit.ok, reader, reader.report(exit.output))
        }

        private suspend fun syncTwoWay(): SyncOutcome {
            if (firstRun) {
                // Without old lists an interrupted merge simply starts over.
                state.forgetBaseline()
                // bisync refuses a missing folder. Later that is right, now it is just a new task.
                val reader = RunReader(task, dryRun = false)
                if (!run(SyncCommands.createRemoteFolder(task), reader).ok) return SyncOutcome.Failed(reader.problem())
            }
            val outcome = twoWay(dryRun = false, force = false)
            val reason = (outcome as? SyncOutcome.Blocked)?.reason
            if (reason !is BlockReason.TooManyDeletes && reason !is BlockReason.EverythingChanged) return outcome
            val plan = twoWay(dryRun = true, force = true)
            return when {
                plan !is SyncOutcome.Done -> plan
                isAcceptable(reason, plan.report) -> twoWay(dryRun = false, force = true)
                else -> SyncOutcome.Blocked(reason, plan.report)
            }
        }

        /** Whether a run that rclone refused may go on. */
        private fun isAcceptable(reason: BlockReason, plan: SyncReport): Boolean {
            val approved = options.approvedDeletes
            if (approved != null) return plan.count(Change.Kind.Deleted) <= approved
            // In a folder with a single file every edit changes everything. Old versions are kept in the
            // backup folder, so a handful of changes is no reason to bother the user.
            return reason is BlockReason.EverythingChanged && plan.changes.size <= FEW_CHANGES
        }

        private suspend fun twoWay(dryRun: Boolean, force: Boolean): SyncOutcome {
            state.workDir.createDirectories()
            if (!dryRun) {
                try {
                    task.local.createDirectories()
                } catch (_: IOException) {
                    return SyncOutcome.Blocked(BlockReason.FolderMissing(Side.Local))
                }
            }
            val reader = RunReader(task, dryRun, firstRun)
            val command = SyncCommands.twoWay(
                task, state.workDir, name, dryRun, firstRun, maxDeletePercent = options.maxDeletePercent, force = force,
            )
            return outcome(run(command, reader).ok, reader, reader.report())
        }

        private suspend fun run(command: RcloneCommand, reader: RunReader) = rclone.run(command) { message ->
            message.stats?.let(onProgress)
            reader.read(message)
        }

        private fun outcome(ok: Boolean, reader: RunReader, report: SyncReport): SyncOutcome {
            if (ok) return SyncOutcome.Done(report)
            reader.refusal(options.maxDeletePercent)?.let { return SyncOutcome.Blocked(it) }
            val problem = reader.problem()
            return if (problem is Problem.Other && reader.baselineLost()) SyncOutcome.Blocked(BlockReason.BaselineUnusable, report)
            else SyncOutcome.Failed(problem, report)
        }
    }

    private companion object {
        const val FEW_CHANGES = 10
    }
}
