package io.github.chandrilan.syncline.util

import io.github.chandrilan.syncline.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BisyncPreflightTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val pkg = "io.github.chandrilan.syncline"

    @Test
    fun sharedStorageNeedsAllFilesAccess() {
        assertTrue(BisyncPreflight.needsAllFilesAccess("/storage/emulated/0/Documents", pkg))
        assertTrue(BisyncPreflight.needsAllFilesAccess("/sdcard/DCIM/", pkg))
        assertTrue(BisyncPreflight.needsAllFilesAccess("/storage/1234-ABCD/Photos", pkg))
    }

    @Test
    fun appFoldersNeedNoAllFilesAccess() {
        assertFalse(BisyncPreflight.needsAllFilesAccess("/storage/emulated/0/Android/data/$pkg/files", pkg))
        assertFalse(BisyncPreflight.needsAllFilesAccess("/storage/emulated/0/Android/media/$pkg", pkg))
        // Another app's folder is not covered.
        assertTrue(BisyncPreflight.needsAllFilesAccess("/storage/emulated/0/Android/data/other.app/files", pkg))
    }

    @Test
    fun internalPathsNeedNoAllFilesAccess() {
        assertFalse(BisyncPreflight.needsAllFilesAccess("/data/user/0/$pkg/files/sync", pkg))
    }

    @Test
    fun missingAccessIsReportedForSharedStorage() {
        val problem = BisyncPreflight.checkLocalFolder("/storage/emulated/0/Documents", false, pkg)
        assertNotNull(problem)
        assertEquals(R.string.bisync_precheck_no_storage_access, problem!!.messageRes)
    }

    @Test
    fun existingFolderIsAccepted() {
        val folder = temp.newFolder("sync")
        assertNull(BisyncPreflight.checkLocalFolder(folder.absolutePath, true, pkg))
    }

    @Test
    fun missingFolderIsCreated() {
        val folder = File(temp.root, "new/nested")
        assertNull(BisyncPreflight.checkLocalFolder(folder.absolutePath, true, pkg))
        assertTrue(folder.isDirectory)
    }

    @Test
    fun fileInsteadOfFolderIsRejected() {
        val file = temp.newFile("not-a-folder")
        val problem = BisyncPreflight.checkLocalFolder(file.absolutePath, true, pkg)
        assertEquals(R.string.bisync_precheck_local_not_dir, problem!!.messageRes)
        assertEquals(file.absolutePath, problem.argument)
    }

    @Test
    fun blankPathIsRejected() {
        val problem = BisyncPreflight.checkLocalFolder("  ", true, pkg)
        assertEquals(R.string.bisync_precheck_local_missing, problem!!.messageRes)
    }

    @Test
    fun remotesWithoutModTimeAreDetected() {
        // rclone reports 100 years in nanoseconds when a remote has no modification times.
        assertFalse(BisyncPreflight.supportsModTime(100.0 * 365 * 24 * 3600 * 1e9))
        // Nextcloud and other WebDAV servers report a precision of one second.
        assertTrue(BisyncPreflight.supportsModTime(1e9))
        assertTrue(BisyncPreflight.supportsModTime(1.0))
    }
}
