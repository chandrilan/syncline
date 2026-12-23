package io.github.chandrilan.syncline.storage

import io.github.chandrilan.syncline.engine.storage.ConfigCipher
import io.github.chandrilan.syncline.engine.storage.RcloneConfig
import io.github.chandrilan.syncline.engine.storage.Storage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/** The storages in rclone.conf, which is encrypted. Only [io.github.chandrilan.syncline.engine.rclone.PinnedServers] lets rclone write to it, see [adopt]. */
class ConfigStore(private val file: File, private val vault: Vault) {
    /** What the storages are called, readable without the key. */
    private val names = File(file.parentFile, "${file.name}.names")
    private val state by lazy { MutableStateFlow(load()) }
    val config: StateFlow<RcloneConfig> get() = state

    /** The text as rclone sees it. */
    fun text(): String = state.value.format()

    private fun load(): RcloneConfig {
        if (!file.exists()) return RcloneConfig()
        val config = try {
            read().without(TRIAL)
        } catch (_: GeneralSecurityException) {
            return startOver()
        }
        // From the old app, which did not encrypt.
        if (!ConfigCipher.isEncrypted(file.readText()) || !names.exists()) try {
            write(config)
        } catch (_: IOException) {
            // The phone is full. The next start or change tries again.
        }
        return config
    }

    /**
     * Android can lose the key, for example when the phone gets a new screen lock or a repair. The logins are gone
     * then, but the syncs are not: every storage stays, and asks for a new login.
     */
    private fun startOver(): RcloneConfig {
        val known = if (names.exists()) RcloneConfig.parse(names.readText()) else RcloneConfig()
        file.setAside()
        vault.startOver()
        return RcloneConfig(known.storages.map(Storage::forgotten)).also(::write)
    }

    private fun read(): RcloneConfig {
        val text = file.readText()
        return RcloneConfig.parse(if (ConfigCipher.isEncrypted(text)) ConfigCipher.decrypt(text, vault.password) else text)
    }

    private fun write(config: RcloneConfig) {
        file.parentFile?.mkdirs()
        names.writeAtomically(RcloneConfig(config.without(TRIAL).storages.map(Storage::forgotten)).format().toByteArray())
        file.writeAtomically(ConfigCipher.encrypt(config.format(), vault.password).toByteArray())
    }

    @Synchronized
    fun update(change: (RcloneConfig) -> RcloneConfig) {
        val new = change(state.value)
        write(new)
        state.value = new
    }

    /** Takes over [option] of the storage [name], which rclone may have written into the file. */
    @Synchronized
    fun adopt(name: String, option: String) {
        val value = read()[name]?.options?.get(option) ?: return
        update { config -> config[name]?.let { config.with(it.copy(options = it.options + (option to value))) } ?: config }
    }

    companion object {
        /** The name of a storage while its login is tested, so that one that works is never replaced by one that does not. */
        const val TRIAL = "syncline-trial"
    }
}
