package io.github.chandrilan.syncline.sync

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.text.format.DateUtils
import androidx.annotation.StringRes
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Cause
import io.github.chandrilan.syncline.data.EventEntity
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.state.WaitReason
import io.github.chandrilan.syncline.ui.parts.waitText

fun phoneState(context: Context): PhoneState {
    val now = System.currentTimeMillis()
    val sinceBoot = SystemClock.elapsedRealtime()
    val activities = context.getSystemService(ActivityManager::class.java)
    val power = context.getSystemService(PowerManager::class.java)
    return PhoneState(
        bootedAt = now - sinceBoot,
        startedAt = now - (sinceBoot - Process.getStartElapsedRealtime()),
        wasForceStopped = wasForceStopped(activities),
        restricted = activities.isBackgroundRestricted || !power.isIgnoringBatteryOptimizations(context.packageName),
        savesPower = power.isPowerSaveMode,
    )
}

private fun wasForceStopped(activities: ActivityManager): Boolean {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) return activities.getHistoricalProcessStartReasons(1).firstOrNull()?.wasForceStopped() == true
    val last = activities.getHistoricalProcessExitReasons(null, 0, 1).firstOrNull() ?: return false
    // The same reason stands for swiping the app away, which ends nothing that is planned.
    return last.reason == ApplicationExitInfo.REASON_USER_REQUESTED && "remove task" !in last.description.orEmpty()
}

@StringRes
fun causeText(cause: Cause): Int = when (cause) {
    Cause.PhoneOff -> R.string.cause_phone_off
    Cause.ForceStopped -> R.string.cause_force_stopped
    Cause.Battery -> R.string.cause_battery
    Cause.PowerSaving -> R.string.cause_power_saving
    Cause.Conditions -> R.string.cause_conditions
    Cause.Unknown -> R.string.cause_unknown
}

/** "5 hours" */
fun Context.span(millis: Long): String {
    val hours = (millis / DateUtils.HOUR_IN_MILLIS).toInt()
    return if (hours < 48) resources.getQuantityString(R.plurals.span_hours, hours, hours) else resources.getQuantityString(R.plurals.span_days, hours / 24, hours / 24)
}

class LateNotes(private val context: Context, private val notifications: Notifications) : Watcher.Notes {
    override fun late(task: TaskEntity, event: EventEntity) {
        val late = context.span(event.at - (event.dueAt ?: event.at))
        notifications.note(task, context.getString(R.string.note_late, task.name, late), context.getString(causeText(event.cause ?: Cause.Unknown)))
    }

    override fun stuck(task: TaskEntity, since: Long, reason: WaitReason) =
        notifications.note(task, context.getString(R.string.note_stuck, task.name, context.span(System.currentTimeMillis() - since)), context.getString(waitText(reason)))
}
