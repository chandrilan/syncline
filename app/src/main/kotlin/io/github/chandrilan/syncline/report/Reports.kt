package io.github.chandrilan.syncline.report

import android.os.Build
import android.os.PowerManager
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.rclone.RunLogs
import io.github.chandrilan.syncline.sync.options
import io.github.chandrilan.syncline.sync.toSyncTask
import io.github.chandrilan.syncline.ui.granted
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Collects what belongs in an error report. The file stays in the cache of the app until the user shares or saves it. */
class Reports(private val app: SynclineApp) {
    /** @param only the id of a task, or null for all */
    suspend fun text(only: Long?): String = withContext(Dispatchers.IO) {
        val now = Instant.now()
        val since = now.minus(7, ChronoUnit.DAYS).toEpochMilli()
        val database = app.database
        val schedules = database.schedules().all().groupBy { it.taskId }
        val tasks = database.tasks().all().filter { only == null || it.id == only }.map { task ->
            val runs = database.runs().observe(task.id).first().filter { it.startedAt >= since }.take(MOST_RUNS).reversed()
            val inspection = runCatching { app.engine.inspect(task.toSyncTask(), task.options()) }.getOrNull()
            Report.Task(
                task, schedules[task.id].orEmpty(),
                command = inspection?.let { "rclone " + it.command.arguments.joinToString(" ", transform = RunLogs::quote) },
                commonState = inspection?.common?.let { "$it, from ${inspection.from}, ${inspection.files} files" },
                runs = runs.map { run -> Report.Run(run, database.runs().changes(run.id).map { it.path }, app.runLogs.lines(run.id)) },
                events = database.events().of(task.id),
            )
        }
        Report(facts(), app.storages.config.value.storages, tasks, now, selfTest = app.selfTests.report.value?.lines().orEmpty()).text()
    }

    /** The report as a file that can be shared. */
    suspend fun write(text: String): File = withContext(Dispatchers.IO) {
        val folder = File(app.cacheDir, "reports").apply { mkdirs() }
        // Only the latest one, they are quickly made again.
        folder.listFiles().orEmpty().forEach { it.delete() }
        File(folder, "syncline-report.txt").apply { writeText(text) }
    }

    private suspend fun facts(): List<Pair<String, String>> {
        val info = app.packageManager.getPackageInfo(app.packageName, 0)
        val settings = app.settings.settings.value
        return listOf(
            "Syncline" to "${info.versionName} (${info.longVersionCode})",
            "rclone" to (app.remotes.version() ?: "does not start"),
            "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}, ${Build.SUPPORTED_ABIS.joinToString()}",
            "Allowed" to granted(app).joinToString().ifEmpty { "nothing" },
            "Power saving" to app.getSystemService(PowerManager::class.java).isPowerSaveMode.toString(),
            "Settings" to settings.toString(),
        ) + app.loginSteps.takeLast(12).map { "Connecting a Nextcloud" to it }
    }

    private companion object {
        const val MOST_RUNS = 50
    }
}
