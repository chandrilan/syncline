package io.github.chandrilan.syncline.ui.parts

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.ChangeEntity
import io.github.chandrilan.syncline.data.ChangeKind
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.engine.ConflictRule
import io.github.chandrilan.syncline.engine.Side
import io.github.chandrilan.syncline.state.Start
import io.github.chandrilan.syncline.state.TaskDraft
import java.util.Calendar

/** What happened, in full sentences. */
@Composable
fun explain(reason: Reason, run: RunEntity?, task: TaskEntity?): String {
    val cloud = run?.reasonSide == Side.Remote
    fun side(phone: Int, remote: Int) = if (cloud) remote else phone
    return when (reason) {
        Reason.TooManyDeletes -> stringResource(
            side(R.string.explain_too_many_deletes_phone, R.string.explain_too_many_deletes_cloud),
            run?.reasonDeletes ?: 0, run?.reasonTotal ?: 0, task?.maxDeletePercent ?: TaskEntity.DEFAULT_MAX_DELETE_PERCENT,
        )
        Reason.FolderEmpty -> stringResource(side(R.string.explain_folder_empty_phone, R.string.explain_folder_empty_cloud))
        Reason.FolderMissing -> stringResource(side(R.string.explain_folder_missing_phone, R.string.explain_folder_missing_cloud))
        Reason.Other -> {
            val message = run?.message?.trim()?.take(200)
            if (message.isNullOrEmpty()) stringResource(R.string.explain_other) else stringResource(R.string.explain_other_message, message)
        }
        Reason.NeedsPreview -> stringResource(R.string.explain_needs_preview)
        Reason.EverythingChanged -> stringResource(R.string.explain_everything_changed)
        Reason.BaselineUnusable -> stringResource(R.string.explain_baseline_unusable)
        Reason.LoginRejected -> stringResource(R.string.explain_login_rejected)
        Reason.ServerChanged -> stringResource(R.string.explain_server_changed)
        Reason.NoStorageAccess -> stringResource(R.string.explain_no_storage_access)
        Reason.NotAFolder -> stringResource(R.string.explain_not_a_folder)
        Reason.FolderUnreadable -> stringResource(R.string.explain_folder_unreadable)
        Reason.FolderReadOnly -> stringResource(R.string.explain_folder_read_only)
        Reason.LocalStorageFull -> stringResource(R.string.explain_local_storage_full)
        Reason.RemoteStorageFull -> stringResource(R.string.explain_remote_storage_full)
        Reason.PermissionDenied -> stringResource(R.string.explain_permission_denied)
        Reason.ChangeTimeRejected -> stringResource(R.string.explain_change_time_rejected)
        Reason.FoldersOverlap -> stringResource(R.string.explain_folders_overlap)
        Reason.PathsTooLong -> stringResource(R.string.explain_paths_too_long)
        Reason.RcloneNotStarted -> stringResource(R.string.explain_rclone_not_started)
        Reason.Network -> stringResource(R.string.explain_network)
        Reason.TooManyRequests -> stringResource(R.string.explain_too_many_requests)
        Reason.AlreadyRunning -> stringResource(R.string.explain_already_running)
        Reason.Locked -> stringResource(R.string.explain_locked)
        Reason.NameTooLong -> stringResource(R.string.explain_name_too_long)
        Reason.FileTooLarge -> stringResource(R.string.explain_file_too_large)
        Reason.FileAndFolder -> stringResource(R.string.explain_file_and_folder)
        Reason.ChangedMeanwhile -> stringResource(R.string.explain_changed_meanwhile)
        Reason.SidesDiffer -> (run?.reasonTotal ?: 0).let { pluralStringResource(R.plurals.explain_sides_differ, it, it) }
    }
}

@Composable
fun directionName(direction: Direction): String = stringResource(
    when (direction) {
        Direction.Upload -> R.string.direction_up
        Direction.Download -> R.string.direction_down
        Direction.TwoWay -> R.string.direction_both
    },
)

@Composable
fun ruleName(rule: ConflictRule): String = stringResource(
    when (rule) {
        ConflictRule.KeepBoth -> R.string.rule_both
        ConflictRule.PreferNewer -> R.string.rule_newer
        ConflictRule.PreferLocal -> R.string.phone
        ConflictRule.PreferRemote -> R.string.cloud
    },
)

/** "3:00" or "3:00 AM", as the phone is set. */
@Composable
fun timeOfDay(minutes: Int): String {
    val time = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, minutes / 60)
        set(Calendar.MINUTE, minutes % 60)
    }
    return DateFormat.getTimeFormat(LocalContext.current).format(time.time)
}

@Composable
fun interval(minutes: Int): String =
    if (minutes % 60 == 0) pluralStringResource(R.plurals.start_hours, minutes / 60, minutes / 60) else pluralStringResource(R.plurals.start_minutes, minutes, minutes)

@Composable
fun startText(draft: TaskDraft): String = when (draft.start) {
    Start.NewFiles -> stringResource(R.string.start_new_files)
    Start.Interval -> interval(draft.intervalMinutes)
    Start.Daily -> stringResource(R.string.start_daily, timeOfDay(draft.minuteOfDay))
    Start.ByHand, null -> stringResource(R.string.start_by_hand)
}

@Composable
fun conditionText(draft: TaskDraft): String {
    val wifi = stringResource(R.string.wifi)
    val charger = stringResource(R.string.charger)
    return when {
        draft.start == Start.ByHand || !draft.wifiOnly && !draft.chargingOnly -> stringResource(R.string.no_condition)
        draft.wifiOnly && draft.chargingOnly -> stringResource(R.string.and, wifi, charger)
        else -> if (draft.wifiOnly) wifi else charger
    }
}

/** A local path as people know it, without the technical start. */
fun shortPath(path: String): String = path.removePrefix("/storage/emulated/0/").removePrefix("/storage/")

/** "2 new, 1 changed" */
@Composable
fun summary(run: RunEntity): String {
    val parts = listOfNotNull(
        run.created.takeIf { it > 0 }?.let { stringResource(R.string.count_new, it) },
        run.updated.takeIf { it > 0 }?.let { stringResource(R.string.count_changed, it) },
        run.deleted.takeIf { it > 0 }?.let { stringResource(R.string.count_deleted, it) },
        run.conflicts.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.count_conflicts, it, it) },
    )
    return if (parts.isEmpty()) stringResource(R.string.count_nothing) else parts.joinToString(", ")
}

@Composable
fun kindName(change: ChangeEntity): String = stringResource(
    when (change.kind) {
        ChangeKind.Created -> R.string.kind_new
        ChangeKind.Updated -> R.string.kind_changed
        ChangeKind.Deleted -> R.string.kind_deleted
        ChangeKind.Conflict -> R.string.kind_conflict
        ChangeKind.Failed -> if (change.side == Side.Local) R.string.kind_failed_phone else R.string.kind_failed_cloud
        ChangeKind.LeftOut -> if (change.side == Side.Local) R.string.kind_left_out_phone else R.string.kind_left_out
    },
)
