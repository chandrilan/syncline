package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.Side.Local
import io.github.chandrilan.syncline.engine.Side.Remote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import kotlin.concurrent.thread
import kotlin.random.Random

/** S5 and S9 of docs/PLAN.md: runs that are cut off. */
class InterruptionTest {
    /**
     * Slow enough to be hit in the middle of the large files. The limit only counts what rclone uses, so without a buffer,
     * which a fast server fills with a whole file at once.
     */
    private val slowly = mapOf("RCLONE_BWLIMIT" to "4M", "RCLONE_BUFFER_SIZE" to "0")
    private fun large(seed: Int) = Random(seed).nextBytes(12_000_000)

    /** Large and small changes on the side or sides that the mode reads. Returns what must exist afterwards. */
    private fun prepare(world: World, mode: Mode): World.() -> Unit {
        world.put(mode.source, "keep" to "k", "change" to "old", "gone" to "g", "x" to "x", "y" to "y")
        world.syncDone(mode.of(world))
        world.put(mode.source, mapOf("large 1" to large(1), "large 2" to large(2)))
        world.put(mode.source, "change" to "new")
        world.delete(mode.source, "gone")
        if (mode == Mode.TwoWay) {
            world.put(Remote, mapOf("large 3" to large(3)))
            world.put(Remote, "y" to "from remote")
        }
        val source = world.files(mode.source)
        val other = world.files(mode.source.other)
        return {
            val files = files(mode.source.other)
            for ((path, content) in source) {
                if (mode == Mode.TwoWay && path == "y") continue
                assertEquals(content, files[path]) { "$path\n" + log() }
            }
            if (mode.deletes) assertSame()
            if (mode == Mode.TwoWay) {
                assertEquals(other["large 3"], files["large 3"])
                assertEquals("from remote", files["y"])
                assertEquals(setOf("keep", "change", "x", "y", "large 1", "large 2", "large 3"), files.keys)
            }
        }
    }

    /** After an interruption each file is as before, complete, or a leftover that no sync touches. */
    private fun assertNoHalfFiles(world: World, before: Map<Side, FileContents>) {
        val complete = before.values.flatMapTo(mutableSetOf()) { it.values }
        for (side in Side.entries) {
            val broken = world.files(side).filter { (path, content) -> content !in complete && !path.endsWith(".syncline-part") }
            assertEquals(emptySet<String>(), broken.keys) { "half files on $side\n" + world.log() }
        }
    }

    /** Runs until the lock of the killed process has expired. */
    private fun syncAfterLock(world: World, mode: Mode): SyncOutcome {
        repeat(150) {
            val outcome = world.syncUnchecked(world.task(mode.of(world)))
            if (outcome != SyncOutcome.Blocked(BlockReason.Locked)) return outcome
            Thread.sleep(1000)
        }
        error("the lock did not expire\n" + world.log())
    }

    @ParameterizedTest
    @EnumSource
    fun `S5 a killed run is made up for`(mode: Mode) = World(environment = slowly).use { world ->
        val check = prepare(world, mode)
        val before = Side.entries.associateWith { world.files(it) }
        val killer = thread { world.killTransfer() }
        val outcome = world.syncUnchecked(world.task(mode.of(world)))
        killer.join()
        assertTrue(outcome is SyncOutcome.Failed) { "$outcome\n" + world.log() }
        assertNoHalfFiles(world, before)

        val next = syncAfterLock(world, mode)
        assertTrue(next is SyncOutcome.Done) { "$next\n" + world.log() }
        world.check()
        assertEquals(SyncReport(), world.syncDone(mode.of(world)))
    }

    @ParameterizedTest
    @EnumSource
    fun `S5 a cancelled run continues at once, without waiting for a lock`(mode: Mode) = World(environment = slowly).use { world ->
        val check = prepare(world, mode)
        val before = Side.entries.associateWith { world.files(it) }
        runBlocking(Dispatchers.IO) {
            val job = launch { world.engine.sync(world.task(mode.of(world))) }
            world.awaitTransfer()
            delay(1000)
            assertTrue(job.isActive)
            job.cancelAndJoin()
        }
        assertNoHalfFiles(world, before)
        world.syncDone(mode.of(world))
        world.check()
    }

    /**
     * Found by the random test: stopped while it works on one side, bisync forgets the files that it was still going
     * to delete on the other. The next run then took them for new ones and brought them back.
     * It takes a conflict (d7) for that to happen.
     */
    @ParameterizedTest
    @ValueSource(longs = [0, 100, 200, 300, 500, 1000])
    fun `S5 deleted files do not come back after a cancelled run`(wait: Long) =
        World(environment = mapOf("RCLONE_TPSLIMIT" to "8", "RCLONE_TPSLIMIT_BURST" to "1")).use { world ->
            val files = (1..8).map { "d$it/f" to "v$it" }.toTypedArray()
            world.put(Local, *files)
            world.syncDone(world.twoWay)
            world.delete(Local, "d1/f", "d2/f")
            world.delete(Remote, "d3/f")
            world.put(Local, "d5/f" to "changed", "d7/f" to "here", "new here" to "n")
            world.put(Remote, "d6/f" to "changed", "d7/f" to "there", "new there" to "n")
            val before = world.logSize
            runBlocking(Dispatchers.IO) {
                val job = launch { world.engine.sync(world.task(world.twoWay)) }
                world.awaitLog("Do queued copies to", after = before)
                delay(wait)
                job.cancelAndJoin()
            }
            world.syncDone(world.twoWay)
            val left = world.assertSame()
            assertEquals(emptySet<String>(), left.keys.intersect(setOf("d1/f", "d2/f", "d3/f"))) { world.log() }
            assertTrue(left.values.containsAll(listOf("v4", "v8", "here", "there"))) { "$left\n" + world.log() }
        }

    @Test
    fun `S5 a killed first run is made up for`() = World(environment = slowly).use { world ->
        world.put(Local, mapOf("large 1" to large(1)))
        world.put(Local, "both" to "local, older")
        world.put(Remote, mapOf("large 2" to large(2)))
        world.put(Remote, "both" to "remote, newer")
        val killer = thread { world.killTransfer() }
        world.syncUnchecked(world.task(world.twoWay))
        killer.join()
        val next = syncAfterLock(world, Mode.TwoWay)
        assertTrue(next is SyncOutcome.Done) { "$next\n" + world.log() }
        val files = world.assertSame()
        assertEquals(setOf("large 1", "large 2", "both"), files.keys)
        assertEquals("remote, newer", files["both"])
        assertTrue("local, older" in world.backups())
    }

    /** Found by the random test: rclone took the files of a folder it could not list for missing ones. */
    @Test
    fun `S9 a folder that cannot be listed is not overwritten`() {
        Proxy(8080).use { proxy ->
            World(url = proxy.nextcloud).use { world ->
                world.put(Remote, "d/e" to "remote", "f" to "f")
                world.put(Local, "d/e" to "local", "d/new" to "new", "f" to "f", "g" to "g")
                val mode = SyncMode.Upload(delete = false, backup = world.twoWay.remoteBackup)
                proxy.refused = "PROPFIND /remote.php/dav/files/tester/${world.remote.path}/d/ "
                val outcome = world.syncUnchecked(world.task(mode))
                assertEquals(Problem.Network, (outcome as? SyncOutcome.Failed)?.problem) { "$outcome\n" + world.log() }
                assertEquals("remote", world.files(Remote)["d/e"]) { world.log() }

                proxy.refused = null
                world.syncDone(mode)
                assertEquals("local", world.assertSame()["d/e"])
                assertTrue("remote" in world.backups())
            }
        }
    }

    /** Found by the preview test: rclone moved the file a second time, failed and left it out. */
    @Test
    fun `S9 a move that the server wrongly calls failed is no failure`() {
        Proxy(8080).use { proxy ->
            World(url = proxy.nextcloud).use { world ->
                world.put(Remote, "a" to "old")
                world.put(Local, "a" to "newer")
                proxy.liesAboutMove.set(true)
                world.syncDone(SyncMode.Upload(delete = false, backup = world.twoWay.remoteBackup))
                assertFalse(proxy.liesAboutMove.get())
                assertEquals("newer", world.assertSame()["a"])
                assertTrue("old" in world.backups())
            }
        }
    }

    @ParameterizedTest
    @EnumSource
    fun `S9 a lost connection is made up for`(mode: Mode) {
        Proxy(8080).use { proxy ->
            World(environment = slowly, url = proxy.nextcloud).use { world ->
                val check = prepare(world, mode)
                val before = Side.entries.associateWith { world.files(it) }
                val cutter = thread {
                    world.awaitTransfer()
                    Thread.sleep(1500)
                    proxy.connected = false
                }
                val outcome = world.syncUnchecked(world.task(mode.of(world)))
                cutter.join()
                assertEquals(Problem.Network, (outcome as? SyncOutcome.Failed)?.problem) { "$outcome\n" + world.log() }
                assertNoHalfFiles(world, before)
                // Still offline: nothing may happen, above all no deletion.
                val offline = Side.entries.associateWith { world.files(it) }
                assertEquals(Problem.Network, (world.syncUnchecked(world.task(mode.of(world))) as? SyncOutcome.Failed)?.problem) { world.log() }
                assertEquals(offline, Side.entries.associateWith { world.files(it) })

                proxy.connected = true
                val next = world.syncUnchecked(world.task(mode.of(world)))
                assertTrue(next is SyncOutcome.Done) { "$next\n" + world.log() }
                world.check()
            }
        }
    }
}
