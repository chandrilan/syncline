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

    fun read(runId: Long): String? = file(runId).takeIf { it.exists() }?.readText()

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
                log.line("$ rclone " + command.arguments.joinToString(" ", transform = ::quote))
                var written = target.length()
                val exit = client.run(command) { message ->
                    if (message.stats == null && written < limit) {
                        val text = listOfNotNull(message.level.name.uppercase().padEnd(6), message.file?.let { "$it:" }, message.text).joinToString(" ")
                        written += text.length + TIME_LENGTH
                        log.line(if (written < limit) text else "…")
                    }
                    onMessage(message)
                }
                log.line("Exit ${exit.code}")
                exit
            }
        }
    }

    private fun File.appendWriter() = FileOutputStream(this, true).bufferedWriter()

    private fun Writer.line(text: String) {
        write(TIME.format(now().atZone(ZoneId.systemDefault())) + " " + text + "\n")
        flush()
    }

    companion object {
        private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss")
        private const val TIME_LENGTH = 10
        private val PLAIN = Regex("[A-Za-z0-9_@%+=:,./-]+")

        /** The way a shell needs it, so that the command can be tried on a computer. */
        fun quote(argument: String) = if (PLAIN.matches(argument)) argument else "'" + argument.replace("'", "'\\''") + "'"
    }
}
