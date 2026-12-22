package io.github.chandrilan.syncline.report

import io.github.chandrilan.syncline.data.EventEntity
import io.github.chandrilan.syncline.data.EventKind
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.ScheduleKind
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.rclone.RunLogs
import io.github.chandrilan.syncline.state.StorageForm
import java.net.URI
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Everything one needs to find an error, as a text that the user can read before anyone else does. In English,
 * because it is made for a public list of errors. Nothing here sends it anywhere.
 */
class Report(
    /** Versions, permissions and settings: technical words and values only, they are not redacted. */
    private val facts: List<Pair<String, String>>,
    private val storages: List<Storage>,
    private val tasks: List<Task>,
    private val now: Instant,
    private val zone: ZoneId = ZoneId.systemDefault(),
    /** What the latest self-test found: our own words, and a text that is redacted. */
    private val selfTest: List<Pair<String, String>> = emptyList(),
) {
    class Task(val task: TaskEntity, val schedules: List<ScheduleEntity>, val command: String?, val commonState: String?, val runs: List<Run>, val events: List<EventEntity> = emptyList())

    /** @property files every file that the run touched */
    class Run(val run: RunEntity, val files: List<String>, val log: List<RunLogs.Line>)

    private val redactor = Redactor()
    private val out = StringBuilder()

    fun text(): String {
        learn()
        line("Syncline error report, " + time(now.toEpochMilli()))
        line("Names, servers and users are replaced. The same name always has the same placeholder.")
        line()
        for ((name, value) in facts) line("$name: $value")
        storages.forEach(::storage)
        tasks.forEach(::task)
        if (selfTest.isNotEmpty()) {
            line()
            line("Self-test")
            for ((what, detail) in selfTest) line("  $what" + if (detail.isEmpty()) "" else ", " + redactor.text(detail))
        }
        return out.toString()
    }

    /** Whatever has a name should be known before the first line is written, or a word would get two placeholders. */
    private fun learn() = with(redactor) {
        for (storage in storages) {
            name(Redactor.Kind.Storage, storage.name)
            if (storage.title != storage.name) known(storage.title, name(Redactor.Kind.Storage, storage.name))
            StorageForm.host(storage.options)?.let { name(Redactor.Kind.Server, it) }
            for (key in listOf("user", "username", "account", "access_key_id")) storage.options[key]?.takeIf { it.isNotEmpty() }?.let { name(Redactor.Kind.User, it) }
            // The folder of a Nextcloud user, which is not always the login.
            storage.options["url"]?.trimEnd('/')?.let { url -> runCatching { URI(url).path }.getOrNull()?.substringAfterLast('/')?.takeIf { it.isNotEmpty() } }?.let { name(Redactor.Kind.User, it) }
        }
        for (item in tasks) {
            path(item.task.localPath, isFolder = true)
            path(item.task.remotePath, isFolder = true)
            for (event in item.events) event.paths.lines().filter { it.isNotEmpty() }.forEach { path(it) }
            for (run in item.runs) {
                run.files.forEach { path(it) }
                run.log.forEach { if (it.file.isNotEmpty()) path(it.file) }
            }
        }
        for (item in tasks) name(Redactor.Kind.Sync, item.task.name)
    }

    private fun storage(storage: Storage) {
        line()
        val options = storage.options.filterKeys { it in SHOWN }.map { (key, value) -> "$key $value" }
        line((listOf(redactor.name(Redactor.Kind.Storage, storage.name), "type ${storage.type}") + options).joinToString(", ") { redactor.text(it) })
        line("  set options: " + storage.options.keys.filter { it != Storage.TITLE }.joinToString(", "))
    }

    private fun task(item: Task) {
        val task = item.task
        line()
        line("Sync ${redactor.name(Redactor.Kind.Sync, task.name)} (${task.id}), ${task.direction}${if (task.delete) ", deletes" else ""}${if (task.paused) ", paused" else ""}")
        line("  phone: " + redactor.path(task.localPath, isFolder = true))
        line("  cloud: " + redactor.name(Redactor.Kind.Storage, task.remote) + ":" + redactor.path(task.remotePath, isFolder = true))
        line("  conflicts ${task.conflicts}, delete limit ${task.maxDeletePercent} %, backups phone ${task.localBackup != null} cloud ${task.remoteBackup != null}, preview agreed ${task.approvedSetup != null}")
        if (task.loginRejected) line("  login rejected, nothing starts by itself")
        for (filter in task.filters.lines().filter { it.isNotBlank() }) line("  filter: " + redactor.text(filter))
        if (task.watch) line("  starts with new files, wifi only ${task.watchWifiOnly}, charging only ${task.watchChargingOnly}")
        for (schedule in item.schedules) {
            val every = if (schedule.kind == ScheduleKind.Daily) "daily at %02d:%02d".format(schedule.minuteOfDay / 60, schedule.minuteOfDay % 60) else "every ${schedule.intervalMinutes} minutes"
            val next = schedule.nextAt?.let { time(it) + if (it < now.toEpochMilli()) ", overdue" else "" } ?: "none"
            line("  starts $every, wifi only ${schedule.wifiOnly}, charging only ${schedule.chargingOnly}, enabled ${schedule.enabled}, next $next")
        }
        item.commonState?.let { line("  last common state: $it") }
        item.command?.let { line("  command: " + redactor.text(it)) }
        val starts = item.events.filter { it.kind == EventKind.Start }
        line("  reliability: ${starts.count { it.cause == null }} of ${starts.size} starts in time, ${item.events.count { it.kind == EventKind.Comparison }} comparisons")
        for (event in item.events.filter { it.cause != null || it.differing > 0 || it.kind == EventKind.Stuck }) event(event)
        for (run in item.runs) run(run)
    }

    private fun event(event: EventEntity) {
        val more = listOfNotNull(
            event.dueAt?.let { "due " + time(it) }, event.cause, "${event.skipped} skipped".takeIf { event.skipped > 0 },
            "${event.differing} of ${event.files} files differ".takeIf { event.kind == EventKind.Comparison },
        )
        line("    ${time(event.at)} ${event.kind}, ${more.joinToString(", ")}")
        for (path in event.paths.lines().filter { it.isNotEmpty() }) line("      " + redactor.path(path))
    }

    private fun run(item: Run) {
        val run = item.run
        line()
        val what = listOfNotNull(run.trigger, "preview".takeIf { run.preview }, run.state, run.reason, run.reasonSide).joinToString(", ")
        line("  Run ${run.id}: ${time(run.startedAt)} to ${run.finishedAt?.let(::time) ?: "?"}, $what")
        line("    ${run.created} new, ${run.updated} changed, ${run.deleted} deleted, ${run.conflicts} conflicts, attempt ${run.attempt}, wifi only ${run.wifiOnly}, charging only ${run.chargingOnly}")
        if (run.reasonDeletes != null) line("    would delete ${run.reasonDeletes} of ${run.reasonTotal}")
        run.message?.let { line("    message: " + redactor.text(it)) }
        val skipped = item.log.size - MOST_LINES
        if (skipped > 0) line("    … $skipped lines left out")
        for (entry in item.log.takeLast(MOST_LINES)) {
            val file = if (entry.file.isEmpty()) "" else redactor.path(entry.file) + ": "
            line("    ${entry.time} ${entry.level.padEnd(6)} $file${redactor.text(entry.text)}")
        }
    }

    private fun time(at: Long) = TIME.format(Instant.ofEpochMilli(at).atZone(zone))

    private fun line(text: String = "") {
        out.append(text.replace('\n', ' ')).append('\n')
    }

    companion object {
        private const val MOST_LINES = 1_000
        private val TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        /** Options of a storage that matter for errors and are always one of a few words. */
        private val SHOWN = setOf("vendor", "provider", "shell_type", "disable_hashcheck", "chunk_size", "nextcloud_chunk_size")
    }
}
