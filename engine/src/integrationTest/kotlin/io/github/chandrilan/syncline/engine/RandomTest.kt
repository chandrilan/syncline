package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.Side.Local
import io.github.chandrilan.syncline.engine.Side.Remote
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Timeout
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.io.path.Path
import kotlin.random.Random

/**
 * Changes both sides at random, cuts off some runs, and checks that no content ever disappears and that both
 * sides end up as they should.
 *
 * The seed decides about everything but the server's speed. It is in the name and the message of each test:
 * `SYNCLINE_SEED=123 ./gradlew :engine:integrationTest --tests '*RandomTest'` repeats one of them.
 * `SYNCLINE_RANDOM_CASES` sets how many there are.
 */
class RandomTest {
    companion object {
        /** From a character to its wide twin, which rclone uses for those that Android refuses. */
        private const val WIDE = 0xFEE0

        private val names = NamesTest.oddNames.filterNot { it.startsWith("file.conflict") }.take(16) +
            listOf("a", "b.txt", "c.tar.gz", "d/e", "d/f/g.txt", "d/f/h", "Fotos/2026/IMG 1.jpg", "Fotos/2026/IMG 2.jpg", "Ümlaut/ß")

        @JvmStatic
        fun seeds(): List<Int> = System.getenv("SYNCLINE_SEED")?.let { listOf(it.toInt()) }
            ?: List(System.getenv("SYNCLINE_RANDOM_CASES")?.toInt() ?: 8) { Random.nextInt(1, Int.MAX_VALUE) }
    }

    @Timeout(10, unit = TimeUnit.MINUTES)
    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    fun `random changes lose nothing`(seed: Int) = Proxy(8080).use { proxy ->
        World(environment = mapOf("RCLONE_BWLIMIT" to "8M"), url = proxy.nextcloud).use { world -> Case(seed, world, proxy).run() }
    }

    /**
     * The same where the local folder ignores case and refuses some characters. Here files also change the case of their names.
     * `SYNCLINE_PHONE_STORAGE` is such a folder.
     */
    @EnabledIfEnvironmentVariable(named = "SYNCLINE_PHONE_STORAGE", matches = ".+")
    @Timeout(10, unit = TimeUnit.MINUTES)
    @ParameterizedTest(name = "seed {0}")
    @MethodSource("seeds")
    fun `random changes lose nothing on a phone`(seed: Int) = Proxy(8080).use { proxy ->
        val storage = Path(System.getenv("SYNCLINE_PHONE_STORAGE"))
        World(environment = mapOf("RCLONE_BWLIMIT" to "8M"), url = proxy.nextcloud, phone = storage).use { world ->
            Case(seed, world, proxy, phone = true).run()
        }
    }

    private sealed interface Result
    private data object Conflict : Result
    private data class Content(val content: String?) : Result {
        override fun toString() = content?.take(80) ?: "deleted"
    }

    private class Case(private val seed: Int, private val world: World, private val proxy: Proxy, private val phone: Boolean = false) {
        private val random = Random(seed)
        private val steps = mutableListOf<String>()
        private var version = 0

        private val backupHere = world.twoWay.localBackup
        private val backupThere = world.twoWay.remoteBackup
        private val mode: SyncMode = when (random.nextInt(8)) {
            0 -> SyncMode.Upload(delete = false, backupThere)
            1 -> SyncMode.Upload(delete = true, backupThere)
            2 -> SyncMode.Download(delete = false, backupHere)
            3 -> SyncMode.Download(delete = true, backupHere)
            else -> world.twoWay.copy(conflicts = ConflictRule.entries.random(random))
        }
        private val task = world.task(mode)

        /** The last common state of a two-way task. */
        private var base: FileContents = emptyMap()

        /**
         * Files that were the same on both sides after a run was cut off. rclone may already count them as common,
         * but only if it had the time to write that down.
         */
        private val settled = mutableListOf<Map<String, Content>>()

        private var interrupted = false

        /** Files whose name got a new case since the last run that finished. */
        private val recased = mutableSetOf<String>()

        /** The same for all names that are one file on a phone. */
        private fun key(path: String) = if (!phone) path else
            path.map { if (it in '\uFF01'..'\uFF5E') it - WIDE else it }.joinToString("").uppercase(Locale.ROOT).lowercase(Locale.ROOT)

        private fun files(side: Side): FileContents {
            val files = world.files(side)
            return files.mapKeys { key(it.key) }.also { assertEquals(files.size, it.size) { "two names for one file: ${files.keys}\n" + explain() } }
        }

        private fun put(side: Side, files: Map<String, ByteArray>) {
            if (!phone) return world.put(side, files)
            val existing = world.files(side).keys.associateBy(::key)
            val renamed = files.mapKeys { (path, _) ->
                val folder = path.substringBeforeLast('/', "")
                val name = path.substringAfterLast('/').let { if (mode !is SyncMode.Upload && random.nextBoolean()) it.uppercase(Locale.ROOT) else it }
                (if (folder.isEmpty()) name else "$folder/$name").map { if (side == Local && it in "\"*:<>?\\|") it + WIDE else it }.joinToString("")
            }
            steps += "$side: names ${renamed.keys}"
            val old = renamed.keys.mapNotNull { name -> existing[key(name)].takeIf { it != name } }
            old.mapTo(recased, ::key)
            world.delete(side, old)
            world.put(side, renamed)
        }

        private fun delete(side: Side, paths: Collection<String>) {
            val existing = if (phone) world.files(side).keys.associateBy(::key) else emptyMap()
            world.delete(side, paths.map { existing[it] ?: it })
        }

        private fun sync(options: SyncOptions = SyncOptions()) =
            // On a phone a new case is a new name for the same file, which the checks of World would take for two changes.
            if (phone) world.syncUnchecked(task, options) else world.sync(task, options)

        private fun explain() = "SYNCLINE_SEED=$seed repeats this. $mode\n" + steps.joinToString("\n") + "\n" + world.log()

        fun run() {
            repeat(10) { round ->
                Side.entries.forEach(::change)
                if (round > 0 && random.nextInt(3) == 0) interrupted() else completed()
            }
            completed()
            assertEquals(SyncReport(), done(sync()).report) { "a second run changed something\n" + explain() }
        }

        private fun change(side: Side) {
            val files = files(side).filterKeys(world::isComplete)
            val written = mutableMapOf<String, ByteArray>()
            // Nothing on one side at the start is another topic, see RefusalTest.
            repeat(if (files.isEmpty()) 8 else random.nextInt(6)) {
                val content = "$side ${1000 + version++}"
                val size = if (random.nextInt(6) == 0) random.nextInt(1, 6_000_000) else 0
                written[names.random(random)] = if (size == 0) content.toByteArray() else content.toByteArray().copyOf(size)
            }
            // Something always remains, as an empty side is refused. That is the topic of another test.
            val changed = written.keys.mapTo(mutableSetOf(), ::key)
            val deleted = files.keys.sorted().shuffled(random).take(random.nextInt(4)).filter { it !in changed }
                .take(maxOf(0, files.size - 3))
            steps += "$side: write ${written.map { "${it.key} (${it.value.size})" }}, delete $deleted"
            put(side, written)
            delete(side, deleted)
        }

        private fun assertNothingLost(before: Set<String>) {
            val lost = before - world.allContents()
            assertTrue(lost.isEmpty()) { "lost: ${lost.map { it.take(80) }}\n" + explain() }
        }

        private fun interrupted() {
            val before = world.allContents()
            val wait = random.nextLong(100, 4000)
            val how = random.nextInt(3)
            steps += listOf("kill", "cancel", "offline")[how] + " after $wait ms"
            when (how) {
                0 -> {
                    val killer = thread { Thread.sleep(wait); world.kill() }
                    world.syncUnchecked(task)
                    killer.join()
                    world.expireLocks()
                }
                1 -> runBlocking(Dispatchers.IO) {
                    val job = launch { world.engine.sync(task) }
                    delay(wait)
                    job.cancelAndJoin()
                }
                else -> {
                    // Sometimes short enough for rclone to go on. A long outage is the topic of S9.
                    val outage = random.nextLong(500, 10_000)
                    val cutter = thread {
                        Thread.sleep(wait)
                        proxy.connected = false
                        Thread.sleep(outage)
                        proxy.connected = true
                    }
                    world.syncUnchecked(task)
                    cutter.join()
                }
            }
            unfinished(before)
        }

        /** After a run that did not finish. */
        private fun unfinished(before: Set<String>) {
            interrupted = true
            assertNothingLost(before)
            val local = files(Local)
            val remote = files(Remote)
            settled += (base.keys + local.keys + remote.keys).filter { local[it] == remote[it] }.associateWith { Content(local[it]) }
        }

        private fun done(outcome: SyncOutcome): SyncOutcome.Done {
            assertTrue(outcome is SyncOutcome.Done) { "$outcome\n" + explain() }
            return outcome as SyncOutcome.Done
        }

        private fun completed(attempt: Int = 1) {
            val local = files(Local).filterKeys(world::isComplete)
            val remote = files(Remote).filterKeys(world::isComplete)
            val before = world.allContents(listOf(local, remote))
            steps += "sync"
            var outcome = sync()
            if (outcome is SyncOutcome.Blocked) {
                val reason = outcome.reason
                assertTrue(reason is BlockReason.TooManyDeletes || reason is BlockReason.EverythingChanged) { "$reason\n" + explain() }
                steps += "approve $reason"
                outcome = sync(SyncOptions(approvedDeletes = outcome.report.count(Change.Kind.Deleted)))
            }
            if (outcome is SyncOutcome.Failed && attempt < 3) {
                // When several files move into a new folder at once, Nextcloud sometimes answers 500 although it moved
                // the file, and leaves a lock behind. The run after the lock has expired has to cope.
                steps += "failed: ${outcome.problem}"
                unfinished(before)
                Thread.sleep(31_000)
                return completed(attempt + 1)
            }
            val report = done(outcome).report
            assertNothingLost(before)
            when (mode) {
                is SyncMode.Upload -> checkOneWay(Local, local, remote)
                is SyncMode.Download -> checkOneWay(Remote, remote, local)
                is SyncMode.TwoWay -> checkTwoWay(local, remote, report)
            }
        }

        private fun checkOneWay(source: Side, from: FileContents, to: FileContents) {
            assertSameFiles(from, files(source), "the source changed")
            assertSameFiles(if (mode.mayDelete) from else to + from, files(source.other), "wrong target")
        }

        private fun checkTwoWay(local: FileContents, remote: FileContents, report: SyncReport) {
            val after = files(Local)
            assertSameFiles(after, files(Remote), "the sides differ")
            val conflicts = report.conflicts.mapTo(mutableSetOf(), ::key)
            val possible = (local.keys + remote.keys).associateWith { path ->
                val old = setOf(base[path]) + settled.mapNotNull { state -> state[path] }.map { it.content }
                old.map { resolve(it, local[path], remote[path]) }.toSet()
            }
            // The first run merges and keeps the newer version, the other one is in the backup folder.
            val merged = base.isEmpty()
            for ((path, results) in possible) {
                when {
                    path in conflicts -> {
                        assertTrue(Conflict in results || path in recased && interrupted) { "$path is no conflict but one of $results\n" + explain() }
                        for (content in listOf(local[path], remote[path])) {
                            assertTrue(content in after.values) { "conflict over $path: ${content?.take(80)} is not visible\n" + explain() }
                        }
                    }
                    merged && Conflict in results ->
                        assertTrue(after[path] == local[path] || after[path] == remote[path]) { "$path is mixed up\n" + explain() }
                    // A run that was cut off may have given the old version in the cloud its new name already, and then takes
                    // it for a change. Nothing is overwritten, as both versions stay visible.
                    path in recased && interrupted && after[path] in listOf(local[path], remote[path]) &&
                        listOfNotNull(local[path], remote[path]).all { it in after.values } -> Unit
                    else -> assertTrue(Content(after[path]) in results) { "$path is ${after[path]?.take(80)}, not one of $results\n" + explain() }
                }
            }
            val more = after.keys - possible.keys
            assertEquals(emptyList<String>(), more.filter { "conflict" !in it }) { "should not exist\n" + explain() }
            settled.clear()
            recased.clear()
            interrupted = false
            base = after
        }

        /** What a run has to make of the last common [old] state and the two sides. */
        private fun resolve(old: String?, here: String?, there: String?): Result = when {
            here == there || there == old -> Content(here)
            here == old -> Content(there)
            // A change wins against a deletion.
            here == null -> Content(there)
            there == null -> Content(here)
            else -> Conflict
        }

        private fun assertSameFiles(expected: FileContents, actual: FileContents, what: String) {
            if (expected != actual) assertEquals(expected.short(), actual.short()) { what + "\n" + explain() }
        }

        private fun FileContents.short() = mapValues { it.value.take(80) }
    }
}
