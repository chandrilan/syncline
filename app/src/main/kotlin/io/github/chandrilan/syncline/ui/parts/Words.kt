package io.github.chandrilan.syncline.ui.parts

import android.content.res.Resources
import android.icu.text.DisplayContext
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.state.Headline
import io.github.chandrilan.syncline.state.WaitReason
import kotlinx.coroutines.delay
import java.util.Date

/** The clock, so that pictures for tests can stand still. */
val LocalNow = staticCompositionLocalOf<() -> Long> { System::currentTimeMillis }

/** "5 min. ago", "yesterday". Kept up to date while it is on the screen. */
@Composable
fun ago(at: Long): String {
    val clock = LocalNow.current
    val now by produceState(clock(), at) {
        while (true) {
            delay(DateUtils.MINUTE_IN_MILLIS / 2)
            value = clock()
        }
    }
    if (now - at < DateUtils.MINUTE_IN_MILLIS) return stringResource(R.string.just_now)
    val locale = LocalConfiguration.current.locales[0]
    // Not DateUtils: it starts with a capital letter, as if it were a sentence.
    val format = RelativeDateTimeFormatter.getInstance(ULocale.forLocale(locale), null, RelativeDateTimeFormatter.Style.SHORT, DisplayContext.CAPITALIZATION_FOR_MIDDLE_OF_SENTENCE)
    val minutes = (now - at) / DateUtils.MINUTE_IN_MILLIS
    return when {
        minutes < 60 -> format.format(minutes.toDouble(), RelativeDateTimeFormatter.Direction.LAST, RelativeDateTimeFormatter.RelativeUnit.MINUTES)
        minutes < 24 * 60 -> format.format((minutes / 60).toDouble(), RelativeDateTimeFormatter.Direction.LAST, RelativeDateTimeFormatter.RelativeUnit.HOURS)
        else -> format.format((minutes / 24 / 60).toDouble(), RelativeDateTimeFormatter.Direction.LAST, RelativeDateTimeFormatter.RelativeUnit.DAYS)
    }
}

/** A point in time, short. Today without the date. */
@Composable
fun moment(at: Long): String {
    val context = LocalContext.current
    val now = LocalNow.current()
    val sameDay = DateUtils.formatDateTime(context, at, DATE) == DateUtils.formatDateTime(context, now, DATE)
    val time = DateFormat.getTimeFormat(context).format(Date(at))
    return if (sameDay) time else DateUtils.formatDateTime(context, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL) + ", " + time
}

private const val DATE = DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR

@Composable
fun size(bytes: Long): String = Formatter.formatShortFileSize(LocalContext.current, bytes)

@Composable
fun statusText(status: FolderStatus, long: Boolean = false): String = when (status) {
    FolderStatus.New -> stringResource(R.string.status_new)
    is FolderStatus.UpToDate -> stringResource(R.string.status_up_to_date, ago(status.at))
    is FolderStatus.Running -> listOfNotNull(progressText(status.run, long), if (long) timeLeft(status.live) else null).joinToString(" · ")
    is FolderStatus.Waiting -> stringResource(waitText(status.reason))
    is FolderStatus.NeedsYou -> stringResource(reasonTitle(status.reason))
    is FolderStatus.Conflicts -> pluralStringResource(R.plurals.status_conflicts, status.count, status.count)
    FolderStatus.Paused -> stringResource(R.string.status_paused)
    is FolderStatus.Stopped -> stringResource(R.string.status_stopped, ago(status.at))
}

@Composable
private fun progressText(run: RunEntity, long: Boolean) = when {
    run.totalTransfers == 0L -> stringResource(R.string.status_starting)
    long -> pluralStringResource(R.plurals.status_running_bytes, run.totalTransfers.toInt(), run.transfers, run.totalTransfers, size(run.bytes), size(run.totalBytes))
    run.totalBytes > 0 -> stringResource(R.string.bytes_of, size(run.bytes), size(run.totalBytes))
    else -> filesText(run)
}

@Composable
fun filesText(run: RunEntity): String = pluralStringResource(R.plurals.status_running, run.totalTransfers.toInt(), run.transfers, run.totalTransfers)

@StringRes
fun waitText(reason: WaitReason): Int = when (reason) {
    WaitReason.Android -> R.string.wait_android
    WaitReason.Wifi -> R.string.wait_wifi
    WaitReason.Charger -> R.string.wait_charger
    WaitReason.Online -> R.string.wait_online
    is WaitReason.Problem -> reasonTitle(reason.reason)
}

@StringRes
fun reasonTitle(reason: Reason): Int = when (reason) {
    Reason.AlreadyRunning -> R.string.title_already_running
    Reason.Locked -> R.string.title_locked
    Reason.NoStorageAccess -> R.string.title_no_storage_access
    Reason.FolderMissing -> R.string.title_folder_missing
    Reason.NotAFolder -> R.string.title_not_a_folder
    Reason.FolderUnreadable -> R.string.title_folder_unreadable
    Reason.FolderReadOnly -> R.string.title_folder_read_only
    Reason.FolderEmpty -> R.string.title_folder_empty
    Reason.TooManyDeletes -> R.string.title_too_many_deletes
    Reason.EverythingChanged -> R.string.title_everything_changed
    Reason.BaselineUnusable -> R.string.title_baseline_unusable
    Reason.FoldersOverlap -> R.string.title_folders_overlap
    Reason.PathsTooLong -> R.string.title_paths_too_long
    Reason.NeedsPreview -> R.string.title_needs_preview
    Reason.Network -> R.string.title_network
    Reason.LoginRejected -> R.string.title_login_rejected
    Reason.ServerChanged -> R.string.title_server_changed
    Reason.TooManyRequests -> R.string.title_too_many_requests
    Reason.LocalStorageFull -> R.string.title_local_storage_full
    Reason.RemoteStorageFull -> R.string.title_remote_storage_full
    Reason.PermissionDenied -> R.string.title_permission_denied
    Reason.ChangeTimeRejected -> R.string.title_change_time_rejected
    Reason.NameTooLong -> R.string.title_name_too_long
    Reason.FileTooLarge -> R.string.title_file_too_large
    Reason.FileAndFolder -> R.string.title_file_and_folder
    Reason.ChangedMeanwhile -> R.string.title_changed_meanwhile
    Reason.RcloneNotStarted -> R.string.title_rclone_not_started
    Reason.Other -> R.string.title_other
    Reason.SidesDiffer -> R.string.title_sides_differ
}

fun directionIcon(direction: Direction): ImageVector = when (direction) {
    Direction.Upload -> Icons.Up
    Direction.Download -> Icons.Down
    Direction.TwoWay -> Icons.Both
}

fun statusIcon(status: FolderStatus, direction: Direction): ImageVector = when (status) {
    is FolderStatus.NeedsYou, is FolderStatus.Conflicts -> Icons.Alert
    is FolderStatus.Waiting -> Icons.Clock
    FolderStatus.Paused -> Icons.Pause
    else -> directionIcon(direction)
}

/** The answer to "is everything safe?", in the app, on the widget and in the quick settings. */
fun headlineTitle(words: Resources, headline: Headline, folders: List<Folder>): String = when (headline) {
    Headline.Empty -> words.getString(R.string.home_empty)
    Headline.Safe -> words.getString(R.string.home_safe)
    Headline.Waiting -> words.getString(R.string.home_waiting)
    Headline.Paused -> words.getString(R.string.home_paused)
    Headline.NotYet -> words.getString(R.string.home_not_yet)
    is Headline.Running ->
        if (headline.count == 1) words.getString(R.string.home_running_one, folders.first { it.status is FolderStatus.Running }.task.name)
        else words.getQuantityString(R.plurals.home_running, headline.count, headline.count)
    is Headline.YourTurn ->
        if (headline.count == 1) words.getString(R.string.home_turn_one) else words.getQuantityString(R.plurals.home_turn, headline.count, headline.count)
}
