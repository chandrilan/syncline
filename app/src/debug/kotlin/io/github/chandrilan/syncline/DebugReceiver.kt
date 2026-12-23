package io.github.chandrilan.syncline

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.ScheduleKind
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import kotlinx.coroutines.launch

/**
 * Lets app/emulator/scenario.sh set up the app from outside. A test inside the app could not do that: Android
 * force stops an app after such a test, which drops everything it had planned.
 *
 * `adb shell am broadcast -n <package>/io.github.chandrilan.syncline.DebugReceiver --es cmd dump`
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as SynclineApp
        val pending = goAsync()
        app.background.launch {
            pending.resultData = try {
                handle(app, intent)
            } catch (e: Exception) {
                "error $e"
            }
            pending.finish()
        }
    }

    private suspend fun handle(app: SynclineApp, intent: Intent): String {
        val id = intent.getLongExtra("id", 0)
        return when (intent.getStringExtra("cmd")) {
            "add" -> app.scheduler.add(
                TaskEntity(
                    name = "scenario", localPath = intent.getStringExtra("local")!!, remote = intent.getStringExtra("remote")!!,
                    remotePath = intent.getStringExtra("path")!!, direction = Direction.TwoWay,
                ),
            ).toString()
            "preview" -> app.scheduler.request(id, Trigger.Manual, preview = true).toString()
            "run" -> app.scheduler.request(id, Trigger.Manual).toString()
            "approve" -> app.scheduler.approve(id).let { "ok" }
            "daily" -> app.scheduler.save(
                ScheduleEntity(taskId = id, kind = ScheduleKind.Daily, minuteOfDay = intent.getIntExtra("minute", 0),
                    wifiOnly = intent.getBooleanExtra("wifi", false),
                    chargingOnly = intent.getBooleanExtra("charging", false)),
            ).toString()
            "selftest" -> app.selfTests.start(intent.getStringExtra("remote")!!, share = "").let { "ok" }
            // The latest run of the task.
            "latest" -> app.database.runs().latest(id)
                ?.let {
                    val side = it.reasonSide?.let { side -> "@$side" }.orEmpty()
                    "${it.id} ${it.trigger} ${it.state} ${it.reason}$side ${it.attempt} ${it.transfers}"
                } ?: "none"
            else -> "error unknown command"
        }
    }
}
