package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.Change.Kind.Created
import io.github.chandrilan.syncline.engine.Change.Kind.Deleted
import io.github.chandrilan.syncline.engine.Change.Kind.Updated
import io.github.chandrilan.syncline.engine.Side.Local
import io.github.chandrilan.syncline.engine.Side.Remote
import io.github.chandrilan.syncline.engine.rclone.RcloneMessage
import io.github.chandrilan.syncline.engine.rclone.RcloneMessage.Level
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

/** The messages are those of rclone 1.76.1 against Nextcloud 35. */
class RunReaderTest {
    private val twoWay = SyncTask(Path("/docs"), RemoteFolder("nc", "b1"), SyncMode.TwoWay(Path("/old"), RemoteFolder("nc", "old")))
    private val upload = SyncTask(Path("/docs"), RemoteFolder("nc", "b1"), SyncMode.Upload(delete = true))

    private fun RunReader.text(text: String, level: Level = Level.Notice) = read(RcloneMessage(level, text))
    private fun RunReader.done(text: String, file: String, type: String) = read(RcloneMessage(Level.Info, text, file, type))
    private fun RunReader.skipped(action: String, file: String, type: String) = read(RcloneMessage(Level.Notice, "Skipped $action", file, type, action))

    private val expected = SyncReport(
        setOf(
            Change(Remote, "f2", Updated), Change(Remote, "f3", Deleted), Change(Remote, "f4.conflict1", Created),
            Change(Local, "f4.conflict2", Created), Change(Remote, "new - L", Created), Change(Local, "f5", Updated),
            Change(Local, "f6", Deleted), Change(Local, "new R ä", Created), Change(Remote, "f7", Created),
        ),
        conflicts = setOf("f4"),
    )

    @Test
    fun `reads the plan of a two-way dry run`() {
        val reader = RunReader(twoWay, dryRun = true)
        """
        - Path1             File changed: size (larger), time (newer)   - f2
        - Path1             File was deleted                            - f3
        - Path1             File changed: size (smaller), time (newer)  - f4
        - Path1             File changed: time (newer)                  - f7
        - Path1             File is new                                 - new - L
        - Path1             File is new                                 - same
        - Path2             File changed: size (smaller), time (newer)  - f4
        - Path2             File changed: size (larger), time (newer)   - f5
        - Path2             File was deleted                            - f6
        - Path2             File was deleted                            - f7
        - Path2             File is new                                 - new R ä
        - Path2             File is new                                 - same
        - Path1             Queue copy to Path2                         - nc:b1/f2
        - Path2             Queue delete                                - nc:b1/f3
        - WARNING           New or changed in both paths                - f4
        - Path1             Queue copy to Path2                         - nc:b1/f4.conflict1
        - Path2             Queue copy to Path1                         - /docs/f4.conflict2
        - Path1             Queue copy to Path2                         - nc:b1/f7
        - Path1             Queue copy to Path2                         - nc:b1/new - L
        - WARNING           New or changed in both paths                - same
        Files are equal! Skipping: same
        - Path2             Queue copy to Path1                         - /docs/f5
        - Path1             Queue delete                                - /docs/f6
        - Path2             Queue copy to Path1                         - /docs/new R ä
        """.trimIndent().lines().forEach { reader.text(it) }
        reader.skipped("copy", "f2", "*local.Object")
        assertEquals(expected, reader.report())
    }

    @Test
    fun `reads what a two-way run did`() {
        val reader = RunReader(twoWay, dryRun = false)
        reader.text("- WARNING           New or changed in both paths                - f4")
        reader.done("Moved (server-side) to: f4.conflict1", "f4", "*local.Object")
        reader.done("Moved (server-side) to: f4.conflict2", "f4", "*webdav.Object")
        reader.done("Moved (server-side)", "f5", "*local.Object")
        reader.done("Copied (new)", "f4.conflict2", "*webdav.Object")
        reader.done("Copied (new)", "new R ä", "*webdav.Object")
        reader.done("Copied (new)", "f5", "*webdav.Object")
        reader.done("Moved (server-side)", "f6", "*local.Object")
        reader.done("Moved into backup dir", "f6", "*local.Object")
        reader.done("Copied (new)", "f4.conflict1", "*local.Object")
        reader.done("Copied (new)", "f7", "*local.Object")
        reader.done("Multi-thread Copied (new)", "new - L", "*local.Object")
        reader.done("Moved (server-side)", "f2", "*webdav.Object")
        reader.done("Copied (new)", "f2", "*local.Object")
        reader.done("Moved into backup dir", "f3", "*webdav.Object")
        assertEquals(expected, reader.report())
    }

    @Test
    fun `names the files that did not make it`() {
        fun RunReader.failed(text: String, file: String) = read(RcloneMessage(Level.Error, "Failed to copy: $text", file, "*webdav.Object"))
        val long = RunReader(twoWay, dryRun = false)
        long.failed("open /docs/xxx: file name too long", "xxx")
        long.read(RcloneMessage(Level.Notice, "Duplicate object found in destination - ignoring", "photo.jpg", "*webdav.Object"))
        assertEquals(Problem.NameTooLong, long.problem())
        assertEquals(SyncReport(failed = mapOf("xxx" to Local), leftOut = mapOf("photo.jpg" to Remote)), long.report())

        // Two folders of the phone that the cloud would give one name.
        val twice = RunReader(twoWay, dryRun = false)
        twice.read(RcloneMessage(Level.Notice, "Duplicate directory found in source - ignoring", "a \"b\"", "*fs.Dir"))
        assertEquals(mapOf("a \"b\"" to Local), twice.report().leftOut)

        val folder = RunReader(upload, dryRun = false)
        folder.failed("mkdir /docs/t: not a directory", "t/inner")
        assertEquals(Problem.FileAndFolder, folder.problem())
        assertEquals(mapOf("t/inner" to Remote), folder.report().failed)

        val large = RunReader(twoWay, dryRun = false)
        large.failed("write /storage/1234-ABCD/film.abc.syncline-part: file too large", "film")
        assertEquals(Problem.FileTooLarge, large.problem())
        assertEquals(mapOf("film" to Local), large.report().failed)

        // Not the fault of the file.
        val offline = RunReader(twoWay, dryRun = false)
        offline.failed("dial tcp 127.0.0.1:9: connect: connection refused", "a")
        assertEquals(SyncReport(), offline.report())
    }

    @Test
    fun `a new case is a new name`() {
        val reader = RunReader(twoWay, dryRun = false)
        reader.done("Fixed case by renaming to: Trip", "trip", "*fs.Dir")
        reader.done("Moved (server-side) to: A.jpg", "a.jpg", "*local.Object")
        reader.done("Fixed case by renaming to: A.jpg", "a.jpg", "*local.Object")
        reader.done("Copied (replaced existing)", "A.jpg", "*webdav.Object")
        val expected = setOf(Change(Side.Local, "a.jpg", Change.Kind.Deleted), Change(Side.Local, "A.jpg", Change.Kind.Created))
        assertEquals(SyncReport(expected), reader.report())
    }

    @Test
    fun `understands storages that copy and delete instead of moving`() {
        val reader = RunReader(twoWay, dryRun = false)
        // S3: the old version goes to the backup folder, then the new one arrives.
        reader.done("Copied (server-side copy)", "a", "*s3.Object")
        reader.done("Deleted", "a", "*s3.Object")
        reader.done("Copied (new)", "a", "*local.Object")
        // A local backup folder on another storage card.
        reader.done("Copied (new)", "b", "*local.Object")
        reader.done("Deleted", "b", "*local.Object")
        reader.done("Copied (new)", "b", "*s3.Object")
        assertEquals(setOf(Change(Remote, "a", Updated), Change(Local, "b", Updated)), reader.report().changes)
    }

    @Test
    fun `reads the plan of a first two-way run`() {
        val reader = RunReader(twoWay, dryRun = true, firstRun = true)
        reader.skipped("move", "f1", "*local.Object")
        reader.skipped("copy", "f1", "*webdav.Object")
        reader.skipped("copy", "f2", "*local.Object")
        assertEquals(setOf(Change(Local, "f1", Updated), Change(Remote, "f2", Created)), reader.report().changes)
    }

    @Test
    fun `reads plan and result of an upload`() {
        val changes = setOf(Change(Remote, "n", Created), Change(Remote, "f1", Updated), Change(Remote, "f2", Deleted), Change(Remote, "f5", Updated))
        val plan = RunReader(upload, dryRun = true)
        plan.skipped("copy", "n", "*local.Object")
        plan.skipped("update modification time", "f5", "*local.Object")
        plan.skipped("delete", "f2", "*webdav.Object")
        assertEquals(changes, plan.report(listOf("- f2", "+ n", "* f1", "= f3", "= f5")).changes)

        // Without permission to delete, "-" only means that the file exists on the target alone.
        val copy = RunReader(upload.copy(mode = SyncMode.Upload(delete = false)), dryRun = true)
        assertEquals(setOf(Change(Remote, "n", Created)), copy.report(listOf("- f2", "+ n")).changes)

        val run = RunReader(upload, dryRun = false)
        run.done("Copied (new)", "n", "*local.Object")
        run.done("Copied (replaced existing)", "f1", "*local.Object")
        run.done("Updated modification time in destination", "f5", "*local.Object")
        run.done("Deleted", "f2", "*webdav.Object")
        assertEquals(changes, run.report(listOf("- f2")).changes)
    }

    @Test
    fun `reads names that bisync quotes`() {
        val reader = RunReader(twoWay, dryRun = true)
        reader.text("""- Path1             File is new                                 - "say \"hi\" \\ \t\u202e"""" )
        reader.text("""- Path1             Queue copy to Path2                         - "nc:b1/say \"hi\" \\ \t\u202e"""")
        assertEquals(setOf(Change(Remote, "say \"hi\" \\ \t\u202e", Created)), reader.report().changes)
    }

    private fun refusal(vararg texts: String) = RunReader(twoWay, dryRun = false).apply { texts.forEach { text(it, Level.Error) } }.refusal(50)

    @Test
    fun `understands why bisync refuses to run`() {
        val abort = "Bisync aborted. Error is retryable without --resync due to --resilient mode."
        // Four files are gone locally, so they would be deleted on the server.
        assertEquals(BlockReason.TooManyDeletes(Remote, 4, 6, 50), refusal("too many deletes (>50%, 4 of 6) on Path1 \"/docs/\". Run with --force if desired."))
        assertEquals(BlockReason.EverythingChanged(Local), refusal("Safety abort: all files were changed on Path1 \"/x/p1/\". Run with --force if desired."))
        assertEquals(BlockReason.FolderEmpty(Remote), refusal("Empty current Path2 listing. Cannot sync to an empty directory: /x.path2.lst-new", abort))
        assertEquals(BlockReason.Locked, refusal("Failed to bisync: prior lock file found: /x.lck \nTip: this indicates that another bisync run"))
        assertEquals(BlockReason.FoldersOverlap, refusal("Overlapping paths detected. Cannot bisync between paths that overlap, unless excluded by filters."))
        assertNull(refusal("Failed to copy: connection reset by peer"))
    }

    private fun problem(vararg texts: String) = RunReader(upload, dryRun = false).apply { texts.forEach { text(it, Level.Error) } }.problem()

    @Test
    fun `understands why a run failed`() {
        assertEquals(Problem.LoginRejected, problem("Failed to create file system: read metadata failed: Username or password was incorrect: 401 Unauthorized"))
        assertEquals(Problem.Network, problem("Failed to create file system for \"nc:\": Propfind \"http://127.0.0.1:9/x\": dial tcp 127.0.0.1:9: connect: connection refused"))
        assertEquals(Problem.LocalStorageFull, problem("Failed to copy: write /docs/a: no space left on device"))
        assertEquals(Problem.Network, problem("Failed to copy: uploading chunk failed: Put \"http://x\": write tcp 1.2.3.4:5->1.2.3.4:6: use of closed network connection"))
        assertEquals(Problem.TooManyRequests, problem("read metadata failed: OCA\\DAV\\Connector\\Sabre\\Exception\\TooManyRequests: 429 Too Many Requests"))
        assertEquals(Problem.RemoteStorageFull, problem("Failed to copy: 507 Insufficient Storage"))
        assertEquals(Problem.ChangedMeanwhile, problem("Got fatal error on delete: --max-delete threshold reached", "failed to delete 1 files"))
        assertEquals(Problem.Other("something new"), problem("something new", "and more"))
    }

    @Test
    fun `a server with another key is no matter of the network`() {
        val end = "-- if the server key has changed legitimately, clear host_keys and re-run with --sftp-pin-host-key"
        for (text in listOf("host key mismatch for nas:22: server offered ssh-ed25519 key $end", "server offered ssh-rsa key but no key is pinned for this algorithm in host_keys $end")) {
            assertEquals(Problem.ServerChanged, problem("Failed to create file system: NewFs: couldn't connect SSH: dial tcp: ssh: handshake failed: sftp: $text"))
        }
    }

    @Test
    fun `knows the ways in which a connection ends`() {
        for (end in listOf(
            "http: server closed idle connection", "read tcp 1.2.3.4:5->1.2.3.4:6: read: software caused connection abort",
            "write tcp 1.2.3.4:5->1.2.3.4:6: write: connection timed out", "http2: client connection lost", "read: connection reset by peer",
        )) {
            assertEquals(Problem.Network, problem("read metadata failed: Propfind \"https://x/\": $end"), end)
        }
    }

    /** A rejected login stops every task on the storage, a folder without permission only its own. */
    @Test
    fun `a forbidden folder is not a wrong login`() {
        assertEquals(Problem.PermissionDenied, problem("Failed to copy: 403 Forbidden"))
        assertEquals(Problem.LoginRejected, problem("operation error S3: HeadBucket, 403 Forbidden, api error InvalidAccessKeyId"))
    }
}
