package io.github.chandrilan.syncline.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.text.format.Formatter
import io.github.chandrilan.syncline.MainActivity
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.RetryActivity
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.ui.parts.reasonTitle
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.sample

/** Quiet when all went well, loud when something needs the user. */
class Notifications(private val context: Context, private val tellSuccess: () -> Boolean = { true }) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun createChannels() {
        fun channel(id: String, name: Int, importance: Int) = NotificationChannel(id, context.getString(name), importance)
        manager.createNotificationChannels(
            listOf(
                channel(PROGRESS, R.string.channel_progress, NotificationManager.IMPORTANCE_LOW),
                channel(DONE, R.string.channel_done, NotificationManager.IMPORTANCE_LOW),
                channel(PROBLEMS, R.string.channel_problems, NotificationManager.IMPORTANCE_HIGH),
            ),
        )
    }

    /** @param run as it is now, or null before anything is known about it */
    fun progress(task: TaskEntity?, run: RunEntity?, share: Double? = null): Notification {
        val done = share?.let { (it * 100).toInt() }
        val builder = builder(PROGRESS, task?.id)
            .setContentTitle(if (task == null) context.getString(R.string.syncing) else context.getString(R.string.running_title, task.name))
            .setCategory(Notification.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
        if (run != null && run.totalTransfers > 0) {
            val size = { bytes: Long -> Formatter.formatShortFileSize(context, bytes) }
            builder.setContentText(context.resources.getQuantityString(R.plurals.status_running_bytes, run.totalTransfers.toInt(), run.transfers, run.totalTransfers, size(run.bytes), size(run.totalBytes)))
        } else builder.setContentText(context.getString(R.string.status_starting))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            // Stays on the lock screen and in the status bar as a live update, if the user lets it.
            val style = Notification.ProgressStyle()
            if (done == null) style.setProgressIndeterminate(true) else style.setProgress(done)
            builder.setStyle(style)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN) builder.setRequestPromotedOngoing(true)
            if (done != null) builder.setShortCriticalText(context.getString(R.string.percent, done))
        } else builder.setProgress(100, done ?: 0, done == null)
        if (task != null) {
            val stop = PendingIntent.getBroadcast(
                context, task.id.toInt(), Intent(context, StopReceiver::class.java).putExtra(StopReceiver.TASK, task.id), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            builder.addAction(Notification.Action.Builder(null, context.getString(R.string.stop), stop).build())
        }
        return builder.build()
    }

    /** Shows how far a run is, until the coroutine is cancelled. The notification itself has to be there already. */
    @OptIn(FlowPreview::class)
    suspend fun follow(app: SynclineApp, runId: Long, task: TaskEntity?) {
        // Android drops updates that come more often.
        combine(app.database.runs().observeRun(runId).filterNotNull(), app.runner.live) { run, live -> run to live[runId]?.share }.sample(1_000)
            .collect { (run, share) -> if (run.state == RunState.Running) manager.notify(progressId(runId), progress(task, run, share)) }
    }

    /**
     * One notification per task, so a success replaces the problem of an earlier run.
     *
     * @param news whether a problem is new to the user. An old one is not told again.
     */
    fun report(task: TaskEntity, run: RunEntity, news: Boolean) {
        val id = task.id.toInt()
        val reason = run.reason
        when {
            Policy.isProblem(run) && reason != null -> if (news) {
                val builder = builder(PROBLEMS, task.id)
                    .setContentTitle(context.getString(R.string.sync_problem, task.name, context.getString(reasonTitle(reason))))
                    .setContentText(context.getString(text(reason)))
                    .setStyle(Notification.BigTextStyle().bigText(context.getString(text(reason))))
                    .setAutoCancel(true)
                if (reason !in NEEDS_MORE_THAN_A_RETRY) {
                    val retry = PendingIntent.getActivity(
                        context, id, Intent(context, RetryActivity::class.java).putExtra(RetryActivity.TASK, task.id),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                    )
                    builder.addAction(Notification.Action.Builder(null, context.getString(R.string.retry), retry).build())
                }
                manager.notify(id, builder.build())
            }
            Policy.isWorthTelling(run) && tellSuccess() -> manager.notify(
                id,
                builder(DONE, task.id)
                    .setContentTitle(context.getString(R.string.sync_done, task.name))
                    .setContentText(context.getString(R.string.sync_counts, run.created, run.updated, run.deleted))
                    .setAutoCancel(true)
                    .build(),
            )
            // Nothing to say, but an old problem is solved.
            !run.preview && reason == null -> manager.cancel(id)
        }
    }

    /** A schedule started late or a run waits for days. Quiet, because nothing is broken. */
    fun note(task: TaskEntity, title: String, text: String) = manager.notify(
        NOTES + task.id.toInt(),
        builder(DONE, task.id).setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text)).setAutoCancel(true).build(),
    )

    /** The self-test is about no task. */
    fun selfTest(title: String, text: String, ongoing: Boolean): Notification =
        builder(if (ongoing) PROGRESS else DONE, null).setContentTitle(title).setContentText(text).setOngoing(ongoing).setAutoCancel(!ongoing)
            .apply { if (ongoing) setProgress(0, 0, true) }.build()

    fun show(id: Int, notification: Notification) = manager.notify(id, notification)

    /** Nothing may speak of a task that is gone. */
    fun forget(task: Long) {
        manager.cancel(task.toInt())
        manager.cancel(NOTES + task.toInt())
    }

    /** @param tasks the ids of all tasks there are */
    fun tidy(tasks: Set<Long>) {
        for (shown in manager.activeNotifications) if (isLeftover(shown.id, tasks)) manager.cancel(shown.id)
    }

    private fun builder(channel: String, task: Long?) = Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentIntent(
            PendingIntent.getActivity(context, task?.toInt() ?: 0, MainActivity.intent(context, task), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )

    private fun text(reason: Reason): Int = when (reason) {
        Reason.AlreadyRunning -> R.string.reason_already_running
        Reason.Locked -> R.string.reason_locked
        Reason.NoStorageAccess -> R.string.reason_no_storage_access
        Reason.FolderMissing -> R.string.reason_folder_missing
        Reason.NotAFolder -> R.string.reason_not_a_folder
        Reason.FolderUnreadable -> R.string.reason_folder_unreadable
        Reason.FolderReadOnly -> R.string.reason_folder_read_only
        Reason.FolderEmpty -> R.string.reason_folder_empty
        Reason.TooManyDeletes -> R.string.reason_too_many_deletes
        Reason.EverythingChanged -> R.string.reason_everything_changed
        Reason.BaselineUnusable -> R.string.reason_baseline_unusable
        Reason.FoldersOverlap -> R.string.reason_folders_overlap
        Reason.PathsTooLong -> R.string.reason_paths_too_long
        Reason.NeedsPreview -> R.string.reason_needs_preview
        Reason.Network -> R.string.reason_network
        Reason.LoginRejected -> R.string.reason_login_rejected
        Reason.ServerChanged -> R.string.reason_server_changed
        Reason.TooManyRequests -> R.string.reason_too_many_requests
        Reason.LocalStorageFull -> R.string.reason_local_storage_full
        Reason.RemoteStorageFull -> R.string.reason_remote_storage_full
        Reason.PermissionDenied -> R.string.reason_permission_denied
        Reason.ChangeTimeRejected -> R.string.reason_change_time_rejected
        Reason.NameTooLong -> R.string.reason_name_too_long
        Reason.FileTooLarge -> R.string.reason_file_too_large
        Reason.FileAndFolder -> R.string.reason_file_and_folder
        Reason.ChangedMeanwhile -> R.string.reason_changed_meanwhile
        Reason.RcloneNotStarted -> R.string.reason_rclone_not_started
        Reason.Other -> R.string.reason_other
        Reason.SidesDiffer -> R.string.reason_sides_differ
    }

    companion object {
        const val PROGRESS = "progress"
        const val DONE = "done"
        const val PROBLEMS = "problems"

        /** Above the ids of tasks. */
        const val NOTES = 1_000_000
        const val SELF_TEST = 2_000_000

        /** Whether the notification [id] speaks of a task that is not among [tasks]. */
        fun isLeftover(id: Int, tasks: Set<Long>): Boolean = when {
            id <= 0 || id >= SELF_TEST -> false
            id >= NOTES -> (id - NOTES).toLong() !in tasks
            else -> id.toLong() !in tasks
        }

        /** Below the ids of tasks, which start at 1. Every run has its own, several may be at work. */
        fun progressId(run: Long): Int = -run.toInt() - 1

        private val NEEDS_MORE_THAN_A_RETRY =
            setOf(Reason.NeedsPreview, Reason.ServerChanged, Reason.TooManyDeletes, Reason.EverythingChanged, Reason.BaselineUnusable)
    }
}
