package io.github.chandrilan.syncline.engine.rclone

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.createFile
import kotlin.io.path.exists
import kotlin.io.path.writeText
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/** Uses small shell scripts in place of rclone. */
class RcloneProcessTest {
    @TempDir
    lateinit var dir: Path

    private fun client(script: String) = RcloneProcess(
        program = dir.resolve("rclone").createFile().also {
            it.writeText("#!/bin/sh\n$script\n")
            it.toFile().setExecutable(true)
        },
        config = dir.resolve("rclone.conf"),
        tempDir = dir,
        environment = mapOf("https_proxy" to "http://proxy:1"),
        stopPatience = 500.milliseconds,
    )

    @Test
    fun `passes arguments and environment, keeps output and log apart`() = runBlocking {
        val client = client(
            """
            echo "${'$'}2"
            echo "${'$'}RCLONE_CONFIG ${'$'}TMPDIR ${'$'}https_proxy"
            echo '{"level":"notice","msg":"hello"}' >&2
            exit 7
            """.trimIndent()
        )
        val messages = mutableListOf<RcloneMessage>()
        val exit = client.run(RcloneCommand(listOf("size", "a b \$HOME;*")), messages::add)
        assertEquals(RcloneExit(7, listOf("a b \$HOME;*", "$dir/rclone.conf $dir http://proxy:1")), exit)
        assertEquals(listOf("hello"), messages.map { it.text })
    }

    @Test
    fun `large output on both streams does not block`() = runBlocking {
        val client = client("i=0; while [ \$i -lt 20000 ]; do echo line; echo '{\"msg\":\"m\"}' >&2; i=\$((i+1)); done")
        var messages = 0
        val exit = withTimeout(30.seconds) { client.run(RcloneCommand(emptyList())) { messages++ } }
        assertEquals(20_000, exit.output.size)
        assertEquals(20_000, messages)
    }

    /** Starts [script], cancels once it has logged its first line, and returns when the call is over. */
    private fun cancel(script: String) = runBlocking {
        val running = CompletableDeferred<Unit>()
        val job = launch { client(script).run(RcloneCommand(emptyList())) { running.complete(Unit) } }
        withTimeout(10.seconds) {
            running.await()
            job.cancelAndJoin()
        }
    }

    @Test
    fun `cancelling lets rclone tidy up first`() {
        // It still talks while it does so. Without a listener that would be its end.
        cancel("trap 'echo {} >&2; echo x; touch $dir/tidy; exit 0' TERM; echo '{}' >&2; while :; do sleep 0.05; done")
        assertEquals(true, dir.resolve("tidy").exists())
    }

    @Test
    fun `rclone is killed if it does not stop`() {
        cancel("trap '' TERM; echo '{}' >&2; i=0; while [ \$i -lt 100 ]; do sleep 0.05; i=\$((i+1)); done; touch $dir/survived")
        assertFalse(dir.resolve("survived").exists())
    }

    @Test
    fun `an error while reading messages stops rclone`() {
        val client = client("trap 'touch $dir/tidy; exit 0' TERM; echo '{}' >&2; while :; do sleep 0.05; done")
        assertThrows(IllegalStateException::class.java) {
            runBlocking { client.run(RcloneCommand(emptyList())) { error("x") } }
        }
        assertEquals(true, dir.resolve("tidy").exists())
    }

    @Test
    fun `a missing program is reported`() {
        val client = RcloneProcess(dir.resolve("nothing"), dir, dir)
        assertThrows(IOException::class.java) { runBlocking { client.run(RcloneCommand(emptyList())) } }
    }
}
