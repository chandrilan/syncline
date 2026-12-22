package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.SyncState.Baseline
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.time.Instant
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readLines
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
    fun `half of the lists is no common state`() {
        write("x.path1.lst-old"); write("x.path1.lst-err"); write("x.path2.lst")
        state.recover(now)
        assertEquals(Baseline.Unusable, state.baseline())
        state.forgetBaseline()
        assertEquals(Baseline.None, state.baseline())
    }

    private val now = Instant.parse("2026-12-22T10:00:00Z")
    private fun lock(expires: String) = state.workDir.resolve("x.lck").also { it.writeText("""{"Session":"x","TimeExpires":"$expires"}""" + "\n") }
    private fun count(name: String) = state.workDir.resolve(name).readLines().size - 1

    @Test
    fun `every run starts with a copy of the common state`() {
        for (n in 1..2) { write("x.path$n.lst", entries = 5); write("x.path$n.lst-old", entries = 4) }
        state.recover(now)
        assertEquals(listOf(5, 5, 5, 5), listOf("x.path1.lst", "x.path2.lst", "x.path1.lst-old", "x.path2.lst-old").map(::count))
    }

    @Test
    fun `after a killed run the lists of the run before count`() {
        for (n in 1..2) { write("x.path$n.lst", entries = 5); write("x.path$n.lst-old", entries = 4) }
        val lock = lock("2026-12-22T12:00:00.123456789+02:00")
        assertTrue(state.isLocked(Instant.parse("2026-12-22T09:59:59Z")))
        state.recover(Instant.parse("2026-12-22T09:59:59Z"))
        assertEquals(5, count("x.path1.lst"))

        val later = now.plusSeconds(1)
        assertFalse(state.isLocked(later))
        state.recover(later)
        assertEquals(listOf(4, 4), listOf(count("x.path1.lst"), count("x.path2.lst")))
        assertFalse(lock.exists())
    }

    @Test
    fun `a lock counts only as long as its rclone lives`() {
        val processes = dir.resolve("proc")
        val state = SyncState(dir.resolve("state"), task, processes).also { it.workDir.createDirectories() }
        state.workDir.resolve("x.lck").writeText("""{"Session":"x","PID":"77","TimeExpires":"2026-12-22T10:01:00Z"}""")
        fun running(command: String) = processes.resolve("77").createDirectories().resolve("cmdline").writeText(command)

        assertTrue(state.isLocked(now), "nothing is known about processes")
        processes.resolve("self").createDirectories()
        assertFalse(state.isLocked(now), "there is no such process")
        running("/data/app/lib/librclone.so\u0000bisync")
        assertTrue(state.isLocked(now))
        assertFalse(state.isLocked(now.plusSeconds(61)), "rclone lives but does not renew it")
        running("com.example.other")
        assertFalse(state.isLocked(now), "the number was given to another program")
    }

    @Test
    fun `after a stopped run the lists of the run before count, however often it is stopped`() {
        for (n in 1..2) { write("x.path$n.lst", entries = 5); write("x.path$n.lst-old", entries = 4) }
        state.unfinished = true
        repeat(2) {
            state.recover(now)
            assertEquals(listOf(4, 4, 4, 4), listOf("x.path1.lst", "x.path2.lst", "x.path1.lst-old", "x.path2.lst-old").map(::count))
            write("x.path1.lst", entries = 5)
        }
        state.unfinished = false
        state.recover(now)
        assertEquals(5, count("x.path1.lst-old"))
    }

    @Test
    fun `a killed first run starts over`() {
        for (n in 1..2) write("x.path$n.lst")
        lock("cut o").writeText("""{"Session":"x","TimeExp""")
        state.recover(now)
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
