package io.github.chandrilan.syncline.engine.rclone

import io.github.chandrilan.syncline.engine.storage.RcloneConfig
import io.github.chandrilan.syncline.engine.storage.Storage

/**
 * Makes sure that a password for SFTP only goes to the server of the first connection. Unlike https nobody vouches for
 * such a server, and rclone does not check it unless told to.
 *
 * The first call for a storage lets rclone note the key of the server in rclone.conf. From then on rclone refuses any
 * other key.
 *
 * @param config what rclone.conf holds
 * @param onNoted called after a call that may have changed the storage of this name in rclone.conf
 */
public class PinnedServers(
    private val client: RcloneClient, private val config: () -> RcloneConfig, private val onNoted: (String) -> Unit,
) : RcloneClient {
    override suspend fun run(command: RcloneCommand, onMessage: (RcloneMessage) -> Unit): RcloneExit {
        val new = config().storages.filter { storage -> needsKey(storage) && command.arguments.any { it.startsWith(storage.name + ":") } }
        if (new.isEmpty()) return client.run(command, onMessage)
        try {
            return client.run(RcloneCommand(command.arguments + "--sftp-pin-host-key"), onMessage)
        } finally {
            new.forEach { onNoted(it.name) }
        }
    }

    public companion object {
        /** The option in which rclone notes the keys. */
        public const val KEYS: String = "host_keys"

        private fun needsKey(storage: Storage) = storage.type == "sftp" && storage.options[KEYS].isNullOrBlank()

        /** The [new] login of a storage. The key of the [old] one only counts as long as it is the same server. */
        public fun carryOver(old: Storage?, new: Storage): Storage {
            val moved = old != null && listOf("host", "port").any { old.options[it] != new.options[it] }
            return if (moved && old.options[KEYS] == new.options[KEYS]) new.copy(options = new.options - KEYS) else new
        }
    }
}
