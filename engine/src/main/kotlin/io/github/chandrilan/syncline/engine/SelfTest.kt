package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.rclone.RcloneClient
import io.github.chandrilan.syncline.engine.rclone.RcloneCommand
import io.github.chandrilan.syncline.engine.rclone.RcloneExit
import io.github.chandrilan.syncline.engine.rclone.RcloneMessage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.time.Instant
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteExisting
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.isRegularFile
import kotlin.io.path.name
import kotlin.io.path.outputStream
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.walk
import kotlin.io.path.writeText
import kotlin.math.abs
import kotlin.random.Random

/**
 * Where a [SelfTest] may do what it wants. Both folders lie in a [BACKUP_FOLDER], which no task ever syncs, so the
 * test cannot get into the way of the user's own files.
 *
 * @param volume the top of a storage of the phone, for example `/storage/emulated/0`
 * @param storage the top of a storage in the cloud, or a share or bucket on it
 * @param key makes the names unique, so that two phones can test at the same time
 */
public class Scratch(volume: Path, storage: RemoteFolder, key: String, backups: String = BACKUP_FOLDER) {
    init {
        require(KEY.matches(key)) { "invalid key" }
    }

    /** Only [SelfTest] creates and deletes these. */
    internal val local: Path = volume.resolve(BACKUP_FOLDER).resolve(PREFIX + key)
    internal val remote: RemoteFolder = RemoteFolder(storage.remote, "${storage.path}/$backups/$PREFIX$key".trim('/'))

    public companion object {
        internal const val PREFIX = "self-test-"
        private val KEY = Regex("[0-9a-f]{8}")

        public fun newKey(): String = "%08x".format(Random.nextInt())
    }
}

/**
 * Tries out on this very phone and with this very storage what the tests of the project check elsewhere. Uses the
 * same engine as real runs. What it finds is compared with the files themselves, not with what rclone says.
 *
 * @param stateDir for the test alone, is deleted with it
 */
@OptIn(ExperimentalPathApi::class)
public class SelfTest(
    rclone: RcloneClient,
    private val scratch: Scratch,
    private val stateDir: Path,
    hasStorageAccess: (Path) -> Boolean = { true },
) {
    public enum class Check {
        /** The storage can be reached and lets the app write. Without it nothing else is tried. */
        Connect,

        /** New, changed and deleted files of either side arrive, and a run without changes does nothing. */
        BothWays,

        /** Edits that do not change the size are seen, and downloads keep their time. */
        ChangeTimes,

        /** Accents, spaces and other scripts in names. */
        Names,

        /** An empty folder or too many deletions stop the run, and what is deleted goes to the backup. */
        Deletions,

        /** Both versions stay when both sides change a file. */
        Conflict,

        /** A run that is stopped in the middle is made up for. */
        Interruption,
    }

    public enum class Verdict { Passed, Failed, Skipped }

    /** @property detail what went wrong or why it was skipped, in English and possibly with names of files and servers */
    public data class Result(val check: Check, val verdict: Verdict, val detail: String? = null)

    private class Unexpected(message: String) : Exception(message)
    private class NotPossible(message: String) : Exception(message)

    private val errors = ArrayDeque<String>()
    private val client = object : RcloneClient {
        override suspend fun run(command: RcloneCommand, onMessage: (RcloneMessage) -> Unit): RcloneExit = rclone.run(command) { message ->
            if (message.level == RcloneMessage.Level.Error) synchronized(errors) {
                errors += listOfNotNull(message.file, message.text).joinToString(": ")
                if (errors.size > MOST_ERRORS) errors.removeFirst()
            }
            onMessage(message)
        }
    }
    private val engine = SyncEngine(client, stateDir, hasStorageAccess)

    /**
     * Carries out [checks] one after the other. Whatever happens, both folders are deleted afterwards.
     *
     * @param onResult called after each check
     */
    public suspend fun run(checks: Collection<Check> = Check.entries, onResult: suspend (Result) -> Unit = {}): List<Result> {
        val results = mutableListOf<Result>()
        try {
            for (check in listOf(Check.Connect) + (checks - Check.Connect)) {
                val connected = results.all { it.check != Check.Connect || it.verdict == Verdict.Passed }
                val result = if (connected) carryOut(check) else Result(check, Verdict.Skipped, "the storage cannot be used")
                results += result
                onResult(result)
            }
        } finally {
            withContext(NonCancellable) { tidyUp() }
        }
        return results
    }

    /** Deletes what a test left behind, for example because Android ended the app. */
    public suspend fun tidyUp() {
        try {
            // The scratch folder has a name that nobody else uses, see Scratch.
            client.run(RcloneCommand(listOf("purge", scratch.remote.address) + QUIET))
            scratch.local.deleteRecursively()
            stateDir.deleteRecursively()
        } catch (_: IOException) {
            // Nothing depends on it, and the folder is never synced.
        }
    }

    private suspend fun carryOut(check: Check): Result {
        synchronized(errors) { errors.clear() }
        val problem = try {
            val place = Place(check.name.lowercase())
            when (check) {
                Check.Connect -> connect()
                Check.BothWays -> place.bothWays()
                Check.ChangeTimes -> place.changeTimes()
                Check.Names -> place.names()
                Check.Deletions -> place.deletions()
                Check.Conflict -> place.conflict()
                Check.Interruption -> place.interruption()
            }
            return Result(check, Verdict.Passed)
        } catch (e: NotPossible) {
            return Result(check, Verdict.Skipped, e.message)
        } catch (e: Unexpected) {
            e.message.orEmpty()
        } catch (e: IOException) {
            e.toString()
        }
        return Result(check, Verdict.Failed, (listOf(problem) + synchronized(errors) { errors.toList() }).joinToString("\n"))
    }

    private suspend fun rclone(vararg arguments: String) {
        if (!client.run(RcloneCommand(arguments.toList() + QUIET)).ok) throw Unexpected("rclone ${arguments.first()} failed")
    }

    private suspend fun connect() {
        scratch.local.createDirectories()
        rclone("mkdir", scratch.remote.address)
        val here = scratch.local.resolve("connect/there").createDirectories()
        here.resolve("hello.txt").writeText("hello")
        rclone("copy", here.toString(), scratch.remote.child("connect").address)
        val back = scratch.local.resolve("connect/back")
        rclone("copy", scratch.remote.child("connect").address, back.toString())
        if (contents(back) != contents(here)) throw Unexpected("a file came back different")
    }

    /** A pair of folders for one check, so that a failed check does not disturb the next one. */
    private inner class Place(name: String) {
        private val root = scratch.local.resolve(name)
        private val remoteRoot = scratch.remote.child(name)
        private val local = root.resolve("phone")
        private val remote = remoteRoot.child("cloud")
        private val localOld = root.resolve("old")
        private val remoteOld = remoteRoot.child("old")
        private val both = SyncMode.TwoWay(localOld, remoteOld)

        suspend fun bothWays() {
            putLocal("a" to "one", "b" to "two", "folder/c" to "three", "d" to "four", "e" to "five")
            putRemote("f" to "six", "g" to "seven", "folder/h" to "eight")
            sync()
            expect(same().keys == setOf("a", "b", "folder/c", "d", "e", "f", "g", "folder/h")) { "the first sync did not bring both sides together" }
            later()
            putLocal("new here" to "new", "a" to "longer than before")
            putRemote("new there" to "new", "f" to "also longer than before")
            local.resolve("b").deleteExisting()
            deleteRemote("g")
            sync()
            val files = same()
            expect(files.keys == setOf("a", "folder/c", "d", "e", "f", "folder/h", "new here", "new there")) { "wrong files: ${files.keys}" }
            expect(files["a"] == digest("longer than before") && files["f"] == digest("also longer than before")) { "a change did not arrive" }
            val idle = sync()
            expect(idle.changes.isEmpty()) { "a run without changes did something: ${idle.changes}" }
        }

        suspend fun changeTimes() {
            putLocal("note" to "first")
            sync(SyncMode.Upload(delete = false))
            later()
            putLocal("note" to "other")
            sync(SyncMode.Upload(delete = false))
            expect(remoteFiles()["note"] == digest("other")) { "an upload missed a change of the same size" }
            later()
            putRemote("note" to "third")
            sync(SyncMode.Download(delete = false))
            expect(contents(local)["note"] == digest("third")) { "a download missed a change of the same size" }

            val wanted = Instant.parse("2020-02-29T12:34:56Z")
            putRemote("old photo" to "x", time = wanted)
            sync(SyncMode.Download(delete = false))
            val found = local.resolve("old photo").getLastModifiedTime().toInstant()
            // FAT, as on many storage cards, only knows every other second.
            expect(abs(found.epochSecond - wanted.epochSecond) <= 2) { "the time of a download is $found instead of $wanted" }
        }

        suspend fun names() {
            putLocal("Grüße/Käse & Brot (1).txt" to "one", "日本語/写真 🎉.txt" to "two", "it's [a] {test} #5 100%.txt" to "three")
            putRemote("Ärger/Übung + mehr.txt" to "four", "ελληνικά/имя.txt" to "five")
            sync()
            expect(same().size == 5) { "not every name arrived: ${contents(local).keys}" }
            val idle = sync()
            expect(idle.changes.isEmpty()) { "names are not recognized again: ${idle.changes}" }
        }

        suspend fun deletions() {
            val names = (1..10).map { "file $it" }
            putLocal(*names.map { it to "content of $it" }.toTypedArray())
            sync()
            val before = same()
            for (name in names.take(8)) local.resolve(name).deleteExisting()
            refused("8 of 10 deletions")
            expect(remoteFiles() == before) { "a refused run changed something" }
            sync(options = SyncOptions(approvedDeletes = 8))
            expect(same().keys == names.drop(8).toSet()) { "agreed deletions were not carried out" }
            val old = contents(download(remoteOld)).values.toSet()
            expect(old.containsAll(names.take(8).map { digest("content of $it") })) { "deleted files are missing in the backup" }
            for (name in names.drop(8)) local.resolve(name).deleteExisting()
            refused("an empty folder")
            expect(remoteFiles().size == 2) { "an empty folder emptied the other side" }
        }

        private suspend fun refused(what: String) {
            val outcome = engine.sync(SyncTask(local, remote, both))
            expect(outcome is SyncOutcome.Blocked) { "$what did not stop the run: ${outcome.short()}" }
        }

        suspend fun conflict() {
            putLocal("plan.txt" to "at first", "other" to "x", "more" to "y")
            sync()
            later()
            putLocal("plan.txt" to "from the phone")
            putRemote("plan.txt" to "from the storage")
            val report = sync()
            expect(report.conflicts == setOf("plan.txt")) { "the conflict was not reported: ${report.conflicts}" }
            expect(same().values.containsAll(listOf("from the phone", "from the storage").map(::digest))) { "a version is gone" }
        }

        suspend fun interruption() {
            putLocal("small" to "x")
            sync()
            local.resolve("large").outputStream().use { out -> repeat(LARGE_MIB) { out.write(Random.nextBytes(1 shl 20)) } }
            val busy = CompletableDeferred<Unit>()
            val stopped = coroutineScope {
                val run = async { engine.sync(SyncTask(local, remote, both)) { if (it.transferring.isNotEmpty()) busy.complete(Unit) } }
                select {
                    run.onAwait { false }
                    busy.onAwait { true }
                }.also { run.cancelAndJoin() }
            }
            if (!stopped) throw NotPossible("the transfer was over before it could be stopped")
            expect("large" in contents(local)) { "the file is gone from the phone" }
            sync()
            expect(same().keys == setOf("small", "large")) { "wrong files after the interruption: ${contents(local).keys}" }
        }

        // Tools

        private suspend fun sync(mode: SyncMode = both, options: SyncOptions = SyncOptions()): SyncReport {
            val outcome = engine.sync(SyncTask(local, remote, mode), options)
            if (outcome !is SyncOutcome.Done) throw Unexpected("the sync did not succeed: ${outcome.short()}")
            return outcome.report
        }

        private suspend fun same(): Map<String, String> {
            val here = contents(local)
            val there = remoteFiles()
            expect(here == there) { "the sides differ: ${(here.entries - there.entries + (there.entries - here.entries)).map { it.key }.toSet()}" }
            return here
        }

        private fun putLocal(vararg files: Pair<String, String>) = write(local, files, null)

        private suspend fun putRemote(vararg files: Pair<String, String>, time: Instant? = null) {
            val staging = fresh("staging")
            write(staging, files, time)
            rclone("copy", staging.toString(), remote.address, "--ignore-times")
        }

        private suspend fun deleteRemote(path: String) = rclone("deletefile", "${remote.address}/$path")
        private suspend fun remoteFiles() = contents(download(remote))
        private suspend fun download(folder: RemoteFolder): Path = fresh("copy").also { rclone("copy", folder.address, it.toString()) }
        private fun fresh(name: String): Path = root.resolve(name).apply { deleteRecursively() }.createDirectories()

        private fun write(folder: Path, files: Array<out Pair<String, String>>, time: Instant?) {
            for ((path, text) in files) {
                val file = folder.resolve(path).createParentDirectories()
                file.writeText(text)
                if (time != null) file.setLastModifiedTime(FileTime.from(time))
            }
        }
    }

    private inline fun expect(condition: Boolean, message: () -> String) {
        if (!condition) throw Unexpected(message())
    }

    private fun SyncOutcome.short() = when (this) {
        is SyncOutcome.Done -> "done"
        is SyncOutcome.Blocked -> "blocked, $reason"
        is SyncOutcome.Failed -> "failed, $problem"
    }

    private companion object {
        /** Large enough to be caught in the middle, small enough for a slow line. */
        const val LARGE_MIB = 24
        const val MOST_ERRORS = 5
        val QUIET = listOf("--use-json-log", "--log-level", "ERROR", "--retries", "2", "--low-level-retries", "3")

        /** Many storages only keep whole seconds, storage cards every other one. */
        suspend fun later() = delay(2_100)

        fun RemoteFolder.child(name: String) = RemoteFolder(remote, "$path/$name")

        fun digest(text: String) = digest(text.toByteArray().inputStream())

        private fun digest(input: java.io.InputStream): String {
            val hash = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) return hash.digest().joinToString("") { "%02x".format(it) }
                hash.update(buffer, 0, count)
            }
        }

        /** Path to checksum. */
        fun contents(folder: Path): Map<String, String> {
            if (!folder.exists()) return emptyMap()
            return folder.walk().filter { it.isRegularFile(LinkOption.NOFOLLOW_LINKS) }.associate { file ->
                folder.relativize(file).joinToString("/") { it.name } to Files.newInputStream(file).use(::digest)
            }
        }
    }
}
