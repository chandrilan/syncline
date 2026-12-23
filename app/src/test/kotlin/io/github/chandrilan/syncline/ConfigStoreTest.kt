package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.engine.storage.ConfigCipher
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.storage.ConfigStore
import io.github.chandrilan.syncline.storage.Vault
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.security.ProviderException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

class ConfigStoreTest {
    @TempDir
    lateinit var folder: File
    private val key = newKey()
    private val other = newKey()
    private fun newKey() = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun vault() = Vault(File(folder, "key")) { key }
    private fun store() = ConfigStore(File(folder, "rclone.conf"), vault())

    @Test
    fun `survives a restart and never lies there in plain text`() {
        store().update { it.with(Storage("cloud", mapOf("type" to "webdav", "pass" to "verysecret"))) }
        assertEquals("webdav", store().config.value["cloud"]!!.type)
        assertFalse("verysecret" in File(folder, "rclone.conf").readText())
        assertFalse(vault().password in File(folder, "key").readBytes().decodeToString())
    }

    @Test
    fun `takes over the plain file of version 0-1 and encrypts it at once`() {
        File(folder, "rclone.conf").writeText("[nas]\ntype = smb\npass = verysecret\n")
        assertEquals("smb", store().config.value["nas"]!!.type)
        assertFalse("verysecret" in File(folder, "rclone.conf").readText())
        assertEquals("verysecret", store().config.value["nas"]!!.options["pass"])
    }

    @Test
    fun `puts a file aside that version 0-1 encrypted with a password of the user`() {
        val old = ConfigCipher.encrypt("[nas]\ntype = smb\n", "chosen by the user")
        File(folder, "rclone.conf").writeText(old)
        assertEquals(emptyList<Storage>(), store().config.value.storages)
        assertEquals(old, File(folder, "rclone.conf.lost").readText())
        store().update { it.with(Storage("cloud", mapOf("type" to "webdav"))) }
        assertEquals("webdav", store().config.value["cloud"]!!.type)
    }

    @Test
    fun `without the key of this phone the storages stay but ask for a new login`() {
        val login = mapOf("type" to "webdav", "vendor" to "nextcloud", "url" to "https://c.example", "user" to "me", "pass" to "verysecret")
        store().update { it.with(Storage("cloud", login).titled("My cloud")) }
        assertFalse(listOf("c.example", "verysecret").any { it in File(folder, "rclone.conf.names").readText() })
        val encrypted = File(folder, "rclone.conf").readText()

        // Another key, no key, and a keystore that only fails.
        val broken = listOf<(Boolean) -> SecretKey?>({ other }, { create -> other.takeIf { create } }, { create -> if (create) other else throw ProviderException() })
        for (key in broken) {
            File(folder, "rclone.conf").writeText(encrypted)
            val config = ConfigStore(File(folder, "rclone.conf"), Vault(File(folder, "key"), key)).config.value
            assertEquals("My cloud", config["cloud"]!!.title)
            assertTrue(config["cloud"]!!.needsLogin)
            assertEquals(setOf("type", "vendor", Storage.TITLE, Storage.FORGOTTEN), config["cloud"]!!.options.keys)
            // Nothing is destroyed, and the next start works.
            assertEquals(encrypted, File(folder, "rclone.conf.lost").readText())
            assertEquals(config, ConfigStore(File(folder, "rclone.conf"), Vault(File(folder, "key")) { other }).config.value)
            File(folder, "key.lost").renameTo(File(folder, "key"))
        }
    }

    @Test
    fun `a keystore that is late does not cost the logins`() {
        store().update { it.with(Storage("cloud", mapOf("type" to "webdav"))) }
        var asked = 0
        val late = Vault(File(folder, "key")) { if (++asked < 3) throw ProviderException() else key }
        assertFalse(ConfigStore(File(folder, "rclone.conf"), late).config.value["cloud"]!!.needsLogin)
    }
}
