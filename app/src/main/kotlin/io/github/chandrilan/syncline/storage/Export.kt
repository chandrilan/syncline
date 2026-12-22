package io.github.chandrilan.syncline.storage

import io.github.chandrilan.syncline.engine.storage.RcloneConfig
import io.github.chandrilan.syncline.state.StorageForm
import io.github.chandrilan.syncline.state.TaskDraft
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * The whole setup for another phone: storages with their logins, and tasks with their schedules. The history and the
 * last common states stay behind, they belong to the files of this phone.
 */
@Serializable
data class Export(val version: Int = VERSION, val storages: String, val tasks: List<Task>) {
    /** @property id only connects [TaskDraft.followUp] with another task of the same export */
    @Serializable
    data class Task(val id: Long, val draft: TaskDraft)

    /** What has to be added to a setup that already exists. */
    data class Plan(val storages: RcloneConfig, val tasks: List<Task>)

    /**
     * Fits this export into [existing]. A storage that is already there is used again, any other gets a free name.
     * Tasks that are already there are left out.
     */
    fun into(existing: RcloneConfig, known: List<TaskDraft>): Plan {
        var config = existing
        val names = mutableMapOf<String, String>()
        for (storage in RcloneConfig.parse(storages).storages) {
            val same = existing.storages.firstOrNull { StorageForm.isSameAccount(it, storage) }
            val name = same?.name ?: if (config[storage.name] == null) storage.name else config.freeName(storage.name)
            names[storage.name] = name
            if (same == null) config = config.with(storage.copy(name = name))
        }
        fun place(draft: TaskDraft) = listOf(draft.localPath, draft.remote, draft.remotePath, draft.direction)
        val there = known.map(::place).toSet()
        val new = tasks.filter { it.draft.remote in names && it.draft.isComplete }.map { it.copy(draft = it.draft.copy(remote = names.getValue(it.draft.remote))) }
            .filter { place(it.draft) !in there }
        val ids = new.map { it.id }.toSet()
        return Plan(config, new.map { it.copy(draft = it.draft.copy(followUp = it.draft.followUp?.takeIf(ids::contains))) })
    }

    /** Nobody can read it without [password], and nobody can change it unnoticed. */
    fun encrypt(password: String): ByteArray {
        val salt = random(SALT)
        val nonce = random(NONCE)
        val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.ENCRYPT_MODE, key(password, salt), GCMParameterSpec(128, nonce)) }
        return MARK + salt + nonce + cipher.doFinal(Json.encodeToString(this).toByteArray())
    }

    companion object {
        const val VERSION = 1
        private val MARK = "SYNCLINE-EXPORT-1\n".toByteArray()
        private const val SALT = 16
        private const val NONCE = 12
        private const val ROUNDS = 600_000
        private const val CIPHER = "AES/GCM/NoPadding"

        fun isExport(bytes: ByteArray) = bytes.size > MARK.size + SALT + NONCE && bytes.copyOf(MARK.size).contentEquals(MARK)

        /** @throws GeneralSecurityException if the password is wrong or the file is damaged */
        fun decrypt(bytes: ByteArray, password: String): Export {
            if (!isExport(bytes)) throw GeneralSecurityException("no export")
            val salt = bytes.copyOfRange(MARK.size, MARK.size + SALT)
            val nonce = bytes.copyOfRange(MARK.size + SALT, MARK.size + SALT + NONCE)
            val cipher = Cipher.getInstance(CIPHER).apply { init(Cipher.DECRYPT_MODE, key(password, salt), GCMParameterSpec(128, nonce)) }
            val text = cipher.doFinal(bytes, MARK.size + SALT + NONCE, bytes.size - MARK.size - SALT - NONCE).toString(Charsets.UTF_8)
            return try {
                Json { ignoreUnknownKeys = true }.decodeFromString<Export>(text)
            } catch (e: SerializationException) {
                throw GeneralSecurityException(e)
            }
        }

        private fun random(size: Int) = ByteArray(size).also(SecureRandom()::nextBytes)

        /** Slow on purpose, so that guessing passwords takes long. */
        private fun key(password: String, salt: ByteArray) =
            SecretKeySpec(SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(password.toCharArray(), salt, ROUNDS, 256)).encoded, "AES")
    }
}
