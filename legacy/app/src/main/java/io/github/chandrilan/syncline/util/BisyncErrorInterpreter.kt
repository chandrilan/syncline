package io.github.chandrilan.syncline.util

import androidx.annotation.StringRes
import io.github.chandrilan.syncline.R

/**
 * The known reasons why rclone bisync refuses to run, recognised from its log messages.
 * Path 1 is always the local folder, Path 2 the remote (see Rclone.sync).
 */
enum class BisyncIssue(@StringRes val messageRes: Int) {
    TOO_MANY_DELETES(R.string.bisync_issue_too_many_deletes),
    ALL_FILES_CHANGED(R.string.bisync_issue_all_changed),
    EMPTY_LOCAL(R.string.bisync_issue_empty_local),
    EMPTY_REMOTE(R.string.bisync_issue_empty_remote),
    LOCKED(R.string.bisync_issue_locked),
    NEEDS_RESET(R.string.bisync_issue_needs_reset),
    OVERLAPPING_PATHS(R.string.bisync_issue_overlap),
    MODTIME(R.string.bisync_issue_modtime),
    LISTING_ERRORS(R.string.bisync_issue_listing_errors)
}

object BisyncErrorInterpreter {

    /**
     * Returns the most specific issue found in the given rclone messages, or null if none is known.
     * The order matters: a specific cause wins over the generic abort messages that follow it.
     */
    fun interpret(messages: List<String>): BisyncIssue? {
        val text = messages.joinToString("\n")
        return when {
            // rclone also aborts when every file on one side changed, which looks like a replaced storage.
            text.contains("all files were changed", ignoreCase = true) -> BisyncIssue.ALL_FILES_CHANGED
            text.contains("Safety abort", ignoreCase = true) ||
                text.contains("too many deletes", ignoreCase = true) -> BisyncIssue.TOO_MANY_DELETES
            text.contains("Empty current Path1 listing", ignoreCase = true) ||
                text.contains("Empty prior Path1 listing", ignoreCase = true) -> BisyncIssue.EMPTY_LOCAL
            text.contains("Empty current Path2 listing", ignoreCase = true) ||
                text.contains("Empty prior Path2 listing", ignoreCase = true) -> BisyncIssue.EMPTY_REMOTE
            text.contains("prior lock file found", ignoreCase = true) -> BisyncIssue.LOCKED
            text.contains("Overlapping paths", ignoreCase = true) -> BisyncIssue.OVERLAPPING_PATHS
            text.contains("cannot find prior Path1 or Path2 listings", ignoreCase = true) ||
                text.contains("Must run --resync", ignoreCase = true) -> BisyncIssue.NEEDS_RESET
            text.contains("modification time", ignoreCase = true) ||
                text.contains("chtimes", ignoreCase = true) -> BisyncIssue.MODTIME
            text.contains("errors while building listings", ignoreCase = true) -> BisyncIssue.LISTING_ERRORS
            else -> null
        }
    }
}
