package io.github.chandrilan.syncline.engine

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/** Decides whether a run may start and whether it may delete. */
internal object Rules {
    /** @param hasBaseline whether both sides of a two-way task already had a common state */
    fun checkLocalFolder(state: LocalFolderState, mode: SyncMode, hasBaseline: Boolean): BlockReason? = when (state) {
        LocalFolderState.NoAccess -> BlockReason.NoStorageAccess
        LocalFolderState.NotAFolder -> BlockReason.NotAFolder
        LocalFolderState.Unreadable -> BlockReason.FolderUnreadable
        // A new phone starts without the folder. After the first run its absence means trouble,
        // for example a removed storage card.
        LocalFolderState.Missing ->
            if (mode is SyncMode.Upload || hasBaseline) BlockReason.FolderMissing(Side.Local) else null
        LocalFolderState.ReadOnly -> if (mode is SyncMode.Upload) null else BlockReason.FolderReadOnly
        LocalFolderState.Empty -> if (hasBaseline) BlockReason.FolderEmpty(Side.Local) else null
        LocalFolderState.Filled -> null
    }

    /** bisync needs `<local path>..<remote path><ending>` as a file name, which may have 255 bytes. */
    fun checkPathLength(task: SyncTask): BlockReason? {
        val name = task.local.toString().trim('/') + ".." + task.remote.address
        val tooLong = task.mode is SyncMode.TwoWay && name.toByteArray().size > 255 - ".path1.lst-dry-old".length
        return if (tooLong) BlockReason.PathsTooLong else null
    }

    /**
     * Whether a one-way run may delete what it plans to delete.
     *
     * @param files the files on both sides, from a dry run
     * @param approved number of deletions the user has seen and allowed
     * @param keepsBackups whether deleted files can be brought back
     */
    fun checkDeletes(files: FileCount, target: Side, limitPercent: Int, approved: Int?, keepsBackups: Boolean): BlockReason? = when {
        files.deletes == 0 || approved != null && files.deletes <= approved -> null
        // Whatever the limit is: an empty source is more likely a mistake than a wish.
        files.source == 0 -> BlockReason.FolderEmpty(target.other)
        keepsBackups && files.deletes <= FEW_DELETES -> null
        exceeds(files.deletes, files.target, limitPercent) ->
            BlockReason.TooManyDeletes(target, files.deletes, files.target, limitPercent)
        else -> null
    }

    /** In a small folder every deletion is a large share, so a share alone would stop people all the time. */
    const val FEW_DELETES = 5

    fun exceeds(deletes: Int, total: Int, limitPercent: Int): Boolean = deletes * 100L > limitPercent.toLong() * total

    /** Whether two tasks touch the same files, so that they must not run at the same time. */
    fun overlap(a: SyncTask, b: SyncTask): Boolean =
        a.local.startsWith(b.local) || b.local.startsWith(a.local) ||
            a.remote.remote == b.remote.remote && (isWithin(a.remote.path, b.remote.path) || isWithin(b.remote.path, a.remote.path))

    private fun isWithin(path: String, folder: String) = folder.isEmpty() || path == folder || path.startsWith("$folder/")
}

/** How many files a one-way dry run saw. */
internal data class FileCount(val source: Int, val target: Int, val deletes: Int) {
    companion object {
        /**
         * @param output see [SyncCommands.oneWay]
         * @param deleting rclone also marks files with `-` that a run without deletions leaves alone
         */
        fun of(output: List<String>, deleting: Boolean): FileCount {
            fun count(vararg marks: String) = output.count { it.take(2) in marks }
            return FileCount(source = count("+ ", "* ", "= "), target = count("- ", "* ", "= "), deletes = if (deleting) count("- ") else 0)
        }
    }
}

internal enum class LocalFolderState { NoAccess, Missing, NotAFolder, Unreadable, ReadOnly, Empty, Filled;

    companion object {
        /** @param hasAccess whether Android shows the app what is in the folder */
        fun of(folder: Path, hasAccess: (Path) -> Boolean): LocalFolderState = when {
            // First, because without access Android shows an empty folder instead of an error.
            !hasAccess(folder) -> NoAccess
            !Files.exists(folder) -> Missing
            !Files.isDirectory(folder) -> NotAFolder
            !Files.isReadable(folder) -> Unreadable
            else -> try {
                val empty = Files.newDirectoryStream(folder).use { !it.iterator().hasNext() }
                if (!Files.isWritable(folder)) ReadOnly else if (empty) Empty else Filled
            } catch (_: IOException) {
                Unreadable
            }
        }
    }
}

/** Android's rules for paths. */
public object AndroidPaths {
    private val shared = listOf("/sdcard", "/storage", "/mnt/sdcard").map { Paths.get(it) }

    /**
     * Whether Android hides [path] from the app unless it may access all files. The app's own folders below
     * `Android/data` and `Android/media` are always visible.
     */
    public fun needsAllFilesAccess(path: Path, packageName: String): Boolean {
        if (shared.none { path.startsWith(it) }) return false
        // Whole names, or the folder of "syncline.debug" would count as one of "syncline".
        val names = path.map { it.toString() }
        return names.windowed(3).none { (android, kind, name) ->
            android == "Android" && (kind == "data" || kind == "media") && name == packageName
        }
    }
}
