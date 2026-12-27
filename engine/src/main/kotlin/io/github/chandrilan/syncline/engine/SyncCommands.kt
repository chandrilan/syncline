package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.rclone.RcloneCommand
import java.nio.file.Path

/** Turns tasks into rclone commands. */
internal object SyncCommands {
    /**
     * Ending of unfinished downloads. rclone's own `.partial` could be a real file of the user, this
     * cannot, so it is safe to leave out of every sync.
     */
    const val PARTIAL_SUFFIX = ".syncline-part"

    /**
     * A one-way run. The lines on standard output list every file: `+` new, `*` changed, `-` to delete,
     * `=` same, `!` error.
     *
     * @param maxDeletes how many files the target may lose. Ignored if the mode never deletes.
     * @param run name of this run, keeps its backups apart from those of other runs
     */
    fun oneWay(task: SyncTask, run: String, dryRun: Boolean, maxDeletes: Int): RcloneCommand {
        val (delete, backup) = when (val mode = task.mode) {
            is SyncMode.Upload -> mode.delete to mode.backup?.let { it.address.child(run) }
            is SyncMode.Download -> mode.delete to mode.backup?.let { it.toString().child(run) }
            is SyncMode.TwoWay -> error("not a one-way task")
        }
        val local = task.local.toString()
        val remote = task.remote.address
        return command {
            add(if (delete) "sync" else "copy")
            addAll(if (task.mode is SyncMode.Upload) listOf(local, remote) else listOf(remote, local))
            option("--combined", "-")
            if (delete && !dryRun) option("--max-delete", "$maxDeletes")
            if (backup != null) option("--backup-dir", backup)
            if (dryRun) add("--dry-run")
            common(task)
        }
    }

    /**
     * A two-way run. Path 1 is the local folder, path 2 the remote one.
     *
     * @param firstRun merges both sides without a common state. Deletes nothing.
     * @param maxDeletePercent share of files that one side may lose
     * @param force skips the checks for too many deletions and for "everything changed"
     */
    fun twoWay(
        task: SyncTask, workDir: Path, run: String, dryRun: Boolean, firstRun: Boolean, maxDeletePercent: Int, force: Boolean,
    ): RcloneCommand {
        val mode = task.mode as SyncMode.TwoWay
        return command {
            addAll(listOf("bisync", task.local.toString(), task.remote.address))
            option("--workdir", workDir.toString())
            // Retry after minor errors and continue after an interrupted run, both without a new merge.
            addAll(listOf("--resilient", "--recover"))
            // The lock of a killed process expires. rclone renews its own while it runs.
            option("--max-lock", "2m")
            // Size and time decide. Hashing every local file on each run would drain the battery.
            add("--ignore-listing-checksum")
            option("--max-delete", "$maxDeletePercent")
            option(
                "--conflict-resolve",
                when (mode.conflicts) {
                    ConflictRule.KeepBoth -> "none"
                    ConflictRule.PreferNewer -> "newer"
                    ConflictRule.PreferLocal -> "path1"
                    ConflictRule.PreferRemote -> "path2"
                },
            )
            option("--conflict-loser", "num")
            option("--backup-dir1", mode.localBackup.toString().child(run))
            option("--backup-dir2", mode.remoteBackup.address.child(run))
            if (firstRun) addAll(listOf("--resync", "--resync-mode", "newer"))
            if (force) add("--force")
            if (dryRun) add("--dry-run")
            // First, so that no filter of the user hides it.
            option("--filter", "+ /$PLACEHOLDER")
            common(task)
        }
    }

    /** Lists what differs between both sides, see [oneWay] for the output. Changes nothing, whatever the task may do. */
    fun compare(task: SyncTask): RcloneCommand = command {
        val sides = listOf(task.local.toString(), task.remote.address)
        // Not "check": that reads every file on the phone.
        add("sync")
        addAll(if (task.mode is SyncMode.Download) sides.reversed() else sides)
        add("--dry-run")
        option("--combined", "-")
        common(task)
    }

    fun createRemoteFolder(task: SyncTask): RcloneCommand = command {
        addAll(listOf("mkdir", task.remote.address, "--use-json-log"))
    }

    fun createPlaceholder(task: SyncTask): RcloneCommand = command {
        addAll(listOf("touch", task.remote.address.child(PLACEHOLDER), "--use-json-log"))
    }

    fun deletePlaceholder(task: SyncTask): RcloneCommand = command {
        addAll(listOf("deletefile", task.remote.address.child(PLACEHOLDER), "--use-json-log"))
    }

    private fun MutableList<String>.common(task: SyncTask) {
        addAll(listOf("--use-json-log", "--log-level", "INFO", "--color", "NEVER"))
        addAll(listOf("--stats", "1s", "--stats-log-level", "NOTICE"))
        // One attempt per run. A second one after an error is a new run with new checks.
        option("--retries", "1")
        // Uploads in pieces retry on two levels, so the default of 10 means 100 attempts and several minutes
        // without a network. The next run makes up for it anyway.
        option("--low-level-retries", "3")
        // The phone takes "a.jpg" and "A.jpg" for one file, most storages do not. A new case counts as a new name for the
        // same file, and of two such files in the cloud the second one is left out. An upload never writes to the phone.
        if (task.mode !is SyncMode.Upload) addAll(listOf("--ignore-case-sync", "--fix-case"))
        option("--partial-suffix", PARTIAL_SUFFIX)
        option("--filter", "- *$PARTIAL_SUFFIX")
        for (name in listOf(BACKUP_FOLDER, VISIBLE_BACKUP_FOLDER, HIDDEN_BACKUP_FOLDER)) option("--filter", "- $name/**")
        for (folder in nestedBackups(task)) option("--filter", "- /${escapeGlob(folder)}/**")
        for (filter in task.filters) option("--filter", (if (filter.include) "+ " else "- ") + filter.pattern)
    }

    /** Backup folders inside the synced folder, relative to it. They must not be synced themselves. */
    private fun nestedBackups(task: SyncTask): Set<String> {
        val local: Path?
        val remote: RemoteFolder?
        when (val mode = task.mode) {
            is SyncMode.Upload -> { local = null; remote = mode.backup }
            is SyncMode.Download -> { local = mode.backup; remote = null }
            is SyncMode.TwoWay -> { local = mode.localBackup; remote = mode.remoteBackup }
        }
        return buildSet {
            if (local != null && local != task.local && local.startsWith(task.local)) add(task.local.relativize(local).joinToString("/"))
            if (remote != null && remote.remote == task.remote.remote && remote.isInside(task.remote)) {
                add(remote.path.removePrefix(task.remote.path).trimStart('/'))
            }
        }
    }

    private fun RemoteFolder.isInside(folder: RemoteFolder) =
        path != folder.path && (folder.path.isEmpty() || path.startsWith(folder.path + "/"))

    private fun escapeGlob(path: String) = path.replace(Regex("""[*?\[\]{}\\]""")) { "\\" + it.value }

    private fun command(build: MutableList<String>.() -> Unit) = RcloneCommand(buildList(build))

    private fun MutableList<String>.option(name: String, value: String) {
        add(name)
        add(value)
    }

    private fun String.child(name: String) = if (endsWith(":") || endsWith("/")) this + name else "$this/$name"
}
