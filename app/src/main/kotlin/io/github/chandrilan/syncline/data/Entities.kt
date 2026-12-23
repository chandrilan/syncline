package io.github.chandrilan.syncline.data

import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.PrimaryKey
import io.github.chandrilan.syncline.engine.ConflictRule
import io.github.chandrilan.syncline.engine.Side

enum class Direction { Upload, Download, TwoWay }

/** A folder pair and how to keep it in sync. */
@Entity(tableName = "task")
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val localPath: String,
    /** Name of the storage in rclone.conf. */
    val remote: String,
    val remotePath: String,
    val direction: Direction,
    /** Whether a one-way task may delete on its target. Two-way tasks always carry deletions over. */
    val delete: Boolean = false,
    /** Receives local files that are deleted or overwritten. Needed for two-way tasks. */
    val localBackup: String? = null,
    /** The same on the storage, as a path on [remote]. */
    val remoteBackup: String? = null,
    val conflicts: ConflictRule = ConflictRule.KeepBoth,
    /** One rule per line, `+ pattern` or `- pattern`. */
    val filters: String = "",
    val maxDeletePercent: Int = DEFAULT_MAX_DELETE_PERCENT,
    /** Run shortly after files appear or change in the local folder. */
    val watch: Boolean = false,
    val watchWifiOnly: Boolean = false,
    val watchChargingOnly: Boolean = false,
    /** What the user saw a preview of and agreed to, see `approvalKey`. */
    val approvedSetup: String? = null,
    /** Deletions that the user allowed for the next run. */
    val approvedDeletes: Int? = null,
    /** The storage refused the login. Nothing runs by itself until the user acts, or the server locks him out. */
    val loginRejected: Boolean = false,
    /** Nothing starts by itself. Runs by hand still work. */
    val paused: Boolean = false,
    /** Id of the task that starts once this one succeeded, see `FollowUps`. */
    val followUp: Long? = null,
) {
    companion object {
        const val DEFAULT_MAX_DELETE_PERCENT = 25
    }
}

enum class ScheduleKind { Daily, Interval }

@Entity(
    tableName = "schedule",
    foreignKeys = [ForeignKey(TaskEntity::class, ["id"], ["taskId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("taskId")],
)
data class ScheduleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val kind: ScheduleKind,
    /** For [ScheduleKind.Daily]: minutes after midnight. */
    val minuteOfDay: Int = 0,
    /** For [ScheduleKind.Interval]. */
    val intervalMinutes: Int = 0,
    val wifiOnly: Boolean = false,
    val chargingOnly: Boolean = false,
    val enabled: Boolean = true,
    /** When the next run is due, in milliseconds since 1970. */
    val nextAt: Long? = null,
)

/** What started a run. */
enum class Trigger { Manual, Schedule, NewFiles, FollowUp }

enum class RunState {
    /** Waits for Android, the network, the charger or the next attempt. */
    Waiting,
    Running,
    Succeeded,

    /** A rule said no and nothing was changed. */
    Blocked,
    Failed,

    /** Stopped before it was done, by Android or the user. */
    Interrupted,
}

/** One run or preview: the history, and while it runs the progress. */
@Entity(
    tableName = "run",
    foreignKeys = [ForeignKey(TaskEntity::class, ["id"], ["taskId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("taskId")],
)
data class RunEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val trigger: Trigger,
    val preview: Boolean = false,
    /** For a preview: the `approvalKey` of the task it showed. */
    val setup: String? = null,
    val wifiOnly: Boolean = false,
    val chargingOnly: Boolean = false,
    val state: RunState,
    val startedAt: Long,
    /** How often this run was started again after a problem that may pass. */
    val attempt: Int = 0,
    val finishedAt: Long? = null,
    val reason: Reason? = null,
    /** The side that [reason] is about. */
    val reasonSide: Side? = null,
    val reasonDeletes: Int? = null,
    val reasonTotal: Int? = null,
    /** rclone's own text, for [Reason.Other]. */
    val message: String? = null,
    val bytes: Long = 0,
    val totalBytes: Long = 0,
    val transfers: Long = 0,
    val totalTransfers: Long = 0,
    val created: Int = 0,
    val updated: Int = 0,
    val deleted: Int = 0,
    val conflicts: Int = 0,
    /** Whether the user was told about the problem of this run. */
    val told: Boolean = false,
)

enum class ChangeKind {
    Created, Updated, Deleted, Conflict,

    /** Could not be transferred. The side is the one that lacks the file. */
    Failed,

    /** Stays in the cloud, because the phone already has a file whose name differs only in case. */
    LeftOut,
}

/** One file that a run touched. */
@Entity(
    tableName = "change",
    primaryKeys = ["runId", "side", "path", "kind"],
    foreignKeys = [ForeignKey(RunEntity::class, ["id"], ["runId"], onDelete = ForeignKey.CASCADE)],
)
data class ChangeEntity(
    val runId: Long,
    val side: Side,
    val path: String,
    val kind: ChangeKind,
)

/** Why a run was blocked or failed. The texts come with the interface. */
enum class Reason {
    AlreadyRunning, Locked, NoStorageAccess, FolderMissing, NotAFolder, FolderUnreadable, FolderReadOnly,
    FolderEmpty, TooManyDeletes, EverythingChanged, BaselineUnusable, FoldersOverlap, PathsTooLong,

    /** The first two-way run needs a preview that the user agreed to. */
    NeedsPreview,
    Network, LoginRejected, TooManyRequests, LocalStorageFull, RemoteStorageFull, PermissionDenied,
    ChangeTimeRejected, ChangedMeanwhile, RcloneNotStarted, NameTooLong, FileTooLarge, FileAndFolder, Other,

    /** An SFTP server showed another key than at first. */
    ServerChanged,

    /** The run went well, but a comparison still found files that differ, [RunEntity.reasonTotal] of them. */
    SidesDiffer,
}

enum class EventKind {
    /** A schedule started a run. */
    Start,

    /** A run by itself had to wait unusually long after it was started. */
    Wait,

    /** Both sides were compared after a run. */
    Comparison,

    /** A run still waits after days, and the user was told. */
    Stuck,
}

/** Why something started late. Android does not say, so it is what the state of the phone suggests. */
enum class Cause {
    PhoneOff,

    /** The user ended the app in the settings of Android, which also ends everything it planned. */
    ForceStopped,

    /** Android restricts the app to save power. */
    Battery,
    PowerSaving,

    /** The task only runs on Wi-Fi or while charging. */
    Conditions,
    Unknown,
}

/** What the app noted about its own reliability. */
@Entity(
    tableName = "event",
    foreignKeys = [ForeignKey(TaskEntity::class, ["id"], ["taskId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("taskId"), Index("at")],
)
data class EventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val kind: EventKind,
    val at: Long,
    /** When it should have happened. */
    val dueAt: Long? = null,
    /** Null if it was in time. */
    val cause: Cause? = null,
    /** Further times of the schedule that passed until then. */
    val skipped: Int = 0,
    /** For [EventKind.Comparison]: how many files there are, and how many of them differ. */
    val files: Int = 0,
    val differing: Int = 0,
    /** Some of the files that differ, one per line. */
    val paths: String = "",
    /** Whether the user got a notification. */
    val told: Boolean = false,
)
