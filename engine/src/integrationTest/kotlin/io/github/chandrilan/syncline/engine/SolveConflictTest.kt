package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.rclone.RcloneProcess
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** With a real rclone and a folder as storage. Needs no server. */
class SolveConflictTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `a solved conflict is carried over to the storage`() = runBlocking {
        val local = dir.resolve("local").createDirectories()
        val remote = dir.resolve("remote").createDirectories()
        val config = dir.resolve("rclone.conf").apply { writeText("[cloud]\ntype = alias\nremote = $dir\n") }
        val engine = SyncEngine(RcloneProcess(Paths.get(System.getenv("SYNCLINE_RCLONE")), config, dir), dir.resolve("state"))
        val task = SyncTask(local, RemoteFolder("cloud", "remote"), SyncMode.TwoWay(dir.resolve("b1"), RemoteFolder("cloud", "b2")))
        suspend fun sync(options: SyncOptions = SyncOptions()): SyncReport {
            val outcome = engine.sync(task, options)
            return assertInstanceOf(SyncOutcome.Done::class.java, outcome) { "$outcome" }.report
        }
        fun files(of: Path) = of.toFile().walk().filter { it.isFile }.associate { it.name to it.readText() }

        for (name in listOf("a.txt", "b.jpg", "c", "d")) local.resolve(name).writeText("old")
        assertEquals(Inspection.Common.None, engine.inspect(task).common)
        sync()
        val inspection = engine.inspect(task)
        assertEquals(Inspection.Common.Usable to 4, inspection.common to inspection.files)
        assertTrue(inspection.command.arguments.first() == "bisync" && inspection.from != null)
        for (name in listOf("a.txt", "b.jpg")) {
            local.resolve(name).writeText("from the phone")
            remote.resolve(name).writeText("from the cloud")
        }
        assertEquals(setOf("a.txt", "b.jpg"), sync().conflicts)

        val versions = Conflicts.versions(local, "a.txt")
        assertEquals(mapOf(Side.Local to "from the phone", Side.Remote to "from the cloud"), versions.associate { it.side to it.file.readText() })
        val gone = Conflicts.keep(local, "a.txt", versions.first { it.side == Side.Remote }, dir.resolve("b1/solved")) + Conflicts.keepAll(local, "b.jpg")
        // In such a small folder that is more than half of the files.
        assertEquals(4, gone)
        assertInstanceOf(BlockReason.TooManyDeletes::class.java, (engine.sync(task) as SyncOutcome.Blocked).reason)
        sync(SyncOptions(approvedDeletes = gone))
        val expected = mapOf("a.txt" to "from the cloud", "b.jpg" to "from the phone", "b (2).jpg" to "from the cloud", "c" to "old", "d" to "old")
        assertEquals(expected, files(local))
        assertEquals(expected, files(remote))
    }
}
