package io.github.chandrilan.syncline.util

import androidx.annotation.StringRes
import io.github.chandrilan.syncline.R
import java.io.File

/**
 * Something that makes a bisync run unsafe before rclone even starts.
 * [argument] is inserted into the message.
 */
class BisyncProblem(@StringRes val messageRes: Int, val argument: String = "")

/**
 * Checks that decide whether bisync may run. They matter because an unavailable or unreadable
 * folder looks the same as an empty one, and an empty side makes bisync refuse to run.
 */
object BisyncPreflight {

    /**
     * Whether Android hides this path from the app unless it may access all files.
     * Files in the app's own folders below Android/data or Android/media are always accessible.
     */
    fun needsAllFilesAccess(path: String, packageName: String): Boolean {
        val p = path.trimEnd('/')
        val shared = p == "/sdcard" || p.startsWith("/sdcard/") ||
            p == "/storage" || p.startsWith("/storage/") || p.startsWith("/mnt/sdcard")
        if (!shared) {
            return false
        }
        val own = p.contains("/Android/data/$packageName") || p.contains("/Android/media/$packageName")
        return !own
    }

    /**
     * Checks the local folder (Path 1). A missing folder is created, because the first run on a
     * fresh install legitimately starts from nothing.
     */
    fun checkLocalFolder(localPath: String, hasAllFilesAccess: Boolean, packageName: String): BisyncProblem? {
        if (localPath.isBlank()) {
            return BisyncProblem(R.string.bisync_precheck_local_missing, localPath)
        }
        if (needsAllFilesAccess(localPath, packageName) && !hasAllFilesAccess) {
            return BisyncProblem(R.string.bisync_precheck_no_storage_access)
        }
        val folder = File(localPath)
        if (!folder.exists() && !folder.mkdirs()) {
            return BisyncProblem(R.string.bisync_precheck_local_missing, localPath)
        }
        if (!folder.isDirectory) {
            return BisyncProblem(R.string.bisync_precheck_local_not_dir, localPath)
        }
        if (folder.list() == null || !folder.canRead() || !folder.canWrite()) {
            return BisyncProblem(R.string.bisync_precheck_local_unreadable, localPath)
        }
        return null
    }

    /**
     * Precision of file times in the output of `rclone backend features`. rclone reports an absurdly
     * large precision (100 years in nanoseconds) for remotes without modification times.
     */
    fun supportsModTime(precisionNanos: Double): Boolean {
        return precisionNanos < MODTIME_NOT_SUPPORTED_NANOS
    }

    private const val MODTIME_NOT_SUPPORTED_NANOS = 1.0e18
}
