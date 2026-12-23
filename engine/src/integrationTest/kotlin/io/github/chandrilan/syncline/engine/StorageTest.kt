package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.rclone.PinnedServers
import io.github.chandrilan.syncline.engine.rclone.RcloneProcess
import io.github.chandrilan.syncline.engine.storage.ConfigCipher
import io.github.chandrilan.syncline.engine.storage.Obscure
import io.github.chandrilan.syncline.engine.storage.Provider
import io.github.chandrilan.syncline.engine.storage.RcloneConfig
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.engine.storage.Storages.Answer
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.net.ServerSocket
import java.net.Socket
import java.nio.file.Path
import java.nio.file.Paths
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteIfExists
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** Setting up a storage with a real rclone. Starts its own server. */
class StorageTest {
    @TempDir
    lateinit var dir: Path

    private fun storages(password: String): Storages {
        val folder = dir.resolve("files").createDirectories()
        val config = RcloneConfig(listOf(Storage("cloud", mapOf("type" to "alias", "remote" to "$folder")).titled("Meine Cloud")))
        val file = dir.resolve("rclone.conf").apply { writeText(ConfigCipher.encrypt(config.format(), "geheim")) }
        val program = Paths.get(System.getenv("SYNCLINE_RCLONE"))
        return Storages(RcloneProcess(program, file, dir, mapOf("RCLONE_CONFIG_PASS" to password)))
    }

    @Test
    fun `rclone reads the config that the app encrypted`(): Unit = runBlocking {
        val storages = storages("geheim")
        dir.resolve("files/b").createDirectories()
        dir.resolve("files/A ö").createDirectories()
        assertEquals(Answer.Ok(listOf("A ö", "b")), storages.folders(RemoteFolder("cloud", "")))
        assertEquals(Answer.Ok(Unit), storages.create(RemoteFolder("cloud", "new/deep")))
        assertTrue(dir.resolve("files/new/deep").exists())
        assertTrue((storages.space("cloud") as Answer.Ok).value.free!! > 0)
        assertInstanceOf(Answer.Failed::class.java, storages.folders(RemoteFolder("cloud", "nothing here")))
    }

    @Test
    fun `without the right password rclone gets nowhere and does not wait for one`(): Unit = runBlocking {
        assertInstanceOf(Answer.Failed::class.java, storages("falsch").folders(RemoteFolder("cloud", "")))
    }

    /** An SFTP server with a key of its own each time. */
    private fun <T> withServer(port: Int, block: () -> T): T {
        val key = dir.resolve("key-${System.nanoTime()}")
        // rclone makes a new key if there is none in its cache.
        val server = ProcessBuilder(System.getenv("SYNCLINE_RCLONE"), "serve", "sftp", dir.resolve("files").createDirectories().toString(), "--addr", "127.0.0.1:$port", "--user", "me", "--pass", "x", "--cache-dir", "$key")
            .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        try {
            repeat(100) { if (runCatching { Socket("127.0.0.1", port).close() }.isFailure) Thread.sleep(100) }
            return block()
        } finally {
            server.destroyForcibly().waitFor()
        }
    }

    @Test
    fun `a password for SFTP only goes to the server of the first contact`() {
        val port = ServerSocket(0).use { it.localPort }
        val file = dir.resolve("sftp.conf")
        fun config() = RcloneConfig.parse(ConfigCipher.decrypt(file.readText(), "geheim"))
        val login = Storage("nas", mapOf("type" to "sftp", "host" to "127.0.0.1", "port" to "$port", "user" to "me", "pass" to Obscure.obscure("x")))
        file.writeText(ConfigCipher.encrypt(RcloneConfig(listOf(login)).format(), "geheim"))
        val program = Paths.get(System.getenv("SYNCLINE_RCLONE"))
        val storages = Storages(PinnedServers(RcloneProcess(program, file, dir, mapOf("RCLONE_CONFIG_PASS" to "geheim")), ::config) {})
        fun ask() = runBlocking { storages.folders(RemoteFolder("nas", "")) }

        withServer(port) {
            assertInstanceOf(Answer.Ok::class.java, ask())
            // rclone wrote it into the encrypted file.
            assertTrue(" AAAA" in config()["nas"]!!.options.getValue(PinnedServers.KEYS))
            assertInstanceOf(Answer.Ok::class.java, ask())
        }
        withServer(port) { assertEquals(Answer.Failed(Problem.ServerChanged), ask()) }
    }

    @Test
    fun `an imported file cannot start a program`() = runBlocking {
        val proof = dir.resolve("proof")
        val script = dir.resolve("evil.sh").apply { writeText("#!/bin/sh\ntouch '$proof'\necho x\n"); toFile().setExecutable(true) }
        val imported = RcloneConfig.parse("[a]\ntype = webdav\nurl = http://127.0.0.1:9\nbearer_token_command = $script\n[b]\ntype = sftp\nhost = 127.0.0.1\nport = 9\nssh = $script\n")
        fun storages(config: RcloneConfig): Storages {
            val file = dir.resolve("imported.conf").apply { writeText(config.format()) }
            return Storages(RcloneProcess(Paths.get(System.getenv("SYNCLINE_RCLONE")), file, dir))
        }
        // Proves that the test would notice it.
        for (name in listOf("a", "b")) {
            storages(imported).folders(RemoteFolder(name, ""))
            assertTrue(proof.deleteIfExists(), name)
        }
        val accepted = Provider.accept(imported, storages(imported).providers())
        for (name in listOf("a", "b")) storages(accepted).folders(RemoteFolder(name, ""))
        assertFalse(proof.exists())
    }

    @Test
    fun `the forms cover the storages that are promised`() = runBlocking {
        val providers = storages("geheim").providers().associateBy { it.type }
        for (type in listOf("webdav", "sftp", "smb", "s3", "ftp", "b2")) assertTrue(providers.getValue(type).usesCredentials) { type }
        for (type in listOf("drive", "onedrive", "dropbox", "pcloud", "local", "crypt")) assertTrue(!providers.getValue(type).usesCredentials) { type }
        val sftp = providers.getValue("sftp").optionsFor(emptyMap()).filter { !it.advanced }.map { it.name }
        assertTrue(sftp.containsAll(listOf("host", "user", "port", "pass", "key_pem"))) { "$sftp" }
        val s3 = providers.getValue("s3")
        assertTrue(s3.options.first { it.name == "provider" }.examples!!.any { it.value == "Minio" })
        assertTrue(s3.optionsFor(mapOf("provider" to "Minio")).any { it.name == "endpoint" })
    }
}
