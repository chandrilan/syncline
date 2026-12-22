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
    fun `storages with a login in the browser are left out`() {
        assertTrue(s3.usesCredentials)
        assertFalse(Provider("drive", "", listOf(Provider.Option("token"))).usesCredentials)
        assertFalse(Provider("local", "").usesCredentials)
    }
}
