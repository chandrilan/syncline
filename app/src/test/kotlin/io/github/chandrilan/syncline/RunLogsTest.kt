package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.engine.rclone.RcloneClient
import io.github.chandrilan.syncline.engine.rclone.RcloneCommand
import io.github.chandrilan.syncline.engine.rclone.RcloneExit
import io.github.chandrilan.syncline.engine.rclone.RcloneMessage
import io.github.chandrilan.syncline.rclone.RunLogs
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class RunLogsTest {
    @TempDir
    lateinit var folder: File

    private fun rclone(messages: Int) = object : RcloneClient {
        override suspend fun run(command: RcloneCommand, onMessage: (RcloneMessage) -> Unit): RcloneExit {
            repeat(messages) { onMessage(RcloneMessage(RcloneMessage.Level.Info, "Copied (new)", file = "file $it")) }
            return RcloneExit(0)
        }
    }

    @Test
    fun `writes command, messages and end of a run`() = runBlocking {
        val logs = RunLogs(folder)
        withContext(RunLogs.OfRun(7)) { logs.wrap(rclone(1)).run(RcloneCommand(listOf("copy", "/a b", "cloud:it's"))) }
        val lines = logs.read(7)!!.lines().filter { it.isNotEmpty() }.map { it.drop("00:00:00 ".length) }
        assertEquals(listOf("$ rclone copy '/a b' 'cloud:it'\\''s'", "INFO   file 0: Copied (new)", "Exit 0"), lines)
    }

    @Test
    fun `calls outside of a run leave no log`() = runBlocking {
        RunLogs(folder).wrap(rclone(1)).run(RcloneCommand(listOf("lsjson")))
        assertEquals(0, folder.list()!!.size)
    }

    @Test
    fun `a log does not grow without end and goes with its run`() = runBlocking {
        val logs = RunLogs(folder, limit = 1000)
        withContext(RunLogs.OfRun(1)) { logs.wrap(rclone(500)).run(RcloneCommand(listOf("copy"))) }
        withContext(RunLogs.OfRun(2)) { logs.wrap(rclone(1)).run(RcloneCommand(listOf("copy"))) }
        assertTrue(logs.file(1).length() < 1200)
        logs.keep(listOf(2))
        assertNull(logs.read(1))
        assertTrue(logs.read(2) != null)
    }
}
