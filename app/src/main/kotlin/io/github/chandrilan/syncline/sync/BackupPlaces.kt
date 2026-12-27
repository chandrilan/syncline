package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.engine.BACKUP_FOLDER
import io.github.chandrilan.syncline.engine.BackupPlace
import io.github.chandrilan.syncline.engine.RemoteFolder
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.state.SettingsStore

/** Where each storage keeps what runs delete or overwrite there. Not for storages with shares, see [Safety.hasShares]. */
class BackupPlaces(
    private val settings: SettingsStore, private val database: SyncDatabase, private val storages: Storages,
    /** The text of rclone.conf. */
    private val configuration: () -> String,
) {
    enum class Result { Done, Busy, Unfinished }

    fun applies(remote: String): Boolean = !Safety.hasShares(configuration(), remote)

    /** Whether nobody has decided for this storage yet. */
    fun isOpen(remote: String): Boolean = settings.backupPlace(remote) == null && applies(remote)

    fun current(remote: String): String = settings.backupPlace(remote)?.takeIf { applies(remote) } ?: BACKUP_FOLDER

    /** @return null if the storage does not answer */
    suspend fun suggest(remote: String): String? = (BackupPlace.suggest(storages, remote) as? Storages.Answer.Ok)?.value

    /** Leaves a storage as it is: with syncs as before, without any with the suggested place. */
    suspend fun skip(remote: String, suggestion: String) {
        val used = database.tasks().all().any { it.remote == remote }
        settings.setBackupPlace(remote, if (used) BACKUP_FOLDER else suggestion)
    }

    /** Takes the suggestion for a storage without a choice, before its first sync is stored. */
    suspend fun decide(remote: String) {
        if (!isOpen(remote) || database.tasks().all().any { it.remote == remote }) return
        suggest(remote)?.let { settings.setBackupPlace(remote, it) }
    }

    /** New runs write to [place] from now on, and what was kept so far moves there. */
    suspend fun change(remote: String, place: String): Result {
        require(applies(remote) && place.isNotEmpty())
        val old = current(remote)
        if (place == old) {
            settings.setBackupPlace(remote, place)
            return finish(remote).also { create(remote, place) }
        }
        // A run that is at work still writes to the old place.
        if (database.runs().isAnyRunning()) return Result.Busy
        settings.setMoves(remote, settings.moves(remote) - place + old)
        settings.setBackupPlace(remote, place)
        for (task in database.tasks().all()) {
            if (task.remote == remote && task.remoteBackup != null) database.tasks().update(task.copy(remoteBackup = "$place/${task.id}"))
        }
        return finish(remote).also { create(remote, place) }
    }

    /** So that the choice can be seen on the storage at once. If it fails, the next run that keeps something makes it. */
    private suspend fun create(remote: String, place: String) {
        storages.create(RemoteFolder(remote, place))
    }

    /** Carries out moves that are still to do, for example after the network was lost. */
    suspend fun finish(remote: String): Result {
        val to = current(remote)
        for (from in settings.moves(remote)) {
            if (to.startsWith("$from/")) continue
            if (BackupPlace.move(storages, remote, from, to) !is Storages.Answer.Ok) return Result.Unfinished
            settings.setMoves(remote, settings.moves(remote) - from)
        }
        return Result.Done
    }

    fun forget(remote: String) {
        settings.setBackupPlace(remote, null)
        settings.setMoves(remote, emptySet())
    }
}
