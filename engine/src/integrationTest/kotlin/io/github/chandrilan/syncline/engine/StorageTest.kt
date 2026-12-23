package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.rclone.RcloneProcess
import io.github.chandrilan.syncline.engine.storage.ConfigCipher
import io.github.chandrilan.syncline.engine.storage.RcloneConfig
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.engine.storage.Storages.Answer
import java.nio.file.Path
import java.nio.file.Paths
import java.time.LocalDate
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

/** Setting up a storage with a real rclone. Needs no server. */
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
    fun `rclone reads the config that the app encrypted`() = runBlocking {
        val storages = storages("geheim")
        dir.resolve("files/b").createDirectories()
        dir.resolve("files/A ö").createDirectories()
        dir.resolve("files/c.txt").writeText("four")
        val entries = (storages.list(RemoteFolder("cloud", "")) as Answer.Ok).value
        assertEquals(listOf("A ö" to true, "b" to true, "c.txt" to false), entries.map { it.name to it.isFolder })
        assertEquals(4, entries.last().size)
        assertEquals(Answer.Ok(Unit), storages.create(RemoteFolder("cloud", "new/deep")))
        assertTrue(dir.resolve("files/new/deep").exists())
        assertTrue((storages.space("cloud") as Answer.Ok).value.free!! > 0)
        assertInstanceOf(Answer.Failed::class.java, storages.list(RemoteFolder("cloud", "nothing here")))
    }

    @Test
    fun `backups go after 90 days on both sides, and nothing else goes`() = runBlocking {
        val today = LocalDate.of(2026, 12, 23)
        val storages = storages("geheim")
        val names = listOf("2026-09-23_10-00-00", "2026-09-24_10-00-00", "conflict-2026-01-01_10-00-00-123", "2026-01-01", "mine")
        val (phone, cloud) = listOf(dir.resolve("phone"), dir.resolve("files/b"))
        for (side in listOf(phone, cloud)) for (name in names) side.resolve("$name/deep").createDirectories().resolve("file").writeText("x")
        val task = SyncTask(dir.resolve("local"), RemoteFolder("cloud", "data"), SyncMode.TwoWay(phone, RemoteFolder("cloud", "b")))
        Backups.tidy(task, storages, today)
        val left = setOf("2026-09-24_10-00-00", "2026-01-01", "mine")
        for (side in listOf(phone, cloud)) assertEquals(left, side.listDirectoryEntries().map { it.name }.toSet())
        assertTrue(cloud.resolve("mine/deep/file").exists())
    }

    @Test
    fun `without the right password rclone gets nowhere and does not wait for one`() = runBlocking {
        assertInstanceOf(Answer.Failed::class.java, storages("falsch").list(RemoteFolder("cloud", "")))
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
