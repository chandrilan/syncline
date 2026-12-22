package io.github.chandrilan.syncline.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BisyncErrorInterpreterTest {

    @Test
    fun recognisesTooManyDeletes() {
        val messages = listOf(
            "Safety abort too many deletes (>50%, 12 of 20) on Path1 \"/storage/emulated/0/Docs\". Run with --force if desired.",
            " Bisync aborted. Must run --resync to recover."
        )
        // The specific cause wins over the generic abort that follows it.
        assertEquals(BisyncIssue.TOO_MANY_DELETES, BisyncErrorInterpreter.interpret(messages))
    }

    @Test
    fun recognisesAllFilesChanged() {
        // Seen with real rclone: the object field is "Safety abort", the message follows it.
        val messages = listOf("Safety abort all files were changed on Path1 \"/x/p1/\". Run with --force if desired.")
        assertEquals(BisyncIssue.ALL_FILES_CHANGED, BisyncErrorInterpreter.interpret(messages))
    }

    @Test
    fun recognisesEmptyLocalFolder() {
        val messages = listOf("Empty current Path1 listing. Cannot sync to an empty directory: /x/path1.lst-new")
        assertEquals(BisyncIssue.EMPTY_LOCAL, BisyncErrorInterpreter.interpret(messages))
    }

    @Test
    fun recognisesEmptyPriorLocalListing() {
        val messages = listOf("Empty prior Path1 listing. Cannot sync to an empty directory: /x/path1.lst")
        assertEquals(BisyncIssue.EMPTY_LOCAL, BisyncErrorInterpreter.interpret(messages))
    }

    @Test
    fun recognisesEmptyRemote() {
        val messages = listOf("Empty current Path2 listing. Cannot sync to an empty directory: /x/path2.lst-new")
        assertEquals(BisyncIssue.EMPTY_REMOTE, BisyncErrorInterpreter.interpret(messages))
    }

    @Test
    fun recognisesLockFile() {
        val messages = listOf("prior lock file found: /files/bisync/x.lck \nTip: this indicates that another bisync run")
        assertEquals(BisyncIssue.LOCKED, BisyncErrorInterpreter.interpret(messages))
    }

    @Test
    fun recognisesMissingListings() {
        val messages = listOf("cannot find prior Path1 or Path2 listings, likely due to critical error on prior run")
        assertEquals(BisyncIssue.NEEDS_RESET, BisyncErrorInterpreter.interpret(messages))
    }

    @Test
    fun recognisesMustResync() {
        val messages = listOf("Bisync aborted. Must run --resync to recover.")
        assertEquals(BisyncIssue.NEEDS_RESET, BisyncErrorInterpreter.interpret(messages))
    }

    @Test
    fun recognisesOverlappingPaths() {
        val messages = listOf("Overlapping paths detected. Cannot bisync between paths that overlap, unless excluded by filters.")
        assertEquals(BisyncIssue.OVERLAPPING_PATHS, BisyncErrorInterpreter.interpret(messages))
    }

    @Test
    fun recognisesListingErrors() {
        val messages = listOf("There were errors while building listings. Aborting as it is too dangerous to continue.")
        assertEquals(BisyncIssue.LISTING_ERRORS, BisyncErrorInterpreter.interpret(messages))
    }

    @Test
    fun emptyListingBeatsGenericAbort() {
        val messages = listOf(
            "Empty current Path1 listing. Cannot sync to an empty directory: x",
            "Bisync critical error: empty current Path1 listing: x",
            "Bisync aborted. Must run --resync to recover."
        )
        assertEquals(BisyncIssue.EMPTY_LOCAL, BisyncErrorInterpreter.interpret(messages))
    }

    @Test
    fun unknownMessagesGiveNoIssue() {
        assertNull(BisyncErrorInterpreter.interpret(listOf("Failed to copy: connection reset by peer")))
        assertNull(BisyncErrorInterpreter.interpret(emptyList()))
    }
}
