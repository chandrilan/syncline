package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.TaskEntity

/** The safety net that every new task gets. */
object Safety {
    const val BACKUP_FOLDER = ".syncline-backup"

    /**
     * Folders for what a run deletes or overwrites, wherever the task has none. They lie at the top of the
     * storage, because rclone moves files there, which only works within one storage.
     *
     * @param key keeps the backups of different tasks apart
     */
    fun withBackups(task: TaskEntity, key: String): TaskEntity {
        val local = task.localBackup ?: "${volumeOf(task.localPath)}/$BACKUP_FOLDER/$key"
        val remote = task.remoteBackup ?: "$BACKUP_FOLDER/$key"
        return task.copy(
            localBackup = local.takeIf { task.direction != Direction.Upload },
            remoteBackup = remote.takeIf { task.direction != Direction.Download },
        )
    }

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
