package io.github.chandrilan.syncline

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
    fun `takes over a plain file and encrypts it with the first change`() {
        File(folder, "rclone.conf").writeText("[nas]\ntype = smb\n")
        val store = store()
        store.update { it.with(it["nas"]!!.titled("NAS")) }
        assertFalse("smb" in File(folder, "rclone.conf").readText())
        assertEquals("NAS", store().config.value["nas"]!!.title)
    }

    @Test
    fun `without the key of this phone nothing opens`() {
        store().update { it.with(Storage("cloud", mapOf("type" to "webdav"))) }
        val other = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        assertThrows(GeneralSecurityException::class.java) { ConfigStore(File(folder, "rclone.conf")) { Vault(File(folder, "key")) { other }.password }.config }
    }
}
