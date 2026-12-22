package io.github.chandrilan.syncline.storage

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.GeneralSecurityException
import java.security.KeyStore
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
class Vault(private val file: File, private val key: () -> SecretKey = ::keystoreKey) {
    /** @throws GeneralSecurityException if the keystore lost its key, for example after a factory reset */
    val password: String by lazy { if (file.exists()) read() else create() }

    private fun create(): String {
        val password = Base64.getEncoder().withoutPadding().encodeToString(ByteArray(32).also(SecureRandom()::nextBytes))
        val cipher = Cipher.getInstance(ALGORITHM).apply { init(Cipher.ENCRYPT_MODE, key()) }
        file.parentFile?.mkdirs()
        file.writeAtomically(cipher.iv + cipher.doFinal(password.toByteArray()))
        return password
    }

    private fun read(): String {
        val bytes = file.readBytes()
        if (bytes.size <= IV) throw GeneralSecurityException("the key file is damaged")
        val cipher = Cipher.getInstance(ALGORITHM).apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV)) }
        return String(cipher.doFinal(bytes, IV, bytes.size - IV))
    }

    private companion object {
        const val ALGORITHM = "AES/GCM/NoPadding"
        const val IV = 12
        const val ALIAS = "rclone.conf"

        fun keystoreKey(): SecretKey {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            (store.getKey(ALIAS, null) as SecretKey?)?.let { return it }
            val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build()
            // Not bound to an unlocked phone: syncs also run at night.
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply { init(spec) }.generateKey()
        }
    }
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
