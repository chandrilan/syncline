package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.rclone.RcloneProcess
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.Paths
import java.time.Instant
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.writeText

/** With a real rclone and a folder as storage. Needs no server. */
class ComparisonTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `a comparison finds what a run overlooked`() = runBlocking {
        val cloud = dir.resolve("cloud").createDirectories()
        val config = dir.resolve("rclone.conf").apply { writeText("[cloud]\ntype = alias\nremote = $cloud\n") }
        val engine = SyncEngine(RcloneProcess(Paths.get(System.getenv("SYNCLINE_RCLONE")), config, dir), dir.resolve("state"))
        val local = dir.resolve("docs").createDirectories()
        for (name in listOf("a", "b", "c", ".syncline-backup")) local.resolve(name).let { if (name.startsWith(".")) it.createDirectories().resolve("x").writeText("x") else it.writeText("same") }
        val task = SyncTask(local, RemoteFolder("cloud", "docs"), SyncMode.TwoWay(dir.resolve("old"), RemoteFolder("cloud", "old")))
        assertTrue(engine.sync(task) is SyncOutcome.Done)
        val later = Instant.now().plusSeconds(60)
        assertEquals(Comparison(3, emptySet()), engine.compare(task, later))

        cloud.resolve("docs/a").deleteExisting()
        cloud.resolve("docs/b").writeText("other size")
        cloud.resolve("docs/d").writeText("extra")
        assertEquals(Comparison(4, setOf("a", "b", "d")), engine.compare(task, later))
        // Extra files are what an upload without deletions is for.
        assertEquals(setOf("a", "b"), engine.compare(task.copy(mode = SyncMode.Upload(delete = false)), later)!!.differing)
        // What the user changed since the run is not its fault.
        assertEquals(setOf("d"), engine.compare(task, Instant.now().minusSeconds(3600))!!.differing)
        assertTrue(local.resolve("a").exists() && !cloud.resolve("docs/a").exists())
    }
}
