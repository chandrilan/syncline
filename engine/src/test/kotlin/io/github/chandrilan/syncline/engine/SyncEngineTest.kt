package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.rclone.FakeRclone
import io.github.chandrilan.syncline.engine.rclone.FakeRclone.Answer
import io.github.chandrilan.syncline.engine.rclone.RcloneCommand
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.moveTo
import kotlin.io.path.writeText

@OptIn(ExperimentalCoroutinesApi::class, kotlin.io.path.ExperimentalPathApi::class)
class SyncEngineTest {
    @TempDir
    lateinit var dir: Path
    private val local get() = dir.resolve("docs")
    private val remote = RemoteFolder("cloud", "Docs")
    private val upload get() = SyncTask(local, remote, SyncMode.Upload(delete = true))
    private val twoWay get() = SyncTask(local, remote, SyncMode.TwoWay(dir.resolve("old"), RemoteFolder("cloud", "Old")))

    @BeforeEach
    fun createFolder() {
        local.createDirectories().resolve("a").writeText("x")
    }

    private fun engine(rclone: FakeRclone, access: Boolean = true) = SyncEngine(rclone, dir.resolve("state"), { access })

    private fun useBaseline() {
        val workDir = SyncState(dir.resolve("state"), twoWay).workDir.createDirectories()
        for (n in 1..2) workDir.resolve("x.path$n.lst").writeText("# bisync listing v1\n- 1 - - 2026 \"a\"\n")
    }

    private operator fun RcloneCommand.contains(argument: String) = argument in arguments
    private fun RcloneCommand.valueOf(option: String) = arguments[arguments.indexOf(option) + 1]
    private fun error(text: String) = """{"level":"error","msg":"$text"}"""

    @Test
    fun `a deleting upload is tried first and may then delete exactly what was planned`() = runTest {
        val rclone = FakeRclone(Answer(output = listOf("= a", "= b", "- c")), Answer())
        assertTrue(engine(rclone).sync(upload) is SyncOutcome.Done)
        assertTrue("--dry-run" in rclone.commands[0])
        assertFalse("--dry-run" in rclone.commands[1])
        assertEquals("1", rclone.commands[1].valueOf("--max-delete"))
    }

    @Test
    fun `an upload that must not delete runs at once`() = runTest {
        val rclone = FakeRclone(Answer())
        assertTrue(engine(rclone).sync(upload.copy(mode = SyncMode.Upload(delete = false))) is SyncOutcome.Done)
        assertEquals("copy", rclone.commands.single().arguments.first())
    }

    @Test
    fun `a refused plan is shown and not carried out`() = runTest {
        val rclone = FakeRclone(Answer(output = listOf("- a", "- b")))
        val outcome = engine(rclone).sync(upload) as SyncOutcome.Blocked
        assertEquals(BlockReason.FolderEmpty(Side.Local), outcome.reason)
        assertEquals(2, outcome.report.count(Change.Kind.Deleted, Side.Remote))
        assertEquals(1, rclone.commands.size)
    }

    @Test
    fun `nothing is deleted if the plan could not be made`() = runTest {
        val rclone = FakeRclone(Answer(code = 1, output = listOf("- a"), log = listOf(error("dial tcp: i/o timeout"))))
        assertEquals(Problem.Network, (engine(rclone).sync(upload) as SyncOutcome.Failed).problem)
        assertEquals(1, rclone.commands.size)
    }

    @Test
    fun `no mode starts rclone without access to the folder`() = runTest {
        for (mode in listOf(SyncMode.Upload(true), SyncMode.Upload(false), SyncMode.Download(true), SyncMode.Download(false), twoWay.mode)) {
            val engine = engine(FakeRclone(), access = false)
            val task = twoWay.copy(mode = mode)
            assertEquals(SyncOutcome.Blocked(BlockReason.NoStorageAccess), engine.sync(task))
            assertEquals(SyncOutcome.Blocked(BlockReason.NoStorageAccess), engine.preview(task))
        }
    }

    @Test
    fun `the first two-way run merges, the next one does not`() = runTest {
        val rclone = FakeRclone(Answer(), Answer(), Answer())
        engine(rclone).sync(twoWay)
        assertEquals(listOf("mkdir", "cloud:Docs"), rclone.commands[0].arguments.take(2))
        assertTrue("--resync" in rclone.commands[1])
        useBaseline()
        engine(rclone).sync(twoWay)
        assertEquals(3, rclone.commands.size)
        assertFalse("--resync" in rclone.commands[2])
    }

    @Test
    fun `a two-way run without its folder does not create an empty one`() = runTest {
        useBaseline()
        local.deleteRecursively()
        assertEquals(SyncOutcome.Blocked(BlockReason.FolderMissing(Side.Local)), engine(FakeRclone()).sync(twoWay))
        assertFalse(local.exists())
    }

    @Test
    fun `a broken baseline waits for the user`() = runTest {
        useBaseline()
        SyncState(dir.resolve("state"), twoWay).workDir.run {
            resolve("x.path1.lst").moveTo(resolve("x.path1.lst-err"))
            resolve("x.path2.lst-old").writeText("")
        }
        val rclone = FakeRclone(Answer(), Answer())
        val engine = engine(rclone)
        assertEquals(SyncOutcome.Blocked(BlockReason.BaselineUnusable), engine.sync(twoWay))
        assertEquals(0, rclone.commands.size)
        engine.reset(twoWay)
        engine.sync(twoWay)
        assertTrue("--resync" in rclone.commands.last())
    }

    /** bisync asks for a new merge after any error in the middle, but the state from before the run still exists. */
    @Test
    fun `a run that breaks off in the middle failed and was not refused`() = runTest {
        useBaseline()
        val log = listOf(error("copy call failed: 404 Not Found"), error("Bisync aborted. Must run --resync to recover."))
        val rclone = FakeRclone(Answer(code = 7, log = log), Answer())
        val engine = engine(rclone)
        assertEquals(Problem.Other("copy call failed: 404 Not Found"), (engine.sync(twoWay) as SyncOutcome.Failed).problem)
        assertTrue(engine.sync(twoWay) is SyncOutcome.Done)
        assertFalse("--resync" in rclone.commands.last())
    }

    @Test
    fun `a run that may still be busy is not disturbed`() = runTest {
        useBaseline()
        SyncState(dir.resolve("state"), twoWay).workDir.resolve("x.lck").writeText("""{"TimeExpires":"2999-01-01T00:00:00Z"}""")
        val rclone = FakeRclone()
        assertEquals(SyncOutcome.Blocked(BlockReason.Locked), engine(rclone).sync(twoWay))
        assertEquals(SyncOutcome.Blocked(BlockReason.Locked), engine(rclone).preview(twoWay))
    }

    private val tooMany = Answer(code = 1, log = listOf(error("too many deletes (>50%, 7 of 9) on Path1 x. Run with --force if desired.")))
    private fun plan(deletes: Int, copies: Int = 0) = Answer(
        log = List(deletes) { """{"level":"notice","msg":"- Path2             Queue delete                                - cloud:Docs/d$it"}""" } +
            List(copies) { """{"level":"notice","msg":"- Path1             Queue copy to Path2                         - cloud:Docs/c$it"}""" }
    )

    @Test
    fun `too many deletions stop a two-way run, but the user sees which`() = runTest {
        useBaseline()
        val rclone = FakeRclone(tooMany, plan(deletes = 7))
        val outcome = engine(rclone).sync(twoWay) as SyncOutcome.Blocked
        assertEquals(BlockReason.TooManyDeletes(Side.Remote, 7, 9, 50), outcome.reason)
        assertEquals(7, outcome.report.count(Change.Kind.Deleted))
        assertTrue("--dry-run" in rclone.commands.last())
    }

    @Test
    fun `an approval lifts the limit only for as many deletions`() = runTest {
        useBaseline()
        val allowed = FakeRclone(tooMany, plan(deletes = 7), Answer())
        assertTrue(engine(allowed).sync(twoWay, SyncOptions(approvedDeletes = 7)) is SyncOutcome.Done)
        assertTrue("--force" in allowed.commands[2] && "--dry-run" !in allowed.commands[2])

        val more = FakeRclone(tooMany, plan(deletes = 8))
        assertTrue(engine(more).sync(twoWay, SyncOptions(approvedDeletes = 7)) is SyncOutcome.Blocked)
    }

    @Test
    fun `a few deletions in a small folder are carried out`() = runTest {
        useBaseline()
        assertTrue(engine(FakeRclone(tooMany, plan(deletes = 1, copies = 40), Answer())).sync(twoWay) is SyncOutcome.Done)
    }

    @Test
    fun `an empty side is emptied on the other one only after an approval`() = runTest {
        useBaseline()
        val empty = Answer(code = 1, log = listOf(error("Empty current Path2 listing. Cannot sync to an empty directory: x")))
        val list = Answer(output = listOf("+ a"))
        val refused = SyncOutcome.Blocked(BlockReason.FolderEmpty(Side.Remote), SyncReport(setOf(Change(Side.Local, "a", Change.Kind.Deleted))))
        assertEquals(refused, engine(FakeRclone(empty, list)).sync(twoWay))
        assertEquals(refused, engine(FakeRclone(empty, list)).preview(twoWay))

        val rclone = FakeRclone(empty, list, Answer(), Answer())
        assertTrue(engine(rclone).sync(twoWay, SyncOptions(approvedDeletes = 1)) is SyncOutcome.Done)
        assertEquals("touch", rclone.commands[2].arguments.first())
        assertTrue("--force" in rclone.commands[3] && "--dry-run" !in rclone.commands[3])
    }

    @Test
    fun `editing the only files of a small folder is not suspicious, replacing a large one is`() = runTest {
        useBaseline()
        val changed = Answer(code = 1, log = listOf(error("Safety abort: all files were changed on Path1 x. Run with --force if desired.")))
        assertTrue(engine(FakeRclone(changed, plan(0, copies = 1), Answer())).sync(twoWay) is SyncOutcome.Done)
        val outcome = engine(FakeRclone(changed, plan(0, copies = 500))).sync(twoWay)
        assertEquals(BlockReason.EverythingChanged(Side.Local), (outcome as SyncOutcome.Blocked).reason)
    }

    @Test
    fun `two runs never share a folder`() = runTest {
        val rclone = FakeRclone(Answer(hangs = true), Answer())
        val engine = engine(rclone)
        val copy = upload.copy(mode = SyncMode.Upload(delete = false))
        val first = launch { engine.sync(copy) }
        runCurrent()
        assertEquals(SyncOutcome.Blocked(BlockReason.AlreadyRunning), engine.sync(copy))
        // The same folder in another direction counts too.
        assertEquals(SyncOutcome.Blocked(BlockReason.AlreadyRunning), engine.sync(twoWay.copy(remote = RemoteFolder("nas", "x"))))
        first.cancelAndJoin()
        assertEquals(1, rclone.stopped)
        assertTrue(engine.sync(copy) is SyncOutcome.Done)
    }

    @Test
    fun `leftovers of an interrupted download disappear with the next run`() = runTest {
        val task = twoWay.copy(mode = SyncMode.Download(delete = false))
        val engine = engine(FakeRclone(Answer(hangs = true), Answer()))
        val first = launch { engine.sync(task) }
        runCurrent()
        val part = local.resolve("film.0123abcd.syncline-part").also { it.writeText("half") }
        first.cancelAndJoin()
        engine.sync(task)
        assertFalse(part.exists())
    }

    @Test
    fun `reports progress, but not of the trial before`() = runTest {
        val seen = mutableListOf<Long>()
        fun answer(bytes: Int) = Answer(output = listOf("= a"), log = listOf("""{"level":"notice","msg":"","stats":{"bytes":$bytes}}"""))
        engine(FakeRclone(answer(9), answer(5))).sync(upload) { seen += it.bytes }
        assertEquals(listOf(5L), seen)
    }
}
