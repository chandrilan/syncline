package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.SelfTest.Verdict
import io.github.chandrilan.syncline.engine.rclone.RcloneClient
import io.github.chandrilan.syncline.engine.rclone.RcloneCommand
import io.github.chandrilan.syncline.engine.rclone.RcloneExit
import io.github.chandrilan.syncline.engine.rclone.RcloneMessage
import io.github.chandrilan.syncline.engine.rclone.RcloneProcess
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeText

/** With a real rclone. Most of it uses a folder as storage and needs no server. */
class SelfTestTest {
    @TempDir
    lateinit var dir: Path
    private val volume get() = dir.resolve("phone").createDirectories()
    private val cloud get() = dir.resolve("cloud").createDirectories()

    private fun client(): RcloneClient {
        val config = dir.resolve("rclone.conf").apply { writeText("[cloud]\ntype = alias\nremote = $cloud\n") }
        // Slow enough to be stopped in the middle.
        return RcloneProcess(Paths.get(System.getenv("SYNCLINE_RCLONE")), config, dir, mapOf("RCLONE_BWLIMIT" to "8M"))
    }

    private fun run(client: RcloneClient, storage: String = "cloud", key: String = "0123abcd") = runBlocking {
        SelfTest(client, Scratch(volume, RemoteFolder(storage, ""), key), dir.resolve("state")).run()
    }

    @ParameterizedTest
    @ValueSource(strings = ["nextcloud", "sftp", "smb", "s3"])
    fun `passes with real servers`(storage: String) {
        val config = Paths.get(System.getenv("SYNCLINE_RCLONE_CONF"))
        val client = RcloneProcess(Paths.get(System.getenv("SYNCLINE_RCLONE")), config, dir, mapOf("RCLONE_BWLIMIT" to "8M"))
        val results = run(client, storage, Scratch.newKey())
        assertEquals(SelfTest.Check.entries.associateWith { Verdict.Passed }, results.associate { it.check to it.verdict }) { "$results" }
    }

    private fun files() = listOf(volume, cloud).flatMap { side -> side.toFile().walk().filter { it.isFile }.map { it.name } }

    @Test
    fun `passes and leaves only the user's files behind`() {
        volume.resolve("mine").writeText("x")
        cloud.resolve(".syncline-backup/1").createDirectories().resolve("old version").writeText("x")
        val results = run(client())
        assertEquals(SelfTest.Check.entries.associateWith { Verdict.Passed }, results.associate { it.check to it.verdict }) { "$results" }
        assertEquals(listOf("mine", "old version"), files())
        assertTrue(!dir.resolve("state").exists())
    }

    /** A test that cannot fail proves nothing. Each of these rclones has one fault. */
    @Test
    fun `finds faults`() {
        fun broken(change: (List<String>) -> List<String>): Set<SelfTest.Check> {
            val real = client()
            val faulty = object : RcloneClient {
                override suspend fun run(command: RcloneCommand, onMessage: (RcloneMessage) -> Unit): RcloneExit =
                    real.run(RcloneCommand(change(command.arguments)), onMessage)
            }
            return run(faulty).filter { it.verdict == Verdict.Failed }.map { it.check }.toSet()
        }
        val sizeOnly = broken { if (it.first() == "copy" && "--combined" in it) it + "--size-only" else it }
        assertEquals(setOf(SelfTest.Check.ChangeTimes), sizeOnly)
        val reckless = broken { if (it.first() == "bisync") it + "--force" else it }
        assertTrue(SelfTest.Check.Deletions in reckless) { "$reckless" }
        val forgetful = broken { if (it.first() == "bisync") it + listOf("--conflict-resolve", "newer", "--conflict-loser", "delete") else it }
        assertTrue(SelfTest.Check.Conflict in forgetful) { "$forgetful" }
    }

    @Test
    fun `without the storage nothing else is tried`() {
        val config = dir.resolve("other.conf").apply { writeText("[cloud]\ntype = webdav\nurl = http://127.0.0.1:9/\n") }
        val results = run(RcloneProcess(Paths.get(System.getenv("SYNCLINE_RCLONE")), config, dir))
        assertEquals(Verdict.Failed, results.first().verdict)
        assertTrue(results.drop(1).all { it.verdict == Verdict.Skipped })
    }
}
