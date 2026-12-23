package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.Side.Local
import io.github.chandrilan.syncline.engine.Side.Remote
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource

/** S10 of docs/PLAN.md: a preview shows exactly what the run then does. */
class PreviewTest {
    /** [World.preview] checks that nothing changes, [World.sync] that the report is true. */
    private fun assertPreviewIsRight(world: World, mode: SyncMode, filters: List<Filter> = emptyList()): SyncReport {
        val preview = world.preview(world.task(mode, filters))
        assertTrue(preview is SyncOutcome.Done) { "$preview\n" + world.log() }
        assertEquals(preview.report, world.syncDone(mode, filters)) { world.log() }
        return preview.report
    }

    private fun changeEverything(world: World) {
        world.put(Local, "local change" to "2", "both change" to "l", "both same" to "same", "changed here, gone there" to "2", "new/local" to "n")
        world.put(Remote, "remote change" to "2", "both change" to "r!", "both same" to "same", "changed there, gone here" to "2", "new/remote" to "n")
        world.put(Local, "both new" to "l")
        world.put(Remote, "both new" to "r!")
        world.delete(Local, "gone here", "gone on both", "changed there, gone here")
        world.delete(Remote, "gone there", "gone on both", "changed here, gone there")
        world.put(Local, "only the time" to "1")
    }

    private val start = listOf(
        "local change", "remote change", "both change", "both same", "changed here, gone there", "changed there, gone here",
        "gone here", "gone there", "gone on both", "only the time",
    ).map { it to "1" } + List(10) { "f$it" to "1" }

    @ParameterizedTest
    @EnumSource
    fun `S10 in every mode`(mode: Mode) = World().use { world ->
        world.put(Local, *start.toTypedArray())
        assertPreviewIsRight(world, if (mode == Mode.TwoWay) world.twoWay else SyncMode.Upload(delete = false))
        changeEverything(world)
        val report = assertPreviewIsRight(world, mode.of(world))
        if (mode == Mode.TwoWay) assertEquals(setOf("both change", "both new"), report.conflicts)
        if (mode.deletes) world.assertSame()
        assertEquals(SyncReport(), assertPreviewIsRight(world, mode.of(world)))
    }

    @ParameterizedTest
    @EnumSource(names = ["Upload", "UploadDelete", "Download", "DownloadDelete"])
    fun `S10 with a backup folder`(mode: Mode) = World().use { world ->
        world.put(Local, *start.toTypedArray())
        world.syncDone(SyncMode.Upload(delete = false))
        changeEverything(world)
        val withBackup = when (val plain = mode.of(world)) {
            is SyncMode.Upload -> plain.copy(backup = world.twoWay.remoteBackup)
            is SyncMode.Download -> plain.copy(backup = world.twoWay.localBackup)
            is SyncMode.TwoWay -> plain
        }
        val before = world.files(mode.source.other)
        assertPreviewIsRight(world, withBackup)
        val lost = before.values.toSet() - world.files(mode.source.other).values.toSet() - world.backups().toSet()
        assertEquals(emptySet<String>(), lost)
    }

    @ParameterizedTest
    @EnumSource
    fun `S10 with every conflict rule`(rule: ConflictRule): Unit = World().use { world ->
        world.put(Local, *start.toTypedArray())
        world.syncDone(world.twoWay)
        changeEverything(world)
        assertPreviewIsRight(world, world.twoWay.copy(conflicts = rule))
        world.assertSame()
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `S10 for the first two-way run`(remoteExists: Boolean) = World().use { world ->
        world.put(Local, "local" to "l", "both" to "older", "same" to "s")
        if (remoteExists) world.put(Remote, "remote" to "r", "both" to "newer")
        assertPreviewIsRight(world, world.twoWay)
        assertEquals(if (remoteExists) 4 else 3, world.assertSame().size)
    }

    @ParameterizedTest
    @EnumSource
    fun `S10 with filters`(mode: Mode) = World().use { world ->
        val filters = listOf(Filter(false, "*.tmp"), Filter(false, "/cache/**"))
        val both = Array(10) { "f$it" to "1" }
        world.put(Local, *both)
        world.put(Remote, *both)
        world.put(Local, "a.txt" to "1", "b.tmp" to "1", "cache/c" to "1", "sub/cache/d" to "1", "x" to "x")
        world.put(Remote, "r.txt" to "1", "r.tmp" to "1", "cache/r" to "1", "y" to "y")
        val report = assertPreviewIsRight(world, mode.of(world), filters)
        assertTrue(report.changes.none { it.path.endsWith(".tmp") || it.path.startsWith("cache/") }) { "$report" }
        // Files that are left out are not deleted either.
        assertTrue(world.files(Local).keys.containsAll(listOf("b.tmp", "cache/c")))
        assertTrue(world.files(Remote).keys.containsAll(listOf("r.tmp", "cache/r")))
    }
}
