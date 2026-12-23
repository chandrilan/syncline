package io.github.chandrilan.syncline.storage

import io.github.chandrilan.syncline.engine.Problem
import io.github.chandrilan.syncline.engine.RemoteFolder
import io.github.chandrilan.syncline.engine.rclone.PinnedServers
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.engine.storage.Storages
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Tests new logins and stores those that work.
 *
 * @param onReplaced called when a storage got a new login, with the old one, and whether it still leads to the same files
 */
class Connector(
    private val store: ConfigStore, private val list: suspend (RemoteFolder) -> Storages.Answer<List<String>>,
    private val onReplaced: suspend (old: Storage, sameAccount: Boolean) -> Unit,
) {
    private val lock = Mutex()

    /** @return the problem, or null if [storage] works and is stored */
    suspend fun connect(storage: Storage, sameAccount: (Storage, Storage) -> Boolean): Problem? = lock.withLock {
        val old = store.config.value[storage.name]
        var tested = PinnedServers.carryOver(old, storage)
        val answer = try {
            store.update { it.with(tested.copy(name = ConfigStore.TRIAL)) }
            list(RemoteFolder(ConfigStore.TRIAL, "")).also {
                // With the key of the server, if this was the first contact.
                tested = store.config.value[ConfigStore.TRIAL]?.copy(name = storage.name) ?: tested
            }
        } finally {
            store.update { it.without(ConfigStore.TRIAL) }
        }
        if (answer is Storages.Answer.Failed) return answer.problem
        store.update { it.with(tested) }
        if (old != null) onReplaced(old, sameAccount(old, storage))
        null
    }
}
