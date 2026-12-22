package io.github.chandrilan.syncline.engine.storage

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.security.GeneralSecurityException

class RcloneConfigTest {
    @Test
    fun `reads what rclone writes and writes it back`() {
        val text = "[cloud]\ntype = webdav\nurl = https://a.example/?x=1\n\n[nas]\ntype = smb\nhost = nas\n"
        val config = RcloneConfig.parse("# comment\n$text")
        assertEquals("https://a.example/?x=1", config["cloud"]!!.options["url"])
        assertEquals(text, config.format())
    }

    @Test
    fun `a new title leaves the name alone`() {
        val config = RcloneConfig().with(Storage("cloud", mapOf("type" to "webdav"))).let { it.with(it["cloud"]!!.titled("Meine Cloud")) }
        assertEquals("Meine Cloud", RcloneConfig.parse(config.format())["cloud"]!!.title)
        assertEquals(1, config.storages.size)
    }

    @Test
    fun `finds names that rclone accepts and that are free`() {
        val config = RcloneConfig(listOf(Storage("meine-cloud", emptyMap())))
        assertEquals("meine-cloud-2", config.freeName("Meine Cloud"))
        assertEquals("storage", config.freeName("日本"))
        assertTrue(Storage.isValidName("My cloud"))
        assertFalse(Storage.isValidName("-x"))
        assertFalse(Storage.isValidName("a:b"))
    }

    @Test
    fun `an option cannot smuggle in another line`() {
        assertThrows(IllegalArgumentException::class.java) { Storage("a", mapOf("url" to "x\n[b]")) }
    }

    /** The example that NaCl itself comes with (tests/secretbox.c). */
    @Test
    fun `secretbox gives the published result`() {
        fun bytes(hex: String) = hex.filterNot(Char::isWhitespace).chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        val key = bytes("1b27556473e985d462cd51197a9a46c76009549eac6474f206c4ee0844f68389")
        val nonce = bytes("69696ee955b62b73cd62bda875fc73d68219e0036b7a0b37")
        val message = bytes(
            "be075fc53c81f2d5cf141316ebeb0c7b5228c52a4c62cbd44b66849b64244ffce5ecbaaf33bd751a1ac728d45e6c61296cdc3c01233561f41db66cce314adb31" +
                "0e3be8250c46f06dceea3a7fa1348057e2f6556ad6b1318a024a838f21af1fde048977eb48f59ffd4924ca1c60902e52f0a089bc76897040e082f93776384864" + "5e0705",
        )
        val box = ConfigCipher.seal(message, nonce, key)
        assertEquals("f3ffc7703f9400e52a7dfb4b3d3305d9", box.copyOf(16).joinToString("") { "%02x".format(it) })
        assertEquals("8e993b9f48681273c29650ba32fc76ce", box.copyOfRange(16, 32).joinToString("") { "%02x".format(it) })
        assertTrue(message.contentEquals(ConfigCipher.open(box, nonce, key)))
    }

    @Test
    fun `an encrypted file opens with its password only`() {
        val file = ConfigCipher.encrypt("[a]\ntype = smb\n", "geheim")
        assertTrue(ConfigCipher.isEncrypted(file))
        assertFalse(ConfigCipher.isEncrypted("[a]\n"))
        assertEquals("[a]\ntype = smb\n", ConfigCipher.decrypt(file, "geheim"))
        assertThrows(GeneralSecurityException::class.java) { ConfigCipher.decrypt(file, "falsch") }
        assertThrows(GeneralSecurityException::class.java) { ConfigCipher.decrypt("RCLONE_ENCRYPT_V0:\nabc", "geheim") }
    }

    @Test
    fun `a password can be revealed again`() {
        assertEquals("pässwörd", Obscure.reveal(Obscure.obscure("pässwörd")))
    }
}
