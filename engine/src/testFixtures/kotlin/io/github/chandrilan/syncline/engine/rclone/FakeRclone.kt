package io.github.chandrilan.syncline.engine.rclone

import kotlinx.coroutines.awaitCancellation

/** Answers calls from a script instead of starting rclone, and remembers them. */
public class FakeRclone(private vararg val answers: Answer) : RcloneClient {
    /** @property hangs stays busy after the log until it is cancelled */
    public data class Answer(
        val code: Int = 0,
        val output: List<String> = emptyList(),
        val log: List<String> = emptyList(),
        val hangs: Boolean = false,
    )

    public val commands: MutableList<RcloneCommand> = mutableListOf()
    public var stopped: Int = 0
        private set

    override suspend fun run(command: RcloneCommand, onMessage: (RcloneMessage) -> Unit): RcloneExit {
        commands += command
        val answer = answers.getOrNull(commands.size - 1) ?: error("unexpected call: ${command.arguments}")
        answer.log.forEach { onMessage(RcloneMessage.parse(it)) }
        if (answer.hangs) {
            try {
                awaitCancellation()
            } finally {
                stopped++
            }
        }
        return RcloneExit(answer.code, answer.output)
    }
}
