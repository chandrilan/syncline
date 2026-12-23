package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.Side.Local
import io.github.chandrilan.syncline.engine.Side.Remote
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.MethodSource

/** S1 to S4 of docs/PLAN.md, on every kind of storage that 1.0 supports. */
class BasicSyncTest {
    companion object {
        private val storages = listOf("nextcloud", "sftp", "smb", "s3")

        @JvmStatic
        fun storages() = storages

        @JvmStatic
        fun storagesAndModes() = storages.flatMap { storage -> Mode.entries.map { arrayOf<Any>(storage, it) } }

        @JvmStatic
        fun storagesAndOneWayModes() = storagesAndModes().filter { it[1] != Mode.TwoWay }
    }

    @ParameterizedTest
    @MethodSource("storagesAndModes")
    fun `S1 a second run transfers nothing`(storage: String, mode: Mode) = World(storage).use { world ->
        world.put(mode.source, "a.txt" to "a", "sub/b.txt" to "b", "sub/deep/c.txt" to "c")
        assertEquals(3, world.syncDone(mode.of(world)).changes.size)
        world.assertSame()
        assertEquals(SyncReport(), world.syncDone(mode.of(world)))
    }

    @ParameterizedTest
    @MethodSource("storagesAndModes")
    fun `S2 a change that keeps the size is noticed`(storage: String, mode: Mode) = World(storage).use { world ->
        world.put(mode.source, "a.txt" to "one", "b.txt" to "one", "c.txt" to "one")
        world.syncDone(mode.of(world))
        world.put(mode.source, "a.txt" to "two")
        assertEquals(setOf(Change(mode.source.other, "a.txt", Change.Kind.Updated)), world.syncDone(mode.of(world)).changes)
        assertEquals("two", world.assertSame()["a.txt"])
        if (mode == Mode.TwoWay) {
            world.put(Remote, "b.txt" to "two")
            world.syncDone(mode.of(world))
            assertEquals("two", world.assertSame()["b.txt"])
        }
    }

    @ParameterizedTest
    @MethodSource("storages")
    fun `S3 new, changed and deleted files reach the other side, both ways`(storage: String) = World(storage).use { world ->
        world.put(Local, *Array(10) { "f$it" to "v1" })
        world.syncDone(world.twoWay)
        world.put(Local, "f1" to "local change", "new/local" to "x")
        world.put(Remote, "f2" to "remote change", "new/remote" to "y")
        world.delete(Local, "f3")
        world.delete(Remote, "f4")
        assertEquals(6, world.syncDone(world.twoWay).changes.size)
        val expected = mapOf("f1" to "local change", "f2" to "remote change", "new/local" to "x", "new/remote" to "y") +
            listOf(0, 5, 6, 7, 8, 9).associate { "f$it" to "v1" }
        assertEquals(expected, world.assertSame())
        // What was replaced or deleted is still there.
        assertEquals(List(4) { "v1" }, world.backups())
    }

    @ParameterizedTest
    @MethodSource("storagesAndOneWayModes")
    fun `S3 one-way runs delete only if they may`(storage: String, mode: Mode) = World(storage).use { world ->
        val source = mode.source
        world.put(source, *Array(5) { "f$it" to "v1" })
        world.syncDone(mode.of(world))
        world.put(source, "f1" to "changed", "new" to "x")
        world.delete(source, "f2")
        world.put(source.other, "extra" to "only here")
        world.syncDone(mode.of(world))
        val expected = mapOf("f0" to "v1", "f1" to "changed", "f3" to "v1", "f4" to "v1", "new" to "x")
        assertEquals(expected, world.files(source))
        val kept = if (mode.deletes) emptyMap() else mapOf("f2" to "v1", "extra" to "only here")
        assertEquals(expected + kept, world.files(source.other))
    }

    @ParameterizedTest
    @MethodSource("storages")
    fun `S4 both versions of a conflict survive on both sides`(storage: String) = World(storage).use { world ->
        world.put(Local, "a.txt" to "old", "b" to "b", "c" to "c")
        world.syncDone(world.twoWay)
        world.put(Local, "a.txt" to "from local")
        world.put(Remote, "a.txt" to "from remote")
        assertEquals(setOf("a.txt"), world.syncDone(world.twoWay).conflicts)
        assertEquals(listOf("b", "c", "from local", "from remote"), world.assertSame().values.sorted())
        assertEquals(SyncReport(), world.syncDone(world.twoWay))
    }

    @ParameterizedTest
    @EnumSource
    fun `S4 the conflict rule decides who keeps the name`(rule: ConflictRule) = World().use { world ->
        val mode = world.twoWay.copy(conflicts = rule)
        world.put(Local, "a.txt" to "old", "b" to "b", "c" to "c")
        world.syncDone(mode)
        world.put(Remote, "a.txt" to "from remote")
        world.put(Local, "a.txt" to "from local, newer")
        world.syncDone(mode)
        val files = world.assertSame()
        val winner = when (rule) {
            ConflictRule.KeepBoth -> null
            ConflictRule.PreferNewer, ConflictRule.PreferLocal -> "from local, newer"
            ConflictRule.PreferRemote -> "from remote"
        }
        assertEquals(winner, files["a.txt"])
        assertTrue(files.values.containsAll(listOf("from remote", "from local, newer"))) { "$files" }
    }
}

/** The five ways to run a task. */
enum class Mode(val source: Side, val deletes: Boolean) {
    Upload(Local, false), UploadDelete(Local, true), Download(Remote, false), DownloadDelete(Remote, true), TwoWay(Local, true);

    fun of(world: World): SyncMode = when (this) {
        Upload, UploadDelete -> SyncMode.Upload(deletes)
        Download, DownloadDelete -> SyncMode.Download(deletes)
        TwoWay -> world.twoWay
    }

    @Test
    fun `both directions count as one progress`() = World(environment = mapOf("RCLONE_BWLIMIT" to "2M")).use { world ->
        for (run in 1..2) {
            for (side in Side.entries) world.put(side, List(8) { "$side$run$it" to ByteArray(500_000) }.toMap())
            world.syncDone(world.twoWay)
            assertEquals(listOf(Local, Remote), world.progress.mapNotNull { it.to }.distinct()) { world.log() }
            // The files for the phone are half of the work.
            assertTrue(world.progress.filter { it.to == Local }.all { it.share!! <= .5 })
            assertTrue(world.progress.last().share!! > .6) { "${world.progress}" }
            if (run == 2) assertEquals(setOf(16L), world.progress.filter { it.to != null }.mapTo(mutableSetOf()) { it.totalFiles })
        }
    }
}
