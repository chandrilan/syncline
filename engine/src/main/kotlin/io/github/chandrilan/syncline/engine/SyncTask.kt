package io.github.chandrilan.syncline.engine

import java.nio.file.Path

/** What to sync. Compared by value, so any change to a task is a different task. */
public data class SyncTask(
    val local: Path,
    val remote: RemoteFolder,
    val mode: SyncMode,
    val filters: List<Filter> = emptyList(),
    val backup: BackupFolders? = null,
)

/** A folder on a configured rclone remote, for example `cloud:Photos`. */
public data class RemoteFolder(val remote: String, val path: String) {
    init {
        require(remote.isNotEmpty() && ':' !in remote && !remote.startsWith("-")) { "invalid remote name" }
    }

    /** The way rclone writes it. */
    val address: String get() = "$remote:$path"
}

/** The direction, and for one-way runs whether files may be deleted on the target. */
public sealed interface SyncMode {
    /** Local to remote. */
    public data class Upload(val delete: Boolean) : SyncMode

    /** Remote to local. */
    public data class Download(val delete: Boolean) : SyncMode

    /** Both directions (rclone bisync). */
    public data class TwoWay(val conflicts: ConflictRule = ConflictRule.KeepBoth) : SyncMode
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

/** Where deleted and overwritten files go. Each folder must lie outside the synced folder. */
public data class BackupFolders(val local: Path, val remote: RemoteFolder)
