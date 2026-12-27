package io.github.chandrilan.syncline.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import io.github.chandrilan.syncline.sync.BackupPlaces
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.Conflicts
import io.github.chandrilan.syncline.state.TaskDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Paths
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Carries out what the user asks for. Most of it goes on when the app is closed. */
class AppActions(private val context: Context) : Actions {
    private val app = context.applicationContext as SynclineApp
    private val database get() = app.database
    private val scheduler get() = app.scheduler

    private fun later(block: suspend () -> Unit) {
        app.background.launch { block() }
    }

    override fun sync(task: Long) = later { scheduler.request(task, Trigger.Manual) }
    override fun stop(task: Long) = later { scheduler.stop(task) }

    override fun setPaused(task: Long, paused: Boolean) = later {
        change(task) { it.copy(paused = paused) }
        // What waits would otherwise start in the middle of the pause.
        if (paused) scheduler.stop(task)
    }

    override suspend fun preview(task: Long): Long = scheduler.request(task, Trigger.Manual, preview = true)

    override fun approve(preview: Long) = later {
        val task = database.runs().get(preview)?.taskId ?: return@later
        scheduler.approve(preview)
        change(task) { it.copy(paused = false) }
        scheduler.request(task, Trigger.Manual)
    }

    override fun allowDeletes(run: Long) = later {
        scheduler.approveDeletes(run)
        database.runs().get(run)?.let { scheduler.request(it.taskId, Trigger.Manual) }
    }

    override fun bringBack(task: Long) = later {
        scheduler.mergeAgain(task, askFirst = false)
        scheduler.request(task, Trigger.Manual)
    }

    override suspend fun mergeAgain(task: Long): Long {
        scheduler.mergeAgain(task, askFirst = true)
        return preview(task)
    }

    override fun solve(task: Long, path: String, keep: Conflicts.Version?) = later {
        val entity = database.tasks().get(task) ?: return@later
        val folder = Paths.get(entity.localPath)
        val gone = try {
            withContext(Dispatchers.IO) {
                if (keep == null) Conflicts.keepAll(folder, path)
                else {
                    val time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS"))
                    Conflicts.keep(folder, path, keep, Paths.get(requireNotNull(entity.localBackup), "conflict-$time"))
                }
            }
        } catch (_: IOException) {
            tell(R.string.conflict_failed)
            0
        } catch (_: IllegalArgumentException) {
            // Somebody else was faster.
            0
        }
        // The next run deletes the names that are gone. The user just asked for that.
        if (gone > 0) change(task) { it.copy(approvedDeletes = (it.approvedDeletes ?: 0) + gone) }
        app.overview.lookAgain()
    }

    override fun open(version: Conflicts.Version) {
        val name = version.file.fileName.toString().replace(Regex("""\.conflict\d+"""), "")
        val type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase()) ?: "*/*"
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", version.file.toFile(), name)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            context.startActivity(Intent.createChooser(view, name))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.open_no_app, Toast.LENGTH_LONG).show()
        }
    }

    /** Paused, so that nothing starts before the user has seen the preview. */
    override suspend fun create(draft: TaskDraft): Long = scheduler.add(draft.toTask().copy(paused = true), draft.keepBackups)

    override fun begin(task: Long, preview: Long, draft: TaskDraft, allowDeletes: Boolean) = later {
        if (allowDeletes) scheduler.approveDeletes(preview) else scheduler.approve(preview)
        val stored = change(task) { it.copy(name = draft.toTask().name, paused = false) } ?: return@later
        draft.toSchedule(stored.id)?.let { scheduler.save(it) }
        scheduler.request(task, Trigger.Manual)
    }

    override suspend fun save(task: Long, draft: TaskDraft): Long? {
        val old = database.tasks().get(task) ?: return null
        val schedules = database.schedules().all().filter { it.taskId == task }
        scheduler.update(draft.toTask(old), draft.keepBackups)
        val new = draft.toSchedule(task, schedules.firstOrNull())
        for (schedule in if (new == null) schedules else schedules.drop(1)) scheduler.remove(schedule)
        if (new != null) scheduler.save(new)
        return if (draft.needsNewPreview(old)) preview(task) else null
    }

    override fun delete(task: Long) = later { database.tasks().get(task)?.let { scheduler.delete(it) } }

    private suspend fun change(task: Long, change: (TaskEntity) -> TaskEntity): TaskEntity? =
        database.tasks().get(task)?.let(change)?.also { database.tasks().update(it) }

    suspend fun tellMoved(result: BackupPlaces.Result) = tell(
        when (result) {
            BackupPlaces.Result.Done -> R.string.backup_place_moved
            BackupPlaces.Result.Busy -> R.string.backup_place_busy
            BackupPlaces.Result.Unfinished -> R.string.backup_place_unfinished
        },
    )

    suspend fun tell(text: Int) = withContext(Dispatchers.Main) { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
}
