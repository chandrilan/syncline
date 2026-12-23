package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.Change.Kind.Deleted
import io.github.chandrilan.syncline.engine.Side.Local
import io.github.chandrilan.syncline.engine.Side.Remote
import io.github.chandrilan.syncline.engine.storage.NextcloudLogin
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant
import java.util.Base64
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteExisting
import kotlin.io.path.deleteRecursively
import kotlin.io.path.extension
import kotlin.io.path.name
import kotlin.io.path.pathString
import kotlin.io.path.walk
import kotlin.io.path.writeText

/** S6 and S7 of docs/PLAN.md: runs that must not start. [World.sync] checks that they change nothing. */
@OptIn(ExperimentalPathApi::class)
class RefusalTest {
    private val ten = Array(10) { "f$it" to "v1" }

    @ParameterizedTest
    @EnumSource(names = ["UploadDelete", "DownloadDelete", "TwoWay"])
    fun `S6 too many deletions need an approval`(mode: Mode) = World().use { world ->
        world.put(mode.source, *ten)
        world.syncDone(mode.of(world))
        world.delete(mode.source, List(6) { "f$it" })
        val task = world.task(mode.of(world))

        val refused = SyncOutcome.Blocked(
            BlockReason.TooManyDeletes(mode.source.other, 6, 10, 50),
            SyncReport(List(6) { Change(mode.source.other, "f$it", Deleted) }.toSet()),
        )
        assertEquals(refused, world.preview(task))
        assertEquals(refused, world.sync(task))
        assertEquals(refused, world.sync(task, SyncOptions(approvedDeletes = 5)))
        // The refusal left no trace: with a higher limit or an approval the same run goes through.
        assertEquals(6, world.syncDone(mode.of(world), options = SyncOptions(approvedDeletes = 6)).count(Deleted))
        assertEquals(4, world.assertSame().size)
    }

    @Test
    fun `S6 deletions on the server count as well`() = World().use { world ->
        world.put(Local, *ten)
        world.syncDone(world.twoWay)
        world.delete(Remote, List(6) { "f$it" })
        assertEquals(BlockReason.TooManyDeletes(Local, 6, 10, 50), (world.sync(world.task(world.twoWay)) as SyncOutcome.Blocked).reason)
    }

    @ParameterizedTest
    @EnumSource
    fun `S7 an empty local folder empties nothing`(mode: Mode) = World().use { world ->
        world.put(Local, *ten)
        world.syncDone(if (mode == Mode.TwoWay) world.twoWay else SyncMode.Upload(delete = false))
        world.delete(Local, ten.map { it.first })
        when (val outcome = world.sync(world.task(mode.of(world)))) {
            is SyncOutcome.Blocked -> assertEquals(BlockReason.FolderEmpty(Local), outcome.reason)
            // A download fills the folder, and an upload without deletions has nothing to do.
            else -> assertTrue(outcome is SyncOutcome.Done && mode != Mode.UploadDelete && mode != Mode.TwoWay) { "$outcome\n" + world.log() }
        }
        assertEquals(10, world.files(Remote).size)
    }

    @ParameterizedTest
    @EnumSource
    fun `S7 an empty or missing remote folder empties nothing`(mode: Mode) = World().use { world ->
        world.put(Local, *ten)
        world.syncDone(if (mode == Mode.TwoWay) world.twoWay else SyncMode.Upload(delete = false))
        for (missing in listOf(false, true)) {
            world.deleteRemoteFolder()
            if (!missing) world.createRemoteFolder()
            val outcome = world.sync(world.task(mode.of(world)))
            if (mode == Mode.Upload || mode == Mode.UploadDelete) {
                assertTrue(outcome is SyncOutcome.Done) { "$outcome\n" + world.log() }
            } else if (mode == Mode.Download && !missing) {
                assertEquals(SyncOutcome.Done(SyncReport()), outcome)
            } else {
                val expected = if (missing && mode != Mode.TwoWay) BlockReason.FolderMissing(Remote) else BlockReason.FolderEmpty(Remote)
                assertEquals(expected, (outcome as? SyncOutcome.Blocked)?.reason) { "$outcome\n" + world.log() }
            }
            assertEquals(10, world.files(Local).size)
        }
    }

    @ParameterizedTest
    @EnumSource(Side::class)
    fun `S7 an emptied side empties the other one if the user agrees`(side: Side) = World().use { world ->
        world.put(Local, "a.txt" to "1", "b/c.txt" to "2", "d.txt" to "3")
        world.syncDone(world.twoWay)
        world.delete(side, "a.txt", "b/c.txt", "d.txt")
        // The user has not seen this one, so it must not go but come back.
        world.put(side.other, "d.txt" to "changed since")
        val task = world.task(world.twoWay)
        val refused = SyncOutcome.Blocked(BlockReason.FolderEmpty(side), SyncReport(setOf("a.txt", "b/c.txt", "d.txt").mapTo(mutableSetOf()) { Change(side.other, it, Deleted) }))
        assertEquals(refused, world.sync(task))
        assertEquals(refused, world.preview(task))
        assertEquals(2, world.syncDone(world.twoWay, options = SyncOptions(approvedDeletes = 3)).count(Deleted))
        assertEquals(mapOf("d.txt" to "changed since"), world.assertSame())
        assertTrue(world.backups().containsAll(listOf("1", "2")))
        // And it goes on as usual.
        world.put(side, "e.txt" to "4")
        world.syncDone(world.twoWay)
        world.delete(side, "d.txt")
        assertEquals(1, world.syncDone(world.twoWay).count(Deleted))
        assertEquals(setOf("e.txt"), world.assertSame().keys)
    }

    @Test
    fun `S7 the last file may go, and both sides may be empty`() = World().use { world ->
        world.put(Local, "a.txt" to "1")
        world.syncDone(world.twoWay)
        world.delete(Remote, "a.txt")
        world.syncDone(world.twoWay, options = SyncOptions(approvedDeletes = 1))
        assertEquals(emptyMap<String, String>(), world.assertSame())
        world.syncDone(world.twoWay)
        world.put(Remote, "b.txt" to "2")
        world.syncDone(world.twoWay)
        world.delete(Local, "b.txt")
        world.delete(Remote, "b.txt")
        world.syncDone(world.twoWay)
        world.syncDone(world.twoWay)
        assertEquals(emptyMap<String, String>(), world.assertSame())
    }

    @Test
    fun `S6 a file that is replaced by another one is no reason to ask`() = World().use { world ->
        world.put(Local, "a.txt" to "1")
        world.syncDone(world.twoWay)
        world.delete(Remote, "a.txt")
        world.put(Remote, "b.txt" to "2")
        world.syncDone(world.twoWay)
        assertEquals(mapOf("b.txt" to "2"), world.assertSame())
        assertTrue("1" in world.backups())
    }

    @ParameterizedTest
    @EnumSource
    fun `S7 a missing local folder empties nothing`(mode: Mode) = World().use { world ->
        world.put(Local, *ten)
        world.syncDone(if (mode == Mode.TwoWay) world.twoWay else SyncMode.Upload(delete = false))
        world.local.deleteRecursively()
        val outcome = world.syncUnchecked(world.task(mode.of(world)))
        if (mode == Mode.Download || mode == Mode.DownloadDelete) assertEquals(10, world.assertSame().size)
        else assertEquals(SyncOutcome.Blocked(BlockReason.FolderMissing(Local)), outcome)
        assertEquals(10, world.files(Remote).size)
    }

    private fun World.stateFiles(ending: String) = stateDir.walk().filter { it.extension == ending }.toList()

    @Test
    fun `S7 a lost common state merges again and deletes nothing`() = World().use { world ->
        world.put(Local, *ten)
        world.syncDone(world.twoWay)
        world.delete(Local, "f1")
        world.put(Local, "f2" to "local")
        world.put(Remote, "f2" to "remote, newer", "f3" to "remote")
        (world.stateFiles("lst") + world.stateFiles("lst-old")).forEach { it.deleteExisting() }
        assertEquals(0, world.syncDone(world.twoWay).count(Deleted))
        val files = world.assertSame()
        assertEquals(10, files.size)
        assertEquals("remote, newer", files["f2"])
        assertTrue("local" in world.backups())
    }

    @Test
    fun `S7 half of the common state is not enough to go on`() = World().use { world ->
        world.put(Local, *ten)
        world.syncDone(world.twoWay)
        // Until now there are no old lists. The next run would make them.
        world.syncDone(world.twoWay)
        (world.stateFiles("lst") + world.stateFiles("lst-old")).filter { "path1" in it.name }.forEach { it.deleteExisting() }
        world.delete(Local, "f1")
        val task = world.task(world.twoWay)
        assertEquals(BlockReason.BaselineUnusable, (world.sync(task) as? SyncOutcome.Blocked)?.reason) { world.log() }
        // It stays that way until the user decides.
        assertEquals(SyncOutcome.Blocked(BlockReason.BaselineUnusable), world.sync(task))
        world.engine.reset(task)
        world.syncDone(world.twoWay)
        assertEquals(10, world.assertSame().size)
    }

    @Test
    fun `S7 a foreign lock is respected`() = World().use { world ->
        world.put(Local, *ten)
        world.syncDone(world.twoWay)
        world.put(Local, "f1" to "v2")
        val listing = world.stateFiles("lst").first()
        val session = listing.pathString.removeSuffix(".lst").removeSuffix(".path1").removeSuffix(".path2")
        val lock = listing.resolveSibling("$session.lck")
        val now = Instant.now()
        lock.writeText("""{"Session":"$session","TimeRenewed":"$now","TimeExpires":"${now.plusSeconds(100)}"}""")
        assertEquals(SyncOutcome.Blocked(BlockReason.Locked), world.sync(world.task(world.twoWay)))
        lock.writeText("""{"Session":"$session","TimeRenewed":"$now","TimeExpires":"${now.minusSeconds(1)}"}""")
        assertEquals(1, world.syncDone(world.twoWay).changes.size)
    }

    @Test
    fun `S7 a replaced folder is noticed`() = World().use { world ->
        val many = Array(30) { "f$it" to "v1" }
        world.put(Local, *many)
        world.syncDone(world.twoWay)
        world.put(Local, *Array(30) { "f$it" to "something else" })
        val outcome = world.sync(world.task(world.twoWay)) as SyncOutcome.Blocked
        assertEquals(BlockReason.EverythingChanged(Local), outcome.reason)
        assertEquals(30, outcome.report.changes.size)
    }

    @Test
    fun `S7 a folder with a single file can be edited`() = World().use { world ->
        world.put(Local, "passwords.kdbx" to "v1")
        world.syncDone(world.twoWay)
        world.put(Remote, "passwords.kdbx" to "v2")
        world.syncDone(world.twoWay)
        assertEquals(mapOf("passwords.kdbx" to "v2"), world.assertSame())
    }

    @Test
    fun `S7 a wrong login is reported as such`() {
        World(environment = mapOf("RCLONE_CONFIG_NEXTCLOUD_USER" to "nobody")).use { stranger ->
            stranger.put(Local, *ten)
            for (mode in Mode.entries) {
                val outcome = stranger.sync(stranger.task(mode.of(stranger)))
                assertEquals(Problem.LoginRejected, (outcome as? SyncOutcome.Failed)?.problem) { "$mode $outcome\n" + stranger.log() }
            }
        }
    }

    @Test
    fun `a real Nextcloud forgets the app password of a removed storage`(): Unit = runBlocking {
        fun ask(path: String, user: String): Pair<Int, String> {
            val connection = URI("http://127.0.0.1:8080/ocs/v2.php/$path").toURL().openConnection() as HttpURLConnection
            connection.setRequestProperty("Authorization", "Basic " + Base64.getEncoder().encodeToString(user.toByteArray()))
            connection.setRequestProperty("OCS-APIRequest", "true")
            return connection.responseCode to (if (connection.responseCode == 200) connection.inputStream.readBytes().decodeToString() else "")
        }
        val (_, answer) = ask("core/getapppassword", "tester:Only-For-Tests-1")
        val password = answer.substringAfter("<apppassword>").substringBefore("</apppassword>")
        val storage = NextcloudLogin.storage("cloud", NextcloudLogin.Account("http://127.0.0.1:8080", "tester", password, "tester"))
        assertEquals(200, ask("cloud/user", "tester:$password").first)
        assertTrue(NextcloudLogin("tests").revoke(storage))
        assertEquals(401, ask("cloud/user", "tester:$password").first)
    }
}
