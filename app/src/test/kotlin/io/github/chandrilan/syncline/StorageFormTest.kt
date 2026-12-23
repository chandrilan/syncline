package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.engine.storage.Provider
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.state.StorageForm
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class StorageFormTest {
    private fun option(name: String, required: Boolean = false, password: Boolean = false, advanced: Boolean = false) =
        Provider.Option(name, required = required, isPassword = password, advanced = advanced)

    private val webdav = Provider("webdav", "WebDAV", listOf(option("url", required = true), option("vendor"), option("user"), option("pass", password = true), option("bearer_token")))
    private val koofr = Provider("koofr", "Koofr", listOf(option("user", required = true), option("password", required = true, password = true), option("mountid", advanced = true)))

    @Test
    fun `a tested storage asks for little`() {
        val fields = StorageForm.fields(webdav, emptyMap())
        assertEquals(listOf("url", "user", "pass"), fields.main.map { it.name })
        assertEquals(listOf("vendor", "bearer_token"), fields.advanced.map { it.name })
    }

    @Test
    fun `any other storage asks for what rclone calls normal`() {
        assertEquals(listOf("user", "password"), StorageForm.fields(koofr, emptyMap()).main.map { it.name })
        assertFalse(StorageForm.isReady(koofr, mapOf("user" to "me")))
        assertTrue(StorageForm.isReady(koofr, mapOf("user" to "me", "password" to "x")))
    }

    @Test
    fun `a Nextcloud behind WebDAV is recognized`() {
        assertEquals("nextcloud", StorageForm.storage(webdav, "a", mapOf("url" to "https://c.example/remote.php/dav/files/me")).options["vendor"])
        assertNull(StorageForm.storage(webdav, "a", mapOf("url" to "https://c.example/dav")).options["vendor"])
    }

    @Test
    fun `a new login does not show the old password`() {
        val old = Storage("a", mapOf("type" to "webdav", "url" to "https://c.example", "user" to "me", "pass" to "xyz", "bearer_token" to "t", Storage.TITLE to "Mine"))
        assertEquals(mapOf("url" to "https://c.example", "user" to "me"), StorageForm.values(webdav, old))
        val gofile = Provider("gofile", "Gofile", listOf(option("access_token"), option("account_id")))
        assertEquals(mapOf("account_id" to "7"), StorageForm.values(gofile, Storage("b", mapOf("type" to "gofile", "access_token" to "xyz", "account_id" to "7"))))
    }

    @Test
    fun `finds the server`() {
        assertEquals("nas.local", StorageForm.host(mapOf("host" to " nas.local ")))
        assertEquals("c.example", StorageForm.host(mapOf("url" to "https://c.example:8443/dav")))
        assertEquals("s3.example", StorageForm.host(mapOf("endpoint" to "s3.example")))
        assertNull(StorageForm.host(mapOf("user" to "me")))
        assertNull(StorageForm.host(mapOf("url" to "https://not valid")))
    }

    @Test
    fun `another user means other files, another password does not`() {
        val old = Storage("a", mapOf("type" to "webdav", "url" to "https://c.example/dav/", "user" to "me", "pass" to "1"))
        assertTrue(StorageForm.isSameAccount(old, old.copy(options = old.options + ("pass" to "2") + ("url" to "https://c.example/dav"))))
        assertFalse(StorageForm.isSameAccount(old, old.copy(options = old.options + ("user" to "you"))))
        assertFalse(StorageForm.isSameAccount(old, old.copy(options = old.options + ("url" to "https://other.example/dav"))))
    }

    @Test
    fun `warns when others can read the password`() {
        assertTrue(StorageForm.isUnprotected("webdav", mapOf("url" to "HTTP://nas")))
        assertFalse(StorageForm.isUnprotected("webdav", mapOf("url" to "https://nas")))
        assertTrue(StorageForm.isUnprotected("ftp", mapOf("host" to "nas")))
        assertFalse(StorageForm.isUnprotected("ftp", mapOf("host" to "nas", "explicit_tls" to "true")))
    }
}
