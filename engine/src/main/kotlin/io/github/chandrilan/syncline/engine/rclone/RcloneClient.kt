package io.github.chandrilan.syncline.engine.rclone

/** The only way to rclone. [RcloneProcess] runs the real program, tests use a fake. */
public interface RcloneClient {
    /**
     * Runs one rclone process and returns when it has ended. Cancelling the coroutine asks rclone to stop
     * and only returns once the process is gone.
     *
     * @param onMessage called for every log message, in order, from a background thread
     * @throws java.io.IOException if the program cannot be started
     */
    public suspend fun run(command: RcloneCommand, onMessage: (RcloneMessage) -> Unit = {}): RcloneExit
}

/** The arguments of one rclone call. Never contains a password: arguments are visible to other programs. */
public data class RcloneCommand(val arguments: List<String>)

/** How a call ended. [output] are the lines on standard output; log messages are not part of it. */
public data class RcloneExit(val code: Int, val output: List<String> = emptyList()) {
    val ok: Boolean get() = code == 0
}
