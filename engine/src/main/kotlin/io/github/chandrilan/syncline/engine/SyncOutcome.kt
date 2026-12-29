package io.github.chandrilan.syncline.engine

/** How a run or a preview ended. Values, not texts: the app turns them into a language. */
public sealed interface SyncOutcome {
    /** What was changed, or in a preview what would be changed. */
    public val report: SyncReport

    /** Everything went well. */
    public data class Done(override val report: SyncReport) : SyncOutcome

    /** A rule said no and nothing was changed. [report] then holds the refused plan, if one is known. */
    public data class Blocked(val reason: BlockReason, override val report: SyncReport = SyncReport()) : SyncOutcome

    /** The run started but did not finish. [report] holds what was done until then. The next run continues. */
    public data class Failed(val problem: Problem, override val report: SyncReport = SyncReport()) : SyncOutcome
}

public data class SyncReport(
    val changes: Set<Change> = emptySet(),
    /** Files that both sides changed. */
    val conflicts: Set<String> = emptySet(),
    /** Files that could not be transferred, and the side that lacks them. Empty if the whole run was cut off. */
    val failed: Map<String, Side> = emptyMap(),
    /** Files and folders that stay in the cloud, because the phone takes their name for that of another one. */
    val leftOut: Map<String, Side> = emptyMap(),
) {
    public fun count(kind: Change.Kind, side: Side? = null): Int =
        changes.count { it.kind == kind && (side == null || it.side == side) }
}

/** One file that was written or deleted on [side]. */
public data class Change(val side: Side, val path: String, val kind: Kind) {
    public enum class Kind { Created, Updated, Deleted }
}

/** Why a run must not start, or must not delete. */
public sealed interface BlockReason {
    /** Another run works on the same or an overlapping folder. */
    public data object AlreadyRunning : BlockReason

    /** A killed run left its lock. It expires after two minutes. */
    public data object Locked : BlockReason

    /** Android hides the folder. It would look empty. */
    public data object NoStorageAccess : BlockReason
    public data class FolderMissing(val side: Side) : BlockReason
    public data object NotAFolder : BlockReason
    public data object FolderUnreadable : BlockReason
    public data object FolderReadOnly : BlockReason

    /** The folder on [side] is empty and the run would therefore empty the other one. */
    public data class FolderEmpty(val side: Side) : BlockReason

    /** The run would delete [deletes] of [total] files on [side], more than [limitPercent]. */
    public data class TooManyDeletes(val side: Side, val deletes: Int, val total: Int, val limitPercent: Int) : BlockReason

    /** No file on [side] is as it was. Typical for a replaced storage card or a wrong folder. */
    public data class EverythingChanged(val side: Side) : BlockReason

    /** The last common state is unusable. Only the user may ask for a new merge, see [SyncEngine.reset]. */
    public data object BaselineUnusable : BlockReason
    public data object FoldersOverlap : BlockReason

    /** bisync names its files after both paths, and together they are too long for a file name. */
    public data object PathsTooLong : BlockReason
}

/** Why a run did not finish. */
public sealed interface Problem {
    public data object Network : Problem
    public data object LoginRejected : Problem

    /** The key of an SFTP server is not the one of the first connection. It may be another server that wants the password. */
    public data object ServerChanged : Problem

    /** The server asks to wait. Nextcloud does so after several wrong logins, even if the next one is right. */
    public data object TooManyRequests : Problem
    public data object LocalStorageFull : Problem
    public data object RemoteStorageFull : Problem
    public data object PermissionDenied : Problem

    /** The phone allows 255 bytes for a name, some storages allow more. See [SyncReport.failed] for the files. */
    public data object NameTooLong : Problem

    /** Many SD cards hold no file of 4 GB or more. */
    public data object FileTooLarge : Problem

    /** What is a file on one side is a folder on the other. */
    public data object FileAndFolder : Problem

    /** The storage refuses to set change times, so edits could be missed. */
    public data object ChangeTimeRejected : Problem

    /** A file changed while it was read, or more files vanished than planned. */
    public data object ChangedMeanwhile : Problem
    public data object RcloneNotStarted : Problem

    /** [message] is rclone's own text. */
    public data class Other(val message: String) : Problem
}
