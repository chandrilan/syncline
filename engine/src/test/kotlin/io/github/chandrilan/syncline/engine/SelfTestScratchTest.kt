package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.rclone.FakeRclone
import io.github.chandrilan.syncline.engine.rclone.FakeRclone.Answer
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.writeText

/** The self-test deletes whole folders, so these must never be others than its own. */
class SelfTestScratchTest {
    @TempDir
    lateinit var dir: Path

    @Test
    fun `only the folders of the test are deleted`() = runTest {
        for ((storage, expected) in mapOf("" to "cloud:.syncline-backup/self-test-0123abcd", "share" to "cloud:share/.syncline-backup/self-test-0123abcd")) {
            val backups = dir.resolve(".syncline-backup")
            val mine = backups.resolve("1").createDirectories().resolve("old").apply { writeText("x") }
            val other = backups.resolve("self-test-ffffffff").createDirectories()
            val left = backups.resolve("self-test-0123abcd").createDirectories().apply { resolve("x").writeText("x") }
            val rclone = FakeRclone(Answer())

            SelfTest(rclone, Scratch(dir, RemoteFolder("cloud", storage), "0123abcd"), dir.resolve("state")).tidyUp()

            assertEquals(listOf("purge", expected), rclone.commands.single().arguments.take(2))
            assertFalse(left.exists())
            assertTrue(mine.exists() && other.exists())
        }
    }

    @Test
    fun `a key cannot lead elsewhere`() {
        for (key in listOf("", "..", "../../x", "0123abc", "0123ABCD", "0123abcd/..")) {
            assertThrows(IllegalArgumentException::class.java, { Scratch(dir, RemoteFolder("cloud", ""), key) }, key)
        }
        repeat(100) { Scratch(dir, RemoteFolder("cloud", ""), Scratch.newKey()) }
    }
}
