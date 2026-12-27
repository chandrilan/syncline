package io.github.chandrilan.syncline.engine

import java.nio.file.Path

/** What to sync. Compared by value, so any change to a task is a different task. */
public data class SyncTask(
    val local: Path,
    val remote: RemoteFolder,
    val mode: SyncMode,
    val filters: List<Filter> = emptyList(),
) {
    init {
        require(local.isAbsolute && local == local.normalize()) { "local folder must be a plain absolute path" }
    }
}

/** A folder on a configured rclone remote, for example `cloud:Photos`. The empty path is the whole remote. */
public data class RemoteFolder(val remote: String, val path: String) {
    init {
        require(remote.isNotEmpty() && ':' !in remote && !remote.startsWith("-")) { "invalid remote name" }
        require(path == path.trim('/')) { "remote path must not start or end with a slash" }
    }

    /** The way rclone writes it. */
    val address: String get() = "$remote:$path"
}

/**
 * Name of the folder that keeps what runs delete or overwrite. No task ever syncs a folder of this name, or the
 * backups of one task would travel with another task, or to another phone.
 */
public const val BACKUP_FOLDER: String = ".syncline-backup"

/** The backup folder that the user put into a folder of a storage, see [BackupPlace]. No task syncs it either. */
public const val VISIBLE_BACKUP_FOLDER: String = "Syncline-Backup"

/** The same at the top of a storage. */
public const val HIDDEN_BACKUP_FOLDER: String = ".syncline"

/** Stands in an empty folder for a moment, see [SyncEngine]. */
internal const val PLACEHOLDER: String = ".syncline-empty"

/** The direction, and whether files may be deleted or overwritten without a copy. */
public sealed interface SyncMode {
    /** Whether files can disappear on the target. */
    public val mayDelete: Boolean
        get() = when (this) {
            is Upload -> delete
            is Download -> delete
            is TwoWay -> true
        }

    /** Whether everything that is deleted or overwritten can be brought back. */
    public val keepsBackups: Boolean
        get() = when (this) {
            is Upload -> backup != null
            is Download -> backup != null
            is TwoWay -> true
        }

    /** Local to remote. [backup] receives deleted and overwritten remote files. */
    public data class Upload(val delete: Boolean, val backup: RemoteFolder? = null) : SyncMode

    /** Remote to local. [backup] receives deleted and overwritten local files. */
    public data class Download(val delete: Boolean, val backup: Path? = null) : SyncMode

    /**
     * Both directions (rclone bisync). The backup folders are not optional: the first run merges two
     * folders that never met, and where both have a file the older version is replaced.
     */
    public data class TwoWay(
        val localBackup: Path,
        val remoteBackup: RemoteFolder,
        val conflicts: ConflictRule = ConflictRule.KeepBoth,
    ) : SyncMode
}

/**
 * Which version keeps the original name after both sides changed a file. The other version is always
 * renamed, never deleted: rclone's `--conflict-loser delete` can remove both.
 */
public enum class ConflictRule { KeepBoth, PreferNewer, PreferLocal, PreferRemote }

/** An rclone filter rule. The first matching rule wins. */
public data class Filter(val include: Boolean, val pattern: String) {
    init {
        require(pattern.isNotBlank() && pattern.none { it == '\n' || it == '\r' }) { "invalid filter" }
    }
}

/** One of the two folders of a task. */
public enum class Side {
    Local, Remote;

    public val other: Side get() = if (this == Local) Remote else Local
}
