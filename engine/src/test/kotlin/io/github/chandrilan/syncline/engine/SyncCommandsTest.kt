package io.github.chandrilan.syncline.engine

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class SyncCommandsTest {
    private val local = Path("/storage/emulated/0/Docs")
    private val remote = RemoteFolder("cloud", "Docs")
    private val twoWay = SyncMode.TwoWay(Path("/storage/emulated/0/Old"), RemoteFolder("cloud", "Old"))

    private fun oneWay(mode: SyncMode, dryRun: Boolean = false, maxDeletes: Int = 0) =
        SyncCommands.oneWay(SyncTask(local, remote, mode), "run", dryRun, maxDeletes).arguments

    private fun twoWay(task: SyncTask, dryRun: Boolean = false, firstRun: Boolean = false, force: Boolean = false) =
        SyncCommands.twoWay(task, Path("/data/state"), "run", dryRun, firstRun, 25, force).arguments

    private fun List<String>.valueOf(option: String) = zipWithNext().firstOrNull { it.first == option }?.second
    private fun List<String>.filters() = zipWithNext().filter { it.first == "--filter" }.map { it.second }

    @Test
    fun `the mode decides direction and command`() {
        val up = "/storage/emulated/0/Docs" to "cloud:Docs"
        fun List<String>.head() = take(3)
        assertEquals(listOf("copy", up.first, up.second), oneWay(SyncMode.Upload(delete = false)).head())
        assertEquals(listOf("sync", up.first, up.second), oneWay(SyncMode.Upload(delete = true)).head())
        assertEquals(listOf("copy", up.second, up.first), oneWay(SyncMode.Download(delete = false)).head())
        assertEquals(listOf("sync", up.second, up.first), oneWay(SyncMode.Download(delete = true)).head())
        assertEquals(listOf("bisync", up.first, up.second), twoWay(SyncTask(local, remote, twoWay)).head())
    }

    @Test
    fun `a deleting run always has a limit`() {
        assertEquals("3", oneWay(SyncMode.Upload(delete = true), maxDeletes = 3).valueOf("--max-delete"))
        assertEquals("0", oneWay(SyncMode.Download(delete = true)).valueOf("--max-delete"))
        assertEquals("25", twoWay(SyncTask(local, remote, twoWay)).valueOf("--max-delete"))
    }

    @Test
    fun `only a dry run is a dry run`() {
        val task = SyncTask(local, remote, twoWay)
        assertTrue("--dry-run" in oneWay(SyncMode.Upload(delete = true), dryRun = true))
        assertTrue("--dry-run" in twoWay(task, dryRun = true))
        assertFalse("--dry-run" in oneWay(SyncMode.Upload(delete = true)))
        assertFalse("--dry-run" in twoWay(task))
    }

    @Test
    fun `merging and forcing happen only when asked for`() {
        val task = SyncTask(local, remote, twoWay)
        assertFalse(twoWay(task).any { it == "--resync" || it == "--force" })
        assertEquals("newer", twoWay(task, firstRun = true).valueOf("--resync-mode"))
        assertTrue("--force" in twoWay(task, force = true))
    }

    @Test
    fun `a conflict never deletes a version`() {
        for (rule in ConflictRule.entries) {
            val arguments = twoWay(SyncTask(local, remote, twoWay.copy(conflicts = rule)))
            assertEquals("num", arguments.valueOf("--conflict-loser"))
        }
    }

    @Test
    fun `backups go to a folder per run`() {
        val upload = SyncMode.Upload(delete = true, backup = RemoteFolder("cloud", "Old"))
        assertEquals("cloud:Old/run", oneWay(upload).valueOf("--backup-dir"))
        assertEquals("/x/run", oneWay(SyncMode.Download(delete = true, backup = Path("/x"))).valueOf("--backup-dir"))
        val both = twoWay(SyncTask(local, remote, twoWay))
        assertEquals("/storage/emulated/0/Old/run", both.valueOf("--backup-dir1"))
        assertEquals("cloud:Old/run", both.valueOf("--backup-dir2"))
    }

    @Test
    fun `a backup folder inside the synced folder is left out, one next to it is not mentioned`() {
        val nested = SyncMode.TwoWay(local.resolve(".old"), RemoteFolder("cloud", "Docs/a [1]/old"))
        assertEquals(
            listOf("+ /.syncline-empty", "- *.syncline-part", "- .syncline-backup/**", "- Syncline-Backup/**", "- .syncline/**", "- /.old/**", "- /a \\[1\\]/old/**"),
            twoWay(SyncTask(local, remote, nested)).filters(),
        )
        // "Docs2" starts with "Docs" but lies next to it.
        val beside = SyncMode.Upload(delete = true, backup = RemoteFolder("cloud", "Docs2"))
        assertEquals(listOf("- *.syncline-part", "- .syncline-backup/**", "- Syncline-Backup/**", "- .syncline/**"), oneWay(beside).filters())
        // Every folder lies inside the whole remote, but another remote is somewhere else.
        val root = SyncTask(local, RemoteFolder("cloud", ""), beside)
        assertEquals("- /Docs2/**", SyncCommands.oneWay(root, "r", false, 0).arguments.filters()[4])
        val foreign = root.copy(mode = SyncMode.Upload(delete = true, backup = RemoteFolder("nas", "Docs2")))
        assertEquals(4, SyncCommands.oneWay(foreign, "r", false, 0).arguments.filters().size)
    }

    @Test
    fun `own filters come first, those of the user keep their order`() {
        val filters = listOf(Filter(true, "*.jpg"), Filter(false, "*"))
        val task = SyncTask(local, remote, SyncMode.Upload(delete = false), filters)
        assertEquals(listOf("- *.syncline-part", "- .syncline-backup/**", "- Syncline-Backup/**", "- .syncline/**", "+ *.jpg", "- *"), SyncCommands.oneWay(task, "r", false, 0).arguments.filters())
    }

    @Test
    fun `local change times are never switched off`() {
        // RCLONE_LOCAL_NO_SET_MODTIME made the old app miss edits that keep the size.
        val all = oneWay(SyncMode.Upload(delete = true)) + twoWay(SyncTask(local, remote, twoWay))
        assertFalse(all.any { "modtime" in it || "size-only" in it || "ignore-times" in it })
    }
}
