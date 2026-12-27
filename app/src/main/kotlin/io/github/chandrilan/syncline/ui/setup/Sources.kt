package io.github.chandrilan.syncline.ui.setup

import android.content.Context
import android.os.Environment
import android.os.storage.StorageManager
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.engine.BACKUP_FOLDER
import io.github.chandrilan.syncline.engine.HIDDEN_BACKUP_FOLDER
import io.github.chandrilan.syncline.engine.Problem
import io.github.chandrilan.syncline.engine.RemoteFolder
import io.github.chandrilan.syncline.engine.VISIBLE_BACKUP_FOLDER
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.sync.asReason
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The folders of the phone and its SD card, with their real paths. The first name is that of a whole volume. */
class PhoneFolders(context: Context) : FolderSource {
    private val volumes = context.getSystemService(StorageManager::class.java).storageVolumes.mapNotNull { volume ->
        val title = context.getString(if (volume.isPrimary) R.string.internal_storage else R.string.sd_card)
        volume.directory?.path?.let { it to if (volume.isPrimary) title else volume.getDescription(context) ?: title }
    }

    override val start: List<String> get() = volumes.singleOrNull()?.let { listOf(it.first) }.orEmpty()

    override fun title(name: String) = volumes.firstOrNull { it.first == name }?.second ?: name

    override suspend fun list(path: List<String>): Listing = withContext(Dispatchers.IO) {
        if (!Environment.isExternalStorageManager()) return@withContext Listing.Failed(Reason.NoStorageAccess)
        if (path.isEmpty()) return@withContext Listing.Folders(volumes.map { it.first })
        val files = File(path.joinToString("/")).listFiles() ?: return@withContext Listing.Failed(Reason.FolderUnreadable)
        val (folders, others) = files.filter { !it.name.startsWith(".") }.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }).partition { it.isDirectory }
        Listing.Folders(folders.map { it.name }, others.map { it.name to it.length() })
    }

    override suspend fun create(path: List<String>): Boolean = withContext(Dispatchers.IO) { File(path.joinToString("/")).mkdir() }

    /** Not a whole volume: it holds folders of other apps that nobody may read. */
    override fun choose(path: List<String>): String? = if (path.size < 2) null else path.joinToString("/")
}

/** The folders of a storage. */
class StorageFolders(
    private val storages: Storages, private val remote: String, private val hasShares: Boolean,
    /** Backup folders cannot be synced, but one of them can be chosen for backups. */
    private val showBackups: Boolean = false,
) : FolderSource {
    override suspend fun list(path: List<String>): Listing = when (val answer = storages.list(folder(path))) {
        is Storages.Answer.Ok -> {
            val (folders, files) = answer.value.filter { showBackups || it.name !in HIDDEN }.partition { it.isFolder }
            Listing.Folders(folders.map { it.name }, files.map { it.name to it.size })
        }
        is Storages.Answer.Failed -> Listing.Failed(answer.problem.asReason(), (answer.problem as? Problem.Other)?.message)
    }

    private companion object {
        val HIDDEN = setOf(BACKUP_FOLDER, VISIBLE_BACKUP_FOLDER, HIDDEN_BACKUP_FOLDER)
    }

    override suspend fun create(path: List<String>): Boolean = storages.create(folder(path)) is Storages.Answer.Ok

    /** The top consists of shares or buckets for some, which cannot be synced as if they were folders. */
    override fun choose(path: List<String>): String? = if (path.isEmpty() && hasShares) null else path.joinToString("/")

    private fun folder(path: List<String>) = RemoteFolder(remote, path.joinToString("/"))
}
