package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.engine.BACKUP_FOLDER

/** The safety net that every new task gets. */
object Safety {
    /**
     * Folders for what a run deletes or overwrites, wherever the task has none. They lie at the top of the
     * storage, because rclone moves files there, which only works within one storage.
     * On the storage the user may choose another folder, see [BackupPlaces].
     *
     * @param key keeps the backups of different tasks apart
     * @param inShares whether the first name of a remote path is a share or bucket, see [hasShares]
     */
    fun withBackups(task: TaskEntity, key: String, inShares: Boolean = false, place: String = BACKUP_FOLDER): TaskEntity {
        val local = task.localBackup ?: "${volumeOf(task.localPath)}/$BACKUP_FOLDER/$key"
        val share = if (inShares) task.remotePath.trim('/').substringBefore('/') + "/" else ""
        val remote = task.remoteBackup ?: "$share${if (inShares) BACKUP_FOLDER else place}/$key"
        return task.copy(
            localBackup = local.takeIf { task.direction != Direction.Upload },
            remoteBackup = remote.takeIf { task.direction != Direction.Download },
        )
    }

    /**
     * Whether the top level of the storage consists of shares or buckets. A folder there would be another one,
     * which files cannot be moved to and which usually may not be created.
     *
     * @param config the text of rclone.conf
     */
    fun hasShares(config: String, remote: String): Boolean {
        val section = config.lineSequence().map(String::trim).dropWhile { it != "[$remote]" }.drop(1).takeWhile { !it.startsWith("[") }
        val type = section.firstOrNull { it.substringBefore('=').trim() == "type" }?.substringAfter('=')?.trim()
        return type in TYPES_WITH_SHARES
    }

    private val TYPES_WITH_SHARES = setOf(
        "smb", "s3", "b2", "swift", "azureblob", "google cloud storage", "oracleobjectstorage", "qingstor", "storj", "internetarchive",
    )

    /** The top folder of the storage that [path] is on, for example `/storage/emulated/0`. */
    @Suppress("SdCardPath")
    fun volumeOf(path: String): String {
        val names = path.trim('/').split('/')
        return when {
            names.size >= 3 && names[0] == "storage" && names[1] == "emulated" -> "/" + names.take(3).joinToString("/")
            names.size >= 2 && names[0] == "storage" -> "/" + names.take(2).joinToString("/")
            names[0] == "sdcard" -> "/sdcard"
            // A folder of the app itself, as in tests.
            else -> "/" + names.dropLast(1).joinToString("/")
        }
    }
}
