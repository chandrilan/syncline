package io.github.chandrilan.syncline.engine.rclone

import io.github.chandrilan.syncline.engine.storage.RcloneConfig
import io.github.chandrilan.syncline.engine.storage.Storage
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** That rclone then really refuses another server is checked in StorageTest. */
class PinnedServersTest {
    @Test
    fun `the key is only noted at the first contact`() = runTest {
        var config = RcloneConfig(listOf(Storage("nas", mapOf("type" to "sftp")), Storage("cloud", mapOf("type" to "webdav"))))
        val rclone = FakeRclone(*Array(3) { FakeRclone.Answer() })
        val noted = mutableListOf<String>()
        val client = PinnedServers(rclone, { config }) { noted += it }

        client.run(RcloneCommand(listOf("lsjson", "cloud:")))
        client.run(RcloneCommand(listOf("lsjson", "nas:x")))
        assertEquals(listOf("nas"), noted)
        config = config.with(Storage("nas", mapOf("type" to "sftp", PinnedServers.KEYS to "ssh-ed25519 AAAA")))
        client.run(RcloneCommand(listOf("lsjson", "nas:x")))
        assertEquals(listOf("nas"), noted)
        assertEquals(listOf(false, true, false), rclone.commands.map { "--sftp-pin-host-key" in it.arguments })
    }
}
