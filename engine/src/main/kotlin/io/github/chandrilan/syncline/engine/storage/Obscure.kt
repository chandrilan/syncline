package io.github.chandrilan.syncline.engine.storage

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The form in which rclone.conf holds passwords. It protects against a look over the shoulder and nothing else,
 * the key is public. Done here because `rclone obscure` would need the password as an argument.
 */
public object Obscure {
    private val KEY = byteArrayOf(
        0x9c, 0x93, 0x5b, 0x48, 0x73, 0x0a, 0x55, 0x4d, 0x6b, 0xfd, 0x7c, 0x63, 0xc8, 0x86, 0xa9, 0x2b,
        0xd3, 0x90, 0x19, 0x8e, 0xb8, 0x12, 0x8a, 0xfb, 0xf4, 0xde, 0x16, 0x2b, 0x8b, 0x95, 0xf6, 0x38,
    )

    private fun byteArrayOf(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }

    public fun obscure(password: String, random: SecureRandom = SecureRandom()): String {
        val iv = ByteArray(16).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(KEY, "AES"), IvParameterSpec(iv)) }
        return Base64.getUrlEncoder().withoutPadding().encodeToString(iv + cipher.doFinal(password.toByteArray()))
    }

    public fun reveal(obscured: String): String {
        val bytes = Base64.getUrlDecoder().decode(obscured)
        val cipher = Cipher.getInstance("AES/CTR/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(KEY, "AES"), IvParameterSpec(bytes.copyOf(16))) }
        return String(cipher.doFinal(bytes, 16, bytes.size - 16))
    }
}
