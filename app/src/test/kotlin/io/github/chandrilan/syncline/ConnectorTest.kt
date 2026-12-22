package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.engine.Problem
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.state.StorageForm
import io.github.chandrilan.syncline.storage.ConfigStore
import io.github.chandrilan.syncline.storage.Connector
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ConnectorTest {
    @TempDir
    lateinit var folder: File
    private val replaced = mutableListOf<Pair<String, Boolean>>()
    private var answer: Storages.Answer<List<String>> = Storages.Answer.Ok(emptyList())
    private val store by lazy { ConfigStore(File(folder, "rclone.conf")) { "password" } }
    private val connector by lazy { Connector(store, { answer }) { name, same -> replaced += name to same } }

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
    fun `a test that was cut off leaves nothing behind`() {
        store.update { it.with(login("1").copy(name = ConfigStore.TRIAL)) }
        assertEquals(0, ConfigStore(File(folder, "rclone.conf")) { "password" }.config.value.storages.size)
    }
}
