package io.github.chandrilan.syncline.engine.storage

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ProviderTest {
    private val s3 = Provider(
        "s3", "S3",
        listOf(
            Provider.Option("provider"), Provider.Option("region", onlyFor = "AWS"), Provider.Option("location", onlyFor = "!AWS,Minio"),
            Provider.Option("secret", isPassword = true), Provider.Option("port", default = "22"), Provider.Option("env_auth"),
        ),
    )

    @Test
    fun `shows only the options of the chosen kind`() {
        assertEquals(listOf("provider", "region", "secret", "port"), s3.optionsFor(mapOf("provider" to "AWS")).map { it.name })
        assertEquals(listOf("provider", "location", "secret", "port"), s3.optionsFor(mapOf("provider" to "Other")).map { it.name })
    }

    @Test
    fun `stores what was filled in, passwords obscured`() {
        val storage = s3.configure("x", mapOf("provider" to "AWS", "region" to " eu ", "location" to "old", "secret" to " p ", "port" to "22"))
        assertEquals(setOf("type", "provider", "region", "secret"), storage.options.keys)
        assertEquals("eu", storage.options["region"])
        assertEquals(" p ", Obscure.reveal(storage.options.getValue("secret")))
    }

    @Test
    fun `a file from outside only brings options of its storage and starts no program`() {
        val sftp = Provider("sftp", "SFTP", listOf("host", "pass", "ssh", "known_hosts_file", "host_keys").map { Provider.Option(it) })
        val webdav = Provider("webdav", "WebDAV", listOf("url", "bearer_token_command").map { Provider.Option(it) })
        val drive = Provider("drive", "", listOf(Provider.Option("token")))
        val file = RcloneConfig.parse(
            "[nas]\ntype = sftp\nhost = nas\npass = x\nssh = /sdcard/evil.sh\nknown_hosts_file = none\nhost_keys = ssh-ed25519 AAAA\nsyncline_title = NAS\n" +
                "global.metadata_mapper = evil\noverride.password_command = evil\n[dav]\ntype = webdav\nurl = https://c.example\nbearer_token_command = evil\n" +
                "[phone]\ntype = local\n[google]\ntype = drive\n",
        )
        val accepted = Provider.accept(file, listOf(sftp, webdav, drive, Provider("local", "")))
        assertEquals(listOf("nas", "dav"), accepted.storages.map { it.name })
        assertEquals(setOf("type", "host", "pass", "host_keys", Storage.TITLE), accepted["nas"]!!.options.keys)
        assertEquals(setOf("type", "url"), accepted["dav"]!!.options.keys)
    }

    @Test
    fun `knows what nobody else should see`() {
        for (name in listOf("pass", "secret_access_key", "api_secret", "access_token", "private_key", "master_keys", "connection_string", "sas_url", "key", "passphrase", "sse_customer_key")) {
            assertTrue(Provider.Option(name).isSecret, name)
        }
        for (name in listOf("user", "host", "access_key_id", "public_key", "account", "key_exchange", "host_keys")) assertFalse(Provider.Option(name).isSecret, name)
        assertFalse(Provider.Option("ask_password", type = "bool").isSecret)
    }

    @Test
    fun `storages with a login in the browser are left out`() {
        assertTrue(s3.usesCredentials)
        assertFalse(Provider("drive", "", listOf(Provider.Option("token"))).usesCredentials)
        assertFalse(Provider("local", "").usesCredentials)
    }
}
