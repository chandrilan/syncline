package io.github.chandrilan.syncline.rclone

import io.github.chandrilan.syncline.engine.rclone.RcloneClient
import io.github.chandrilan.syncline.engine.rclone.RcloneCommand
import io.github.chandrilan.syncline.engine.rclone.RcloneExit
import io.github.chandrilan.syncline.engine.rclone.RcloneMessage
import java.io.File
import java.io.FileOutputStream
import java.io.Writer
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.coroutineContext

/** What rclone was told and what it answered, one file per run. Only for people to read: nothing depends on it. */
class RunLogs(private val folder: File, private val limit: Long = 2_000_000, private val now: () -> Instant = Instant::now) {
    fun file(runId: Long) = File(folder, "$runId.log")

    /** @property file what the message is about, apart from its text so that a report can hide the name */
    data class Line(val time: String, val level: String, val file: String, val text: String) {
        override fun toString() = listOf(time, level.padEnd(6), if (file.isEmpty()) text else "$file: $text").filter { it.isNotBlank() }.joinToString(" ")
    }

    fun lines(runId: Long): List<Line> = file(runId).takeIf { it.exists() }?.readLines().orEmpty().map { line ->
        val parts = line.split('\t', limit = 4)
        if (parts.size == 4) Line(parts[0], parts[1], parts[2], parts[3]) else Line("", "", "", line)
    }

    fun read(runId: Long): String? = lines(runId).takeIf { it.isNotEmpty() }?.joinToString("\n")

    /** Removes the logs of runs that the history does not know any more. */
    fun keep(runIds: Collection<Long>) {
        val names = runIds.mapTo(mutableSetOf()) { file(it).name }
        folder.listFiles().orEmpty().filter { it.name !in names }.forEach { it.delete() }
    }

    /** Says which run the rclone calls of a coroutine belong to. */
    class OfRun(val id: Long) : AbstractCoroutineContextElement(OfRun) {
        companion object Key : CoroutineContext.Key<OfRun>
    }

    /** @return [client], which now also writes the log of calls that are made for a run */
    fun wrap(client: RcloneClient): RcloneClient = object : RcloneClient {
        override suspend fun run(command: RcloneCommand, onMessage: (RcloneMessage) -> Unit): RcloneExit {
            val run = coroutineContext[OfRun] ?: return client.run(command, onMessage)
            folder.mkdirs()
            val target = file(run.id)
            return target.appendWriter().use { log ->
                log.line(text = "$ rclone " + command.arguments.joinToString(" ", transform = ::quote))
                var written = target.length()
                val exit = client.run(command) { message ->
                    if (message.stats == null && written < limit) {
                        written += message.text.length + message.file.orEmpty().length + OVERHEAD
                        if (written < limit) log.line(message.level.name.uppercase(), message.file.orEmpty(), message.text) else log.line(text = "…")
                    }
                    onMessage(message)
                }
                log.line(text = "Exit ${exit.code}")
                exit
            }
        }
    }

    private fun File.appendWriter() = FileOutputStream(this, true).bufferedWriter()

    private fun Writer.line(level: String = "", file: String = "", text: String) {
        fun plain(value: String) = value.replace(BREAKS, " ")
        write(listOf(TIME.format(now().atZone(ZoneId.systemDefault())), level, plain(file), plain(text)).joinToString("\t") + "\n")
        flush()
    }

    companion object {
        private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss")
        private const val OVERHEAD = 18
        private val BREAKS = Regex("[\\t\\r\\n]+")
        private val PLAIN = Regex("[A-Za-z0-9_@%+=:,./-]+")

        /** The way a shell needs it, so that the command can be tried on a computer. */
        fun quote(argument: String) = if (PLAIN.matches(argument)) argument else "'" + argument.replace("'", "'\\''") + "'"
    }
}
