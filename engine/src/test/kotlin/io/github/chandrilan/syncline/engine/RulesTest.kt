package io.github.chandrilan.syncline.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.createFile

class RulesTest {
    private val upload = SyncMode.Upload(delete = true)
    private val download = SyncMode.Download(delete = true)
    private val twoWay = SyncMode.TwoWay(Path("/old"), RemoteFolder("cloud", "old"))
    private val everyMode = listOf(upload, download, twoWay)

    @Test
    fun `a folder that cannot be read stops every mode`() {
        // A locked folder looks like an empty one. The old app only checked this for bisync.
        for (mode in everyMode) for (hasBaseline in listOf(false, true)) {
            fun check(state: LocalFolderState) = Rules.checkLocalFolder(state, mode, hasBaseline)
            assertEquals(BlockReason.NoStorageAccess, check(LocalFolderState.NoAccess))
            assertEquals(BlockReason.FolderUnreadable, check(LocalFolderState.Unreadable))
            assertEquals(BlockReason.NotAFolder, check(LocalFolderState.NotAFolder))
            assertNull(check(LocalFolderState.Filled))
        }
    }

    @Test
    fun `a missing folder is fine on a new phone, but not as a source or after the first run`() {
        val missing = BlockReason.FolderMissing(Side.Local)
        assertEquals(missing, Rules.checkLocalFolder(LocalFolderState.Missing, upload, hasBaseline = false))
        assertNull(Rules.checkLocalFolder(LocalFolderState.Missing, download, hasBaseline = false))
        assertNull(Rules.checkLocalFolder(LocalFolderState.Missing, twoWay, hasBaseline = false))
        assertEquals(missing, Rules.checkLocalFolder(LocalFolderState.Missing, twoWay, hasBaseline = true))
    }

    @Test
    fun `a two-way folder that had files must not be empty`() {
        assertEquals(BlockReason.FolderEmpty(Side.Local), Rules.checkLocalFolder(LocalFolderState.Empty, twoWay, hasBaseline = true))
        assertNull(Rules.checkLocalFolder(LocalFolderState.Empty, twoWay, hasBaseline = false))
    }

    @Test
    fun `only an upload may use a read-only folder`() {
        assertNull(Rules.checkLocalFolder(LocalFolderState.ReadOnly, upload, hasBaseline = false))
        assertEquals(BlockReason.FolderReadOnly, Rules.checkLocalFolder(LocalFolderState.ReadOnly, download, hasBaseline = false))
        assertEquals(BlockReason.FolderReadOnly, Rules.checkLocalFolder(LocalFolderState.ReadOnly, twoWay, hasBaseline = true))
    }

    private fun checkDeletes(source: Int, target: Int, deletes: Int, limit: Int = 50, approved: Int? = null, keepsBackups: Boolean = false) =
        Rules.checkDeletes(FileCount(source, target, deletes), Side.Remote, limit, approved, keepsBackups)

    @Test
    fun `an empty source never empties the target`() {
        assertEquals(BlockReason.FolderEmpty(Side.Local), checkDeletes(source = 0, target = 10, deletes = 10))
        assertEquals(BlockReason.FolderEmpty(Side.Local), checkDeletes(source = 0, target = 10, deletes = 10, limit = 100))
        assertNull(checkDeletes(source = 0, target = 0, deletes = 0))
    }

    @Test
    fun `the limit is a share of the files on the target`() {
        assertNull(checkDeletes(source = 5, target = 10, deletes = 5))
        assertEquals(BlockReason.TooManyDeletes(Side.Remote, 6, 10, 50), checkDeletes(source = 4, target = 10, deletes = 6))
        assertEquals(BlockReason.TooManyDeletes(Side.Remote, 1, 10, 0), checkDeletes(source = 9, target = 10, deletes = 1, limit = 0))
        // No overflow with large folders.
        assertNull(checkDeletes(source = 2_000_000_000, target = 2_000_000_000, deletes = 900_000_000))
    }

    @Test
    fun `a few deletions are no reason to ask as long as a copy stays`() {
        assertNull(checkDeletes(source = 1, target = 1, deletes = 1, keepsBackups = true))
        assertNull(checkDeletes(source = 1, target = 6, deletes = 5, keepsBackups = true))
        assertEquals(BlockReason.TooManyDeletes(Side.Remote, 1, 1, 50), checkDeletes(source = 1, target = 1, deletes = 1))
        assertEquals(BlockReason.TooManyDeletes(Side.Remote, 6, 6, 50), checkDeletes(source = 1, target = 6, deletes = 6, keepsBackups = true))
        assertEquals(BlockReason.FolderEmpty(Side.Local), checkDeletes(source = 0, target = 1, deletes = 1, keepsBackups = true))
    }

    @Test
    fun `an approval covers what the user saw and no more`() {
        assertNull(checkDeletes(source = 4, target = 10, deletes = 6, approved = 6))
        assertNull(checkDeletes(source = 0, target = 10, deletes = 10, approved = 10))
        assertEquals(BlockReason.TooManyDeletes(Side.Remote, 7, 10, 50), checkDeletes(source = 3, target = 10, deletes = 7, approved = 6))
    }

    @Test
    fun `counts files from the list of a dry run`() {
        val output = listOf("+ new", "* changed", "= same", "= - odd name", "- gone", "- + odd name", "! unreadable")
        assertEquals(FileCount(source = 4, target = 5, deletes = 2), FileCount.of(output, deleting = true))
        assertEquals(0, FileCount.of(output, deleting = false).deletes)
    }

    @Test
    fun `two-way paths must fit into a file name`() {
        fun check(length: Int, mode: SyncMode) = Rules.checkPathLength(SyncTask(Path("/" + "ä".repeat(length)), RemoteFolder("cloud", "Docs"), mode))
        assertNull(check(112, twoWay)) // 224 bytes, "..", "cloud:Docs", 18 for the ending: 254
        assertEquals(BlockReason.PathsTooLong, check(113, twoWay))
        assertNull(check(113, upload))
    }

    @Test
    fun `tasks overlap if one folder contains the other`() {
        fun task(local: String, remote: String) = SyncTask(Path(local), RemoteFolder(remote.substringBefore(':'), remote.substringAfter(':')), upload)
        val task = task("/a/b", "cloud:x/y")
        fun overlaps(local: String, remote: String) = Rules.overlap(task, task(local, remote)) && Rules.overlap(task(local, remote), task)
        assertTrue(overlaps("/a/b", "nas:"))
        assertTrue(overlaps("/a", "nas:"))
        assertTrue(overlaps("/z", "cloud:x"))
        assertTrue(overlaps("/z", "cloud:"))
        assertFalse(Rules.overlap(task, task("/a/bc", "cloud:x/yz")))
        assertFalse(Rules.overlap(task, task("/z", "nas:x/y")))
    }

    @Test
    fun `recognises the state of a folder`(@TempDir dir: Path) {
        fun state(folder: Path) = LocalFolderState.of(folder) { true }
        assertEquals(LocalFolderState.Empty, state(dir))
        assertEquals(LocalFolderState.NoAccess, LocalFolderState.of(dir) { false })
        assertEquals(LocalFolderState.Missing, state(dir.resolve("x")))
        val file = dir.resolve("f").createFile()
        assertEquals(LocalFolderState.NotAFolder, state(file))
        assertEquals(LocalFolderState.Filled, state(dir))
        dir.resolve("only-folders").createDirectory().resolve("in-it").createDirectory()
        assertEquals(LocalFolderState.Filled, state(dir.resolve("only-folders")))
    }

    @Test
    fun `knows which folders Android hides`() {
        val app = "io.github.chandrilan.syncline"
        fun hidden(path: String) = AndroidPaths.needsAllFilesAccess(Path(path), app)
        assertTrue(hidden("/storage/emulated/0/Docs"))
        assertTrue(hidden("/sdcard"))
        assertTrue(hidden("/storage/1234-5678/DCIM"))
        assertFalse(hidden("/storage/emulated/0/Android/data/$app/files"))
        assertFalse(hidden("/storage/emulated/0/Android/media/$app"))
        assertFalse(hidden("/data/user/0/$app/files"))
        assertFalse(hidden("/storage2/x"))
        // The old app compared parts of the text and took this for its own folder.
        assertTrue(hidden("/storage/emulated/0/Android/data/$app.debug/files"))
    }
}
