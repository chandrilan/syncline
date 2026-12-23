package io.github.chandrilan.syncline.engine.rclone

import io.github.chandrilan.syncline.engine.Side
import io.github.chandrilan.syncline.engine.rclone.RcloneMessage.Level
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The lines are copied from rclone 1.76.1. */
class RcloneMessageTest {
    @Test
    fun `reads a copied file`() {
        val line = """{"time":"2026-12-22T00:15:44.686421204Z","level":"info","msg":"Copied (new)","size":7,"object":"Ä b/f4.txt","objectType":"*local.Object","source":"operations/copy.go:387"}"""
        assertEquals(RcloneMessage(Level.Info, "Copied (new)", "Ä b/f4.txt", "*local.Object"), RcloneMessage.parse(line))
    }

    @Test
    fun `reads what a dry run left out`() {
        // The level is "notice". The old app waited for "warning", so its preview stayed empty.
        val line = """{"level":"notice","msg":"Skipped delete as --dry-run is set (size 7)","skipped":"delete","size":7,"object":"f2.txt","objectType":"*webdav.Object"}"""
        val message = RcloneMessage.parse(line)
        assertEquals(Level.Notice, message.level)
        assertEquals("delete", message.skipped)
    }

    @Test
    fun `removes colors`() {
        val line = """{"level":"info","msg":"- \u001b[34mPath2\u001b[0m    \u001b[35mResync is copying files to\u001b[0m         - \u001b[36mPath1\u001b[0m"}"""
        assertEquals("- Path2    Resync is copying files to         - Path1", RcloneMessage.parse(line).text)
    }

    @Test
    fun `keeps spaces, as they may belong to a file name`() {
        assertEquals("- Path1    File is new    - end ", RcloneMessage.parse("""{"level":"info","msg":"- Path1    File is new    - end "}""").text)
    }

    @Test
    fun `reads the progress`() {
        val line = """{"level":"notice","msg":"\nTransferred: 28 B","stats":{"bytes":28,"checks":0,"eta":12,"errors":0,"fatalError":false,"totalBytes":35,"totalTransfers":5,"transfers":2,"transferring":[{"bytes":7,"eta":null,"name":"f1.txt","percentage":100,"size":7,"srcFs":"/data/x","dstFs":"cloud:Docs"}]}}"""
        val stats = RcloneMessage.parse(line).stats!!
        assertEquals(28, stats.bytes)
        assertEquals(35, stats.totalBytes)
        assertEquals(12.0, stats.eta)
        assertEquals(listOf(RcloneStats.Transfer("f1.txt", 7, 7, "cloud:Docs")), stats.transferring)
        assertEquals(Side.Remote, stats.transferring.single().to)
    }

    @Test
    fun `a line that is not JSON is an error, not a crash`() {
        val message = RcloneMessage.parse("panic: runtime error: index out of range")
        assertEquals(Level.Error, message.level)
        assertEquals("panic: runtime error: index out of range", message.text)
        assertNull(message.file)
        assertEquals(Level.Error, RcloneMessage.parse("""{"level":"critical","msg":"x"}""").level)
    }
}
