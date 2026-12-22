package io.github.chandrilan.syncline.engine.rclone

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Runs the real rclone program.
 *
 * @param tempDir must be writable. Without it Go writes to `/data/local/tmp`, which Android forbids.
 * @param environment further variables, for example a proxy
 * @param stopPatience how long rclone may clean up after a stop request before it is killed
 * @param kill ends the process at once. Replaceable because Android's own version may only ask politely.
 */
public class RcloneProcess(
    private val program: Path,
    private val config: Path,
    private val tempDir: Path,
    private val environment: Map<String, String> = emptyMap(),
    private val stopPatience: Duration = 10.seconds,
    private val kill: (Process) -> Unit = { it.destroyForcibly() },
) : RcloneClient {

    override suspend fun run(command: RcloneCommand, onMessage: (RcloneMessage) -> Unit): RcloneExit =
        withContext(Dispatchers.IO) {
            val process = start(command)
            coroutineScope {
                // Both streams need a reader, or rclone blocks once a pipe is full.
                val output = async { process.inputStream.bufferedReader().readLines() }
                val log = async {
                    process.errorStream.bufferedReader().forEachLine { line ->
                        if (line.isNotBlank()) onMessage(RcloneMessage.parse(line))
                    }
                }
                try {
                    log.await()
                    val lines = output.await()
                    RcloneExit(runInterruptible { process.waitFor() }, lines)
                } catch (e: Throwable) {
                    // Cancelled, or onMessage failed. The readers above only end when the process does.
                    withContext(NonCancellable) { stop(process) }
                    throw e
                }
            }
        }

    private fun start(command: RcloneCommand): Process =
        ProcessBuilder(listOf(program.toString()) + command.arguments).apply {
            environment().apply {
                // Every option of rclone can also come from a variable. Only ours may count.
                keys.removeAll { it.startsWith("RCLONE_") }
                put("RCLONE_CONFIG", config.toString())
                put("TMPDIR", tempDir.toString())
                putAll(environment)
            }
        }.start().also { it.outputStream.close() }

    /** Killing rclone leaves locks and half written lists behind, so it first gets the chance to tidy up. */
    private fun stop(process: Process) {
        if (!process.isAlive) return
        process.destroy()
        if (!process.waitFor(stopPatience.inWholeMilliseconds, TimeUnit.MILLISECONDS)) {
            kill(process)
            process.waitFor()
        }
    }
}
