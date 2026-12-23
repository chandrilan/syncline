package io.github.chandrilan.syncline.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Keeps the password of rclone.conf. The password lies in [file], encrypted with a key that never leaves the
 * phone's keystore. So the file is worthless on any other device.
 */
class Vault(private val file: File, private val key: (create: Boolean) -> SecretKey? = ::keystoreKey) {
    private var known: String? = null

    /** @throws GeneralSecurityException if the keystore lost its key. Then only [startOver] helps. */
    val password: String @Synchronized get() = known ?: (if (file.exists()) patiently(::read) else create()).also { known = it }

    /** Makes a new password. What was encrypted with the old one stays unreadable. */
    @Synchronized
    fun startOver() {
        file.setAside()
        known = create()
    }

    /** Some keystores are not ready right after the start of the phone. */
    private fun patiently(read: () -> String): String {
        repeat(ATTEMPTS - 1) {
            try {
                return read()
            } catch (_: GeneralSecurityException) {
            } catch (_: ProviderException) {
            }
            Thread.sleep(PAUSE_MILLIS)
        }
        return try {
            read()
        } catch (e: ProviderException) {
            throw GeneralSecurityException("the keystore does not answer", e)
        }
    }

    private fun create(): String {
        val password = Base64.getEncoder().withoutPadding().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
        val cipher = Cipher.getInstance(ALGORITHM).apply { init(Cipher.ENCRYPT_MODE, key(true)) }
        file.parentFile?.mkdirs()
        file.writeAtomically(cipher.iv + cipher.doFinal(password.toByteArray()))
        return password
    }

    private fun read(): String {
        val bytes = file.readBytes()
        if (bytes.size <= IV) throw GeneralSecurityException("the key file is damaged")
        val key = key(false) ?: throw GeneralSecurityException("the keystore has no key")
        val cipher = Cipher.getInstance(ALGORITHM).apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, IV)) }
        return String(cipher.doFinal(bytes, IV, bytes.size - IV))
    }

    private companion object {
        const val ALGORITHM = "AES/GCM/NoPadding"
        const val IV = 12
        const val ATTEMPTS = 3
        const val PAUSE_MILLIS = 300L
        const val ALIAS = "rclone.conf"

        fun keystoreKey(create: Boolean): SecretKey? {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (!create) return store.getKey(ALIAS, null) as SecretKey?
            // One that cannot be read is replaced.
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
            // Not bound to an unlocked phone: syncs also run at night.
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
        }
    }
}

/** Keeps what cannot be read, but out of the way. */
internal fun File.setAside() {
    if (exists()) check(renameTo(File(parentFile, "$name.lost"))) { "could not set $name aside" }
}

/** Either the old or the new content is there, whenever the phone goes off. */
internal fun File.writeAtomically(bytes: ByteArray) {
    val new = File(parentFile, "$name.new")
    new.outputStream().use {
        it.write(bytes)
        it.fd.sync()
    }
    check(new.renameTo(this)) { "could not replace $name" }
}
