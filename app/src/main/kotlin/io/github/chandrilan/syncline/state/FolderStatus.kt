package io.github.chandrilan.syncline.state

import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.engine.rclone.RcloneStats
import io.github.chandrilan.syncline.sync.needsPreview

/** What a task is doing, in the terms of the user. */
sealed interface FolderStatus {
    /** Set up, but nothing has run yet. */
    data object New : FolderStatus
    data class UpToDate(val at: Long) : FolderStatus

    /** @property live what is moving right now, null before rclone has said anything */
    data class Running(val run: RunEntity, val live: RcloneStats? = null) : FolderStatus

    /** Goes on by itself. */
    data class Waiting(val reason: WaitReason) : FolderStatus

    /** The user has to decide something. [run] is the one that found out, if there was one. */
    data class NeedsYou(val reason: Reason, val run: RunEntity? = null) : FolderStatus

    /** Both sides changed [count] files. */
    data class Conflicts(val count: Int) : FolderStatus
    data object Paused : FolderStatus

    /** Cut off. The next run continues. */
    data class Stopped(val at: Long) : FolderStatus

    /** Whether it is the user's turn. The only thing that is allowed to be orange. */
    val isYourTurn: Boolean get() = this is NeedsYou || this is Conflicts
}

sealed interface WaitReason {
    /** Android has not started it yet. */
    data object Android : WaitReason
    data object Wifi : WaitReason
    data object Charger : WaitReason
    data object Online : WaitReason

    /** A problem that passes. */
    data class Problem(val reason: Reason) : WaitReason
}

/** The state of the phone that runs may wait for. */
data class Conditions(val online: Boolean = true, val unmetered: Boolean = true, val charging: Boolean = true)

object Statuses {
    /** Problems that end without the user, as long as something starts the next run. */
    val PASSING = setOf(Reason.AlreadyRunning, Reason.Locked, Reason.Network, Reason.TooManyRequests, Reason.ChangedMeanwhile)

    /**
     * @param runs the current runs of the task, see `RunDao.observeCurrent`
     * @param startsByItself whether a schedule or new files start the task
     * @param conflicts files with several versions in the local folder
     */
    fun of(task: TaskEntity, runs: List<RunEntity>, startsByItself: Boolean, conflicts: Int, now: Conditions, live: Map<Long, RcloneStats> = emptyMap()): FolderStatus {
        val run = runs.firstOrNull { it.state == RunState.Running } ?: runs.maxByOrNull { it.id }
        return when {
            run?.state == RunState.Running -> FolderStatus.Running(run, live[run.id])
            task.loginRejected -> FolderStatus.NeedsYou(Reason.LoginRejected, run)
            task.needsPreview() && run?.state != RunState.Failed -> {
                // Another problem, such as a missing folder, has to be solved first. The preview would show it anyway.
                FolderStatus.NeedsYou(Reason.NeedsPreview)
            }
            run?.state == RunState.Waiting && !task.paused -> FolderStatus.Waiting(waitsFor(run, now))
            run?.state == RunState.Blocked || run?.state == RunState.Failed -> {
                val reason = run.reason ?: Reason.Other
                if (reason in PASSING && startsByItself && !task.paused) FolderStatus.Waiting(WaitReason.Problem(reason))
                else FolderStatus.NeedsYou(reason, run)
            }
            conflicts > 0 -> FolderStatus.Conflicts(conflicts)
            task.paused -> FolderStatus.Paused
            run == null -> FolderStatus.New
            run.state == RunState.Interrupted -> FolderStatus.Stopped(run.finishedAt ?: run.startedAt)
            else -> FolderStatus.UpToDate(run.finishedAt ?: run.startedAt)
        }
    }

    fun waitsFor(run: RunEntity, now: Conditions): WaitReason = when {
        !now.online -> WaitReason.Online
        run.wifiOnly && !now.unmetered -> WaitReason.Wifi
        run.chargingOnly && !now.charging -> WaitReason.Charger
        run.reason != null -> WaitReason.Problem(run.reason)
        else -> WaitReason.Android
    }

    /** The answer to the only question of the start page. */
    fun headline(folders: List<FolderStatus>): Headline = when {
        folders.isEmpty() -> Headline.Empty
        folders.any { it.isYourTurn } -> Headline.YourTurn(folders.count { it.isYourTurn }, others = folders.any { !it.isYourTurn })
        folders.any { it is FolderStatus.Running } -> Headline.Running(folders.count { it is FolderStatus.Running })
        folders.any { it is FolderStatus.Waiting } -> Headline.Waiting
        folders.all { it is FolderStatus.Paused } -> Headline.Paused
        // Nothing may be called safe that was never copied.
        folders.any { it is FolderStatus.New || it is FolderStatus.Stopped } -> Headline.NotYet
        else -> Headline.Safe
    }
}

sealed interface Headline {
    data object Empty : Headline
    data object Safe : Headline
    data object Waiting : Headline
    data object Paused : Headline
    data object NotYet : Headline
    data class Running(val count: Int) : Headline
    data class YourTurn(val count: Int, val others: Boolean) : Headline
}
