package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.storage.Storages
import java.io.IOException
import java.nio.file.LinkOption
import java.nio.file.Path
import java.time.LocalDate
import java.time.format.DateTimeParseException
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.deleteRecursively
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/** Empties the backup folders of what has been there for long. */
public object Backups {
    /** Long enough to notice after a holiday that something is missing. */
    public const val KEEP_DAYS: Long = 90

    /** What a run or a solved conflict calls its folder, see [SyncEngine]. */
    private val NAME = Regex("""(?:conflict-)?(\d{4}-\d{2}-\d{2})_\d{2}-\d{2}-\d{2}(?:-\d{3})?""")

    /** Whether Syncline named a folder so. */
    internal fun isRun(name: String): Boolean = NAME.matches(name)

    /** Those of [names] that may go. Whatever Syncline has not named itself stays, whoever put it there. */
    public fun expired(names: List<String>, today: LocalDate): List<String> = names.filter { name ->
        val date = try {
            NAME.matchEntire(name)?.let { LocalDate.parse(it.groupValues[1]) }
        } catch (_: DateTimeParseException) {
            null
        }
        date != null && date < today.minusDays(KEEP_DAYS)
    }

    /** Deletes what has expired on both sides of [task]. What fails is left for the next time. */
    public suspend fun tidy(task: SyncTask, storages: Storages, today: LocalDate) {
        val (local, remote) = when (val mode = task.mode) {
            is SyncMode.Upload -> null to mode.backup
            is SyncMode.Download -> mode.backup to null
            is SyncMode.TwoWay -> mode.localBackup to mode.remoteBackup
        }
        if (local != null) tidy(local, today)
        if (remote != null) {
            val names = (storages.list(remote) as? Storages.Answer.Ok)?.value.orEmpty().filter { it.isFolder }.map { it.name }
            for (name in expired(names, today)) storages.delete(RemoteFolder(remote.remote, "${remote.path}/$name".trim('/')))
        }
    }

    @OptIn(ExperimentalPathApi::class)
    private fun tidy(folder: Path, today: LocalDate) {
        try {
            if (!folder.isDirectory()) return
            val names = folder.listDirectoryEntries().filter { it.isDirectory(LinkOption.NOFOLLOW_LINKS) }.map { it.name }
            for (name in expired(names, today)) folder.resolve(name).deleteRecursively()
        } catch (_: IOException) {
            // Next time.
        }
    }
}
