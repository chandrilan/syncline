package io.github.chandrilan.syncline.storage

import io.github.chandrilan.syncline.engine.storage.ConfigCipher
import io.github.chandrilan.syncline.engine.storage.RcloneConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.security.GeneralSecurityException

/** The storages in rclone.conf, which is encrypted. The only place that writes the file. */
class ConfigStore(private val file: File, private val password: () -> String) {
    private val state by lazy { MutableStateFlow(load()) }
    val config: StateFlow<RcloneConfig> get() = state

    /** The text as rclone sees it. */
    fun text(): String = state.value.format()

    private fun load(): RcloneConfig {
        if (!file.exists()) return RcloneConfig()
        val text = file.readText()
        val password = password()
        val plain = when {
            !ConfigCipher.isEncrypted(text) -> text
            else -> try {
                ConfigCipher.decrypt(text, password)
            } catch (_: GeneralSecurityException) {
                // Version 0.1 let users choose a password. Without it the app starts empty, but the file is kept.
                check(file.renameTo(File(file.path + ".old"))) { "could not put ${file.name} aside" }
                return RcloneConfig()
            }
        }
        val config = RcloneConfig.parse(plain).without(TRIAL)
        // Version 0.1 stored the logins in plain text.
        if (plain === text) write(config)
        return config
    }

    private fun write(config: RcloneConfig) {
        file.parentFile?.mkdirs()
        file.writeAtomically(ConfigCipher.encrypt(config.format(), password()).toByteArray())
    }

    @Synchronized
    fun update(change: (RcloneConfig) -> RcloneConfig) {
        val new = change(state.value)
        write(new)
        state.value = new
    }

    companion object {
        /** The name of a storage while its login is tested, so that one that works is never replaced by one that does not. */
        const val TRIAL = "syncline-trial"
    }
}
