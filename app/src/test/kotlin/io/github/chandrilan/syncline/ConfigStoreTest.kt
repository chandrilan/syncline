package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.engine.storage.ConfigCipher
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.storage.ConfigStore
import io.github.chandrilan.syncline.storage.Vault
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.security.GeneralSecurityException
import javax.crypto.KeyGenerator

class ConfigStoreTest {
    @TempDir
    lateinit var folder: File
    private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    private fun vault() = Vault(File(folder, "key")) { key }
    private fun store() = ConfigStore(File(folder, "rclone.conf")) { vault().password }

    @Test
    fun `survives a restart and never lies there in plain text`() {
        store().update { it.with(Storage("cloud", mapOf("type" to "webdav", "pass" to "verysecret"))) }
        assertEquals("webdav", store().config.value["cloud"]!!.type)
        assertFalse("verysecret" in File(folder, "rclone.conf").readText())
        assertFalse(vault().password in File(folder, "key").readBytes().decodeToString())
    }

    @Test
    fun `takes over the plain file of version 0-1 and encrypts it at once`() {
        File(folder, "rclone.conf").writeText("[nas]\ntype = smb\n")
        assertEquals("smb", store().config.value["nas"]!!.type)
        assertFalse("smb" in File(folder, "rclone.conf").readText())
        assertEquals("smb", store().config.value["nas"]!!.type)
    }

    @Test
    fun `puts a file aside that version 0-1 encrypted with a password of the user`() {
        val old = ConfigCipher.encrypt("[nas]\ntype = smb\n", "chosen by the user")
        File(folder, "rclone.conf").writeText(old)
        assertEquals(emptyList<Storage>(), store().config.value.storages)
        assertEquals(old, File(folder, "rclone.conf.old").readText())
        store().update { it.with(Storage("cloud", mapOf("type" to "webdav"))) }
        assertEquals("webdav", store().config.value["cloud"]!!.type)
    }

    @Test
    fun `without the key of this phone nothing opens`() {
        store().update { it.with(Storage("cloud", mapOf("type" to "webdav"))) }
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertThrows(GeneralSecurityException::class.java) { ConfigStore(File(folder, "rclone.conf")) { Vault(File(folder, "key")) { other }.password }.config }
    }
}
