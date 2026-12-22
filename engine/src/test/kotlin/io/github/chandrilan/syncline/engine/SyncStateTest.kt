package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.SyncState.Baseline
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.writeText

class SyncStateTest {
    @TempDir
    lateinit var dir: Path
    private val task = SyncTask(Path("/docs"), RemoteFolder("cloud", "Docs"), SyncMode.TwoWay(Path("/old"), RemoteFolder("cloud", "Old")))
    private val state by lazy { SyncState(dir, task).also { it.workDir.createDirectories() } }

    private fun write(name: String, entries: Int = 1) =
        state.workDir.resolve(name).also { it.writeText("# bisync listing v1\n" + "- 3 - - 2026 \"f\"\n".repeat(entries)) }

    @Test
    fun `reads the baseline from the files of bisync`() {
        assertEquals(Baseline.None, SyncState(dir.resolve("never"), task).baseline())
        assertEquals(Baseline.None, state.baseline())
        write("x.path1.lst-dry"); write("x.path1.lst-dry-old"); write("x.path1.lst-new")
        assertEquals(Baseline.None, state.baseline())
        write("x.path1.lst"); write("x.path2.lst")
        assertEquals(Baseline.Usable, state.baseline())
        write("x.path2.lst", entries = 0)
        assertEquals(Baseline.Empty, state.baseline())
    }

    @Test
    fun `an interrupted run can fall back to the old lists`() {
        write("x.path1.lst-old"); write("x.path2.lst-old")
        assertEquals(Baseline.Usable, state.baseline())
    }

    @Test
    fun `after a critical error only the user may merge again`() {
        write("x.path1.lst-old")
        val failed = write("x.path1.lst-err")
        assertEquals(Baseline.Unusable, state.baseline())
        failed.deleteExisting()
        state.forgetBaseline()
        assertEquals(Baseline.None, state.baseline())
    }

    @Test
    fun `other folders or filters mean another baseline, other settings do not`() {
        val id = SyncState.id(task)
        assertNotEquals(id, SyncState.id(task.copy(local = Path("/docs2"))))
        assertNotEquals(id, SyncState.id(task.copy(remote = RemoteFolder("cloud", "Docs2"))))
        assertNotEquals(id, SyncState.id(task.copy(filters = listOf(Filter(false, "*.tmp")))))
        assertNotEquals(SyncState.id(task.copy(filters = listOf(Filter(false, "a"), Filter(true, "b")))),
            SyncState.id(task.copy(filters = listOf(Filter(true, "b"), Filter(false, "a")))))
        val mode = (task.mode as SyncMode.TwoWay).copy(conflicts = ConflictRule.PreferNewer)
        assertEquals(id, SyncState.id(task.copy(mode = mode)))
    }

    @Test
    fun `removes only unfinished downloads`() {
        val folder = dir.resolve("data/sub").createDirectories()
        val leftover = folder.resolve("Film.mkv.1a2b3c4d.syncline-part").also { it.writeText("x") }
        val kept = listOf("Film.mkv.partial", "notes.syncline-part", "a.txt").map { name -> folder.resolve(name).also { it.writeText("x") } }
        SyncState.deletePartialFiles(dir.resolve("data"))
        assertEquals(false, leftover.exists())
        kept.forEach { assertEquals(true, it.exists(), "$it") }
    }
}
