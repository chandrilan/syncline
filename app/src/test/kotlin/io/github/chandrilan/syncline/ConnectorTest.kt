package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.engine.Problem
import io.github.chandrilan.syncline.engine.rclone.PinnedServers
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.state.StorageForm
import io.github.chandrilan.syncline.storage.ConfigStore
import io.github.chandrilan.syncline.storage.Connector
import io.github.chandrilan.syncline.storage.Vault
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import javax.crypto.spec.SecretKeySpec

class ConnectorTest {
    @TempDir
    lateinit var folder: File
    private val replaced = mutableListOf<Pair<String, Boolean>>()
    private var answer: Storages.Answer<List<String>> = Storages.Answer.Ok(emptyList())
    private val store by lazy { ConfigStore(File(folder, "rclone.conf"), Vault(File(folder, "key")) { SecretKeySpec(ByteArray(32), "AES") }) }
    private val connector by lazy { Connector(store, { answer }) { old, same -> replaced += old.name to same } }

    private fun login(password: String, user: String = "me") = Storage("cloud", mapOf("type" to "webdav", "url" to "https://c.example", "user" to user, "pass" to password))

    @Test
    fun `stores a login that works`() = runBlocking {
        assertNull(connector.connect(login("1"), StorageForm::isSameAccount))
        assertEquals(listOf(login("1")), store.config.value.storages)
        assertEquals(emptyList<Any>(), replaced)
    }

    @Test
    fun `a login that does not work leaves the old one alone`() = runBlocking {
        connector.connect(login("1"), StorageForm::isSameAccount)
        answer = Storages.Answer.Failed(Problem.LoginRejected)
        assertEquals(Problem.LoginRejected, connector.connect(login("2"), StorageForm::isSameAccount))
        assertEquals(listOf(login("1")), store.config.value.storages)
        assertEquals(emptyList<Any>(), replaced)
    }

    @Test
    fun `tells whether the new login leads to other files`() = runBlocking {
        for (new in listOf(login("1"), login("2"), login("3", user = "you"))) connector.connect(new, StorageForm::isSameAccount)
        assertEquals(listOf("cloud" to true, "cloud" to false), replaced)
    }

    @Test
    fun `the key of the server is noted with the login and only goes with the server`() = runBlocking {
        fun sftp(host: String, vararg more: Pair<String, String>) = Storage("nas", mapOf("type" to "sftp", "host" to host) + more)
        var offered = "ssh-ed25519 AAAA"
        // As rclone does it at the first contact.
        val connector = Connector(store, {
            if (PinnedServers.KEYS !in store.config.value[ConfigStore.TRIAL]!!.options) {
                store.update { config -> config.with(config[ConfigStore.TRIAL]!!.let { it.copy(options = it.options + (PinnedServers.KEYS to offered)) }) }
            }
            answer
        }) { _, _ -> }
        fun key() = store.config.value["nas"]!!.options[PinnedServers.KEYS]

        connector.connect(sftp("nas.local"), StorageForm::isSameAccount)
        assertEquals("ssh-ed25519 AAAA", key())
        assertEquals(1, store.config.value.storages.size)
        offered = "ssh-ed25519 BBBB"
        val known = PinnedServers.KEYS to key()!!
        connector.connect(sftp("nas.local", known, "user" to "me"), StorageForm::isSameAccount)
        assertEquals("ssh-ed25519 AAAA", key())
        connector.connect(sftp("other.local", known), StorageForm::isSameAccount)
        assertEquals("ssh-ed25519 BBBB", key())
    }

    @Test
    fun `a test that was cut off leaves nothing behind`() {
        store.update { it.with(login("1").copy(name = ConfigStore.TRIAL)) }
        assertEquals(0, ConfigStore(File(folder, "rclone.conf"), Vault(File(folder, "key")) { SecretKeySpec(ByteArray(32), "AES") }).config.value.storages.size)
    }
}
