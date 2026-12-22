package io.github.chandrilan.syncline.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import io.github.chandrilan.syncline.MainActivity
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.RetryActivity
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.TaskEntity

/** Quiet when all went well, loud when something needs the user. */
class Notifications(private val context: Context) {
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

    fun progress(): Notification = builder(PROGRESS)
        .setContentTitle(context.getString(R.string.syncing))
        .setOngoing(true)
        .build()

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
                val builder = builder(PROBLEMS)
                    .setContentTitle(context.getString(R.string.sync_problem, task.name))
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
            Policy.isWorthTelling(run) -> manager.notify(
                id,
                builder(DONE)
                    .setContentTitle(context.getString(R.string.sync_done, task.name))
                    .setContentText(context.getString(R.string.sync_counts, run.created, run.updated, run.deleted))
                    .setAutoCancel(true)
                    .build(),
            )
            // Nothing to say, but an old problem is solved.
            !run.preview && reason == null -> manager.cancel(id)
        }
    }

    private fun builder(channel: String) = Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentIntent(
            PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE),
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
        Reason.TooManyRequests -> R.string.reason_too_many_requests
        Reason.LocalStorageFull -> R.string.reason_local_storage_full
        Reason.RemoteStorageFull -> R.string.reason_remote_storage_full
        Reason.PermissionDenied -> R.string.reason_permission_denied
        Reason.ChangeTimeRejected -> R.string.reason_change_time_rejected
        Reason.ChangedMeanwhile -> R.string.reason_changed_meanwhile
        Reason.RcloneNotStarted -> R.string.reason_rclone_not_started
        Reason.Other -> R.string.reason_other
    }

    companion object {
        const val PROGRESS = "progress"
        const val DONE = "done"
        const val PROBLEMS = "problems"

        /** Below the ids of tasks, which start at 1. */
        const val PROGRESS_ID = -1

        private val NEEDS_MORE_THAN_A_RETRY =
            setOf(Reason.NeedsPreview, Reason.TooManyDeletes, Reason.EverythingChanged, Reason.BaselineUnusable)
    }
}
