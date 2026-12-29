package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.ChangeEntity
import io.github.chandrilan.syncline.data.ChangeKind
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.engine.BlockReason
import io.github.chandrilan.syncline.engine.Change
import io.github.chandrilan.syncline.engine.Filter
import io.github.chandrilan.syncline.engine.Problem
import io.github.chandrilan.syncline.engine.RemoteFolder
import io.github.chandrilan.syncline.engine.Side
import io.github.chandrilan.syncline.engine.SyncMode
import io.github.chandrilan.syncline.engine.SyncOptions
import io.github.chandrilan.syncline.engine.SyncOutcome
import io.github.chandrilan.syncline.engine.SyncTask
import java.nio.file.Paths

/** The stored task as the engine wants it. Throws if it is invalid. */
fun TaskEntity.toSyncTask(): SyncTask {
    fun local(path: String) = Paths.get(path).normalize()
    fun remoteFolder(path: String) = RemoteFolder(remote, path.trim('/'))
    val mode = when (direction) {
        Direction.Upload -> SyncMode.Upload(delete, remoteBackup?.let(::remoteFolder))
        Direction.Download -> SyncMode.Download(delete, localBackup?.let(::local))
        Direction.TwoWay -> SyncMode.TwoWay(
            localBackup = local(requireNotNull(localBackup) { "a two-way task needs a local backup folder" }),
            remoteBackup = remoteFolder(requireNotNull(remoteBackup) { "a two-way task needs a backup folder on the storage" }),
            conflicts = conflicts,
        )
    }
    return SyncTask(local(localPath), remoteFolder(remotePath), mode, parseFilters(filters))
}

fun parseFilters(text: String): List<Filter> = text.lines().filter { it.isNotBlank() }.map { line ->
    require(line.startsWith("+ ") || line.startsWith("- ")) { "a filter starts with '+ ' or '- ': $line" }
    Filter(include = line.startsWith("+"), pattern = line.drop(2))
}

fun TaskEntity.options(): SyncOptions = SyncOptions(maxDeletePercent, approvedDeletes)

/**
 * What a preview has to be agreed to again for: other folders, another direction or other filters. A backup
 * folder, a name or a schedule may change without one.
 */
fun TaskEntity.approvalKey(): String =
    listOf(localPath, remote, remotePath.trim('/'), direction.name, delete.toString(), filters.trim()).joinToString("\u0000")

/** The first run of a two-way task merges two folders that never met, and other tasks may delete. The user has to see both first. */
fun TaskEntity.needsPreview(): Boolean = (direction == Direction.TwoWay || delete) && approvedSetup != approvalKey()

/** The task after its folders lead to other files. Whatever the user agreed to was about the old ones. */
fun TaskEntity.askAgain(): TaskEntity = copy(approvedSetup = null, approvedDeletes = null)

/** Fills in how a run ended. */
fun RunEntity.finished(outcome: SyncOutcome, now: Long): RunEntity {
    val counted = copy(
        finishedAt = now,
        created = outcome.report.count(Change.Kind.Created),
        updated = outcome.report.count(Change.Kind.Updated),
        deleted = outcome.report.count(Change.Kind.Deleted),
        conflicts = outcome.report.conflicts.size,
    )
    return when (outcome) {
        is SyncOutcome.Done -> counted.copy(state = RunState.Succeeded)
        is SyncOutcome.Blocked -> counted.copy(state = RunState.Blocked).because(outcome.reason)
        is SyncOutcome.Failed -> counted.copy(state = RunState.Failed).because(outcome.problem)
    }
}

private fun RunEntity.because(block: BlockReason): RunEntity = when (block) {
    BlockReason.AlreadyRunning -> copy(reason = Reason.AlreadyRunning)
    BlockReason.Locked -> copy(reason = Reason.Locked)
    BlockReason.NoStorageAccess -> copy(reason = Reason.NoStorageAccess)
    is BlockReason.FolderMissing -> copy(reason = Reason.FolderMissing, reasonSide = block.side)
    BlockReason.NotAFolder -> copy(reason = Reason.NotAFolder)
    BlockReason.FolderUnreadable -> copy(reason = Reason.FolderUnreadable)
    BlockReason.FolderReadOnly -> copy(reason = Reason.FolderReadOnly)
    is BlockReason.FolderEmpty -> copy(reason = Reason.FolderEmpty, reasonSide = block.side)
    is BlockReason.TooManyDeletes ->
        copy(reason = Reason.TooManyDeletes, reasonSide = block.side, reasonDeletes = block.deletes, reasonTotal = block.total)
    is BlockReason.EverythingChanged -> copy(reason = Reason.EverythingChanged, reasonSide = block.side)
    BlockReason.BaselineUnusable -> copy(reason = Reason.BaselineUnusable)
    BlockReason.FoldersOverlap -> copy(reason = Reason.FoldersOverlap)
    BlockReason.PathsTooLong -> copy(reason = Reason.PathsTooLong)
}

private fun RunEntity.because(problem: Problem): RunEntity = copy(
    reason = problem.asReason(),
    reasonSide = when (problem) {
        Problem.LocalStorageFull -> Side.Local
        Problem.RemoteStorageFull -> Side.Remote
        else -> reasonSide
    },
    message = (problem as? Problem.Other)?.message ?: message,
)

fun Problem.asReason(): Reason = when (this) {
    Problem.Network -> Reason.Network
    Problem.LoginRejected -> Reason.LoginRejected
    Problem.ServerChanged -> Reason.ServerChanged
    Problem.TooManyRequests -> Reason.TooManyRequests
    Problem.LocalStorageFull -> Reason.LocalStorageFull
    Problem.RemoteStorageFull -> Reason.RemoteStorageFull
    Problem.PermissionDenied -> Reason.PermissionDenied
    Problem.ChangeTimeRejected -> Reason.ChangeTimeRejected
    Problem.NameTooLong -> Reason.NameTooLong
    Problem.FileTooLarge -> Reason.FileTooLarge
    Problem.FileAndFolder -> Reason.FileAndFolder
    Problem.ChangedMeanwhile -> Reason.ChangedMeanwhile
    Problem.RcloneNotStarted -> Reason.RcloneNotStarted
    is Problem.Other -> Reason.Other
}

/** The files of a report as rows of the history. */
fun SyncOutcome.changeRows(runId: Long): List<ChangeEntity> =
    report.changes.map { ChangeEntity(runId, it.side, it.path, ChangeKind.valueOf(it.kind.name)) } +
        report.conflicts.map { ChangeEntity(runId, Side.Local, it, ChangeKind.Conflict) } +
        report.failed.map { (path, side) -> ChangeEntity(runId, side, path, ChangeKind.Failed) } +
        report.leftOut.map { (path, side) -> ChangeEntity(runId, side, path, ChangeKind.LeftOut) }
