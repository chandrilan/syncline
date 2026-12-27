package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.storage.Storages

/**
 * The folder of a storage that keeps what runs delete or overwrite there, see [BACKUP_FOLDER]. The user chooses the
 * folder it lies in, its name is always one of two that no task ever syncs, so that other phones leave it alone too.
 */
public object BackupPlace {
    /** Folders that many Nextclouds have for what apps keep. */
    private val APP_FOLDERS = listOf("Apps", "NextcloudApps")

    /** The place inside [parent], the empty path being the top of the storage. */
    public fun inside(parent: String): String {
        val path = parent.trim('/')
        return if (path.isEmpty()) HIDDEN_BACKUP_FOLDER else "$path/$VISIBLE_BACKUP_FOLDER"
    }

    /**
     * The place that a storage without a choice gets: one that is there already, for example from another phone,
     * or else a new one, in a folder for apps if there is one.
     */
    public suspend fun suggest(storages: Storages, remote: String): Storages.Answer<String> {
        val top = when (val answer = storages.list(RemoteFolder(remote, ""))) {
            is Storages.Answer.Ok -> answer.value.filter { it.isFolder }.map { it.name }
            is Storages.Answer.Failed -> return answer
        }
        val apps = APP_FOLDERS.mapNotNull { wanted -> top.firstOrNull { it.equals(wanted, ignoreCase = true) } }
        for (folder in apps) {
            val inside = storages.list(RemoteFolder(remote, folder)) as? Storages.Answer.Ok ?: continue
            if (inside.value.any { it.isFolder && it.name == VISIBLE_BACKUP_FOLDER }) return Storages.Answer.Ok(inside(folder))
        }
        if (HIDDEN_BACKUP_FOLDER in top) return Storages.Answer.Ok(HIDDEN_BACKUP_FOLDER)
        return Storages.Answer.Ok(inside(apps.firstOrNull().orEmpty()))
    }

    /**
     * Moves the backups from one place to another. Only the folders of runs are moved, whatever else lies there stays.
     * A file that exists at the new place already is not replaced. May be repeated after a failure.
     */
    public suspend fun move(storages: Storages, remote: String, from: String, to: String): Storages.Answer<Unit> {
        require(from.isNotEmpty() && to.isNotEmpty()) { "never the whole storage" }
        require(from != to && !from.startsWith("$to/") && !to.startsWith("$from/")) { "one place inside the other" }
        // Listing a folder that is not there fails like anything else, so look for it first.
        val parent = from.substringBeforeLast('/', "")
        when (val answer = storages.list(RemoteFolder(remote, parent))) {
            is Storages.Answer.Ok -> if (answer.value.none { it.isFolder && it.name == from.substringAfterLast('/') }) return Storages.Answer.Ok(Unit)
            is Storages.Answer.Failed -> return answer
        }
        val tasks = when (val answer = storages.list(RemoteFolder(remote, from))) {
            is Storages.Answer.Ok -> answer.value.filter { it.isFolder }.map { it.name }
            is Storages.Answer.Failed -> return answer
        }
        for (task in tasks) {
            val runs = when (val answer = storages.list(RemoteFolder(remote, "$from/$task"))) {
                is Storages.Answer.Ok -> answer.value.filter { it.isFolder && Backups.isRun(it.name) }.map { it.name }
                is Storages.Answer.Failed -> return answer
            }
            for (run in runs) {
                val moved = storages.move(RemoteFolder(remote, "$from/$task/$run"), RemoteFolder(remote, "$to/$task/$run"))
                if (moved is Storages.Answer.Failed) return moved
            }
            // Only if nothing is left in them.
            storages.removeEmpty(RemoteFolder(remote, "$from/$task"))
        }
        storages.removeEmpty(RemoteFolder(remote, from))
        return Storages.Answer.Ok(Unit)
    }
}
