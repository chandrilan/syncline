package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.Change.Kind
import io.github.chandrilan.syncline.engine.rclone.RcloneClient
import io.github.chandrilan.syncline.engine.rclone.RcloneCommand
import io.github.chandrilan.syncline.engine.rclone.RcloneExit
import io.github.chandrilan.syncline.engine.rclone.RcloneMessage
import io.github.chandrilan.syncline.engine.rclone.RcloneProcess
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime
import java.security.MessageDigest
import java.text.Normalizer
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.isRegularFile
import kotlin.io.path.pathString
import kotlin.io.path.readText
import kotlin.io.path.setLastModifiedTime
import kotlin.io.path.walk
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText

/** Files of one side: path to content, or to a checksum for large files. */
typealias FileContents = Map<String, String>

/**
 * A local folder, a folder on a real server and an engine for both. Every [sync] is checked: the report must
 * match what really changed, and a refused run must not have changed anything.
 *
 * @param environment for example slows rclone down
 * @param url another address of the same Nextcloud for the runs, but not for the checks
 * @param phone where the local folder goes, if it shall be a place that ignores case, as the shared storage of a phone does
 */
@OptIn(ExperimentalPathApi::class)
class World(storage: String = "nextcloud", environment: Map<String, String> = emptyMap(), url: String? = null, phone: Path? = null) : AutoCloseable {
    private val dir = createTempDirectory("syncline")
    private val localDir = if (phone == null) dir else createTempDirectory(phone, "syncline")
    private val remoteRoot = RemoteFolder(storage, "test-" + UUID.randomUUID().toString().take(8))
    private val logs = mutableListOf<String>()

    val local: Path = localDir.resolve("local").createDirectories()
    val remote = RemoteFolder(storage, remoteRoot.path + "/data")
    val stateDir: Path = dir.resolve("state")
    val twoWay = SyncMode.TwoWay(localDir.resolve("old"), RemoteFolder(storage, remoteRoot.path + "/old"))

    private val client = RcloneProcess(program, if (url == null) config else configWith(url), dir, if (phone == null) environment else environment + likeAndroid)
    private val helper = RcloneProcess(program, config, dir)
    val engine = SyncEngine(Recorder(client), stateDir)

    init {
        // Keeps the folder above in place, so that a missing folder below is no error for the helpers.
        val marker = Files.createDirectories(dir.resolve("marker")).also { it.resolve("marker").writeBytes(ByteArray(1)) }
        rclone("copy", marker.pathString, remoteRoot.address)
    }

    private fun configWith(url: String): Path = dir.resolve("rclone.conf").also {
        it.writeText(config.readText().replaceFirst(Regex("(?m)^url = .*"), "url = $url"))
    }

    /** Keeps what rclone said, for the message of a failed test. */
    private inner class Recorder(private val client: RcloneClient) : RcloneClient {
        override suspend fun run(command: RcloneCommand, onMessage: (RcloneMessage) -> Unit): RcloneExit {
            transferring = false
            val isReal = "--dry-run" !in command.arguments
            synchronized(logs) { logs += "$ rclone " + command.arguments.joinToString(" ") }
            return client.run(command) { message ->
                if (isReal && message.stats?.transferring.orEmpty().any { it.size > 1_000_000 }) transferring = true
                if (message.stats == null) synchronized(logs) { logs += "  ${message.level} ${message.text} ${message.file.orEmpty()}" }
                onMessage(message)
            }.also { synchronized(logs) { logs += "  exit ${it.code}" } }
        }
    }

    fun log(): String = synchronized(logs) { logs.takeLast(400).joinToString("\n") }

    fun task(mode: SyncMode, filters: List<Filter> = emptyList()) = SyncTask(local, remote, mode, filters)

    private fun rclone(vararg arguments: String) = runBlocking {
        val errors = mutableListOf<String>()
        val exit = helper.run(RcloneCommand(arguments.toList() + "--use-json-log")) { errors += it.text }
        check(exit.ok) { "${arguments.toList()}: $errors" }
        exit.output
    }

    // Changing files. Every write gets a later time, two seconds apart, as most servers only store seconds.

    /** Always odd, because the times on SD cards never are. */
    private var time = (Instant.now().epochSecond - 1_000_000) or 1

    private fun write(folder: Path, files: Map<String, ByteArray>) {
        for ((path, content) in files) {
            val file = folder.resolve(path).createParentDirectories()
            file.writeBytes(content)
            time += 2
            file.setLastModifiedTime(FileTime.from(Instant.ofEpochSecond(time)))
        }
    }

    fun put(side: Side, files: Map<String, ByteArray>) {
        if (side == Side.Local) return write(local, files)
        if (files.isEmpty()) return
        val staging = createTempDirectory(dir, "staging")
        write(staging, files)
        rclone("copy", staging.pathString, remote.address, "--ignore-times", "--local-encoding", "None")
        staging.deleteRecursively()
    }

    fun put(side: Side, vararg files: Pair<String, String>) = put(side, files.toMap().mapValues { it.value.toByteArray() })

    fun delete(side: Side, vararg paths: String) = delete(side, paths.toList())

    fun delete(side: Side, paths: Collection<String>) {
        if (side == Side.Local) return paths.forEach { local.resolve(it).deleteExisting() }
        if (paths.isEmpty()) return
        val list = Files.createTempFile(dir, "delete", "").also { it.writeBytes(paths.joinToString("\n").toByteArray()) }
        rclone("delete", remote.address, "--files-from-raw", list.pathString)
    }

    fun createRemoteFolder() {
        rclone("mkdir", remote.address)
    }

    fun deleteRemoteFolder() {
        rclone("purge", remote.address)
    }

    // Looking at files

    fun files(side: Side): FileContents = if (side == Side.Local) read(local) else readRemote(remote)

    /** What the backup folders hold, without the folder per run. */
    fun backups(): List<String> {
        val local = twoWay.localBackup.let { if (it.exists()) read(it) else emptyMap() }
        // Backups never change, so what was fetched once need not be fetched again.
        val copy = dir.resolve("copy of old").createDirectories()
        rclone("sync", remoteRoot.address, copy.pathString, "--filter", "+ /old/**", "--filter", "- *", "--transfers", "8")
        return local.values + read(copy).values
    }

    private fun readRemote(folder: RemoteFolder): FileContents {
        val copy = createTempDirectory(dir, "copy")
        val name = folder.path.substringAfterLast('/')
        // From the folder above, because the folder itself may be missing.
        rclone("copy", remoteRoot.address, copy.pathString, "--filter", "+ /$name/**", "--filter", "- *", "--transfers", "8")
        return copy.resolve(name).let { if (it.exists()) read(it) else emptyMap() }.also { copy.deleteRecursively() }
    }

    private fun read(folder: Path): FileContents = folder.walk().filter { it.isRegularFile() }.associate { file ->
        val content = if (file.fileSize() < 10_000) file.readText() else {
            val hash = MessageDigest.getInstance("SHA-256")
            Files.newInputStream(file).use { input ->
                val buffer = ByteArray(1 shl 20)
                generateSequence { input.read(buffer).takeIf { it >= 0 } }.forEach { hash.update(buffer, 0, it) }
            }
            hash.digest().joinToString("") { "%02x".format(it) }
        }
        folder.relativize(file).joinToString("/") to content
    }

    /** Every content that still exists somewhere, backups included. */
    fun allContents(sides: List<FileContents> = Side.entries.map { files(it) }): Set<String> =
        (sides.flatMap { files -> files.filterKeys(::isComplete).values } + backups()).toSet()

    fun isComplete(path: String) = !path.endsWith(".syncline-part")

    // Running

    /** Runs the task without checks, for runs that are cut off. */
    fun syncUnchecked(task: SyncTask, options: SyncOptions = SyncOptions()): SyncOutcome {
        progress = mutableListOf()
        val outcome = runBlocking { engine.sync(task, options) { progress += it } }
        val shares = progress.mapNotNull { it.share }
        assertEquals(shares.sorted(), shares) { "the progress went back\n" + log() }
        return outcome
    }

    /** What the last run said about its progress. */
    var progress = mutableListOf<SyncProgress>()
        private set

    fun preview(task: SyncTask, options: SyncOptions = SyncOptions()): SyncOutcome {
        val before = Side.entries.associateWith { files(it) }
        return runBlocking { engine.preview(task, options) }.also {
            for (side in Side.entries) assertEquals(before[side], files(side)) { "a preview changed files\n" + log() }
        }
    }

    fun sync(task: SyncTask, options: SyncOptions = SyncOptions()): SyncOutcome {
        // Leftovers of an interrupted run may disappear without a word.
        val before = Side.entries.associateWith { side -> files(side).filterKeys(::isComplete) }
        val outcome = syncUnchecked(task, options)
        val after = Side.entries.associateWith { files(it) }
        if (outcome is SyncOutcome.Blocked) assertEquals(before, after) { "a refused run changed files\n" + log() }
        if (outcome is SyncOutcome.Done) {
            val report = outcome.report
            // On its own side the version of a conflict is only renamed, which the report calls a conflict.
            fun Set<Change>.withoutConflicts() = filterTo(mutableSetOf()) { change ->
                report.conflicts.none { change.path == it || change.path.startsWith("$it.conflict") || conflictName(it).matches(change.path) }
            }
            val real = Side.entries.flatMapTo(mutableSetOf()) { changes(it, before.getValue(it), after.getValue(it)) }
                .mapTo(mutableSetOf()) { it.copy(path = it.path.normalized()) }.withoutConflicts()
            // An update may also mean that only the time was corrected.
            val claimed = report.changes.mapTo(mutableSetOf()) { it.copy(path = it.path.normalized()) }.withoutConflicts()
            assertEquals(emptySet<Change>(), real - claimed) { "changes missing in the report\n" + log() }
            val invented = (claimed - real).filterNot { it.kind == Kind.Updated && it.path in after.getValue(it.side).keys.map { path -> path.normalized() } }
            assertEquals(emptyList<Change>(), invented) { "changes that did not happen\n" + log() }
        }
        return outcome
    }

    /** rclone puts the ending last: `a.conflict1.txt`. */
    private fun conflictName(path: String): Regex {
        val dot = path.lastIndexOf('.').takeIf { it > path.lastIndexOf('/') } ?: path.length
        return Regex(Regex.escape(path.take(dot)) + """\.conflict\d+""" + Regex.escape(path.drop(dot)))
    }

    /** Runs the task, which has to succeed, and returns what it did. */
    fun syncDone(mode: SyncMode, filters: List<Filter> = emptyList(), options: SyncOptions = SyncOptions()): SyncReport {
        val outcome = sync(task(mode, filters), options)
        assertTrue(outcome is SyncOutcome.Done) { "$outcome\n" + log() }
        return outcome.report
    }

    fun assertSame(): FileContents {
        val files = files(Side.Local)
        assertEquals(files, files(Side.Remote)) { log() }
        return files
    }

    /** Ends rclone the hard way in the middle of a transfer, as Android does. */
    fun killTransfer() {
        awaitTransfer()
        Thread.sleep(1000)
        val process = rcloneProcesses().single()
        process.destroyForcibly()
        process.onExit().get(10, TimeUnit.SECONDS)
    }

    /** Ends rclone the hard way, whatever it is doing. Does nothing if it is not running. */
    fun kill() = rcloneProcesses().forEach { it.destroyForcibly() }

    /** Pretends that enough time has passed for the lock of a killed process to expire. */
    fun expireLocks() {
        if (!stateDir.exists()) return
        for (lock in stateDir.walk().filter { it.pathString.endsWith(".lck") }) {
            lock.writeText(lock.readText().replace(Regex(""""TimeExpires":"[^"]*""""), """"TimeExpires":"2020-01-01T00:00:00Z""""))
        }
    }

    val logSize: Int get() = synchronized(logs) { logs.size }

    /** Waits until rclone says [text], in a line after the first [after] ones. */
    fun awaitLog(text: String, after: Int) {
        val end = System.nanoTime() + 60_000_000_000
        while (synchronized(logs) { logs.drop(after).none { text in it } }) {
            check(System.nanoTime() < end) { "rclone never said '$text'\n" + log() }
            Thread.sleep(5)
        }
    }

    /** Waits until a real run is busy with a large file. */
    fun awaitTransfer() {
        val end = System.nanoTime() + 60_000_000_000
        while (!transferring) {
            check(System.nanoTime() < end) { "no transfer started\n" + log() }
            Thread.sleep(20)
        }
    }

    @Volatile
    private var transferring = false

    private fun rcloneProcesses() = ProcessHandle.current().children().toList().filter { process ->
        process.info().arguments().orElse(emptyArray()).any { it.startsWith(local.pathString) }
    }

    override fun close() {
        rclone("purge", remoteRoot.address)
        dir.deleteRecursively()
        localDir.deleteRecursively()
    }

    companion object {
        /** What our build of rclone does on Android by itself, which SharedStorageTest proves. */
        val likeAndroid = mapOf(
            "RCLONE_LOCAL_CASE_INSENSITIVE" to "true",
            "RCLONE_LOCAL_ENCODING" to "Slash,LtGt,DoubleQuote,Colon,Question,Asterisk,Pipe,BackSlash,Ctl,Del,Dot",
        )

        private fun env(name: String) = Path(checkNotNull(System.getenv(name)) { "$name is not set, see servers/start.sh" })
        private val program = env("SYNCLINE_RCLONE")
        private val config = env("SYNCLINE_RCLONE_CONF")

        /** Nextcloud stores accents in another way than Macs. It is the same name nevertheless. */
        private fun String.normalized() = Normalizer.normalize(this, Normalizer.Form.NFC)

        fun changes(side: Side, before: FileContents, after: FileContents): Set<Change> =
            (before.keys + after.keys).mapNotNullTo(mutableSetOf()) { path ->
                when {
                    path !in before -> Change(side, path, Kind.Created)
                    path !in after -> Change(side, path, Kind.Deleted)
                    before[path] != after[path] -> Change(side, path, Kind.Updated)
                    else -> null
                }
            }
    }
}
