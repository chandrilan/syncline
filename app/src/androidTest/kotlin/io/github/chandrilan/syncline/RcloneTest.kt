package io.github.chandrilan.syncline

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chandrilan.syncline.engine.RemoteFolder
import io.github.chandrilan.syncline.engine.SyncEngine
import io.github.chandrilan.syncline.engine.SyncMode
import io.github.chandrilan.syncline.engine.SyncOutcome
import io.github.chandrilan.syncline.engine.SyncTask
import io.github.chandrilan.syncline.engine.rclone.RcloneCommand
import io.github.chandrilan.syncline.rclone.AndroidProcessSignals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class RcloneTest {
    private val phone = Phone()
    private val task = SyncTask(
        phone.local.toPath(), RemoteFolder("cloud", "sync"),
        SyncMode.TwoWay(File(phone.local.parentFile, "backup").toPath(), RemoteFolder("cloud", "backup")),
    )

    @After
    fun tidyUp() = phone.delete()

    @Test
    fun runsFromTheLibraryFolder() = runBlocking {
        val exit = phone.rclone().run(RcloneCommand(listOf("version")))
        assertEquals(0, exit.code)
        assertTrue(exit.output.toString(), exit.output.first().startsWith("rclone v1."))
    }

    @Test
    fun findsTheProcessId() = runBlocking {
        val process = ProcessBuilder("sleep", "60").start()
        try {
            val pid = AndroidProcessSignals.pidOf(process)
            assertNotNull(process.toString(), pid)
            // The name is empty until the new process has loaded its program.
            val cmdline = File("/proc/$pid/cmdline")
            withTimeout(10_000) { while (cmdline.readText().isEmpty()) delay(10) }
            assertEquals("sleep", cmdline.readText().substringBefore('\u0000'))
        } finally {
            process.destroyForcibly()
        }
    }

    @Test
    fun syncsBothWays() = runBlocking {
        File(phone.local, "here.txt").writeText("from the phone")
        File(phone.remote, "sync").mkdirs()
        File(phone.remote, "sync/there.txt").writeText("from the cloud")

        val outcome = phone.engine().sync(task)

        assertTrue(outcome.toString(), outcome is SyncOutcome.Done)
        assertEquals("from the cloud", File(phone.local, "there.txt").readText())
        assertEquals("from the phone", File(phone.remote, "sync/here.txt").readText())
    }

    @Test
    fun aStoppedRunLeavesNoLock() = runBlocking {
        val content = prepareLongRun()

        stopDuringTransfer(phone.engine(SLOW))

        assertEquals(emptyList<File>(), phone.locks())
        val outcome = phone.engine().sync(task)
        assertTrue(outcome.toString(), outcome is SyncOutcome.Done)
        assertArrayEquals(content, File(phone.remote, "sync/big.bin").readBytes())
    }

    @Test
    fun aKilledRunHoldsUpNoOther() = runBlocking {
        val content = prepareLongRun()
        val killing = phone.rclone(SLOW, KillOnly(AndroidProcessSignals))

        stopDuringTransfer(SyncEngine(killing, phone.state.toPath()))

        assertEquals(1, phone.locks().size)
        // Its lock would hold for two minutes, but Android shows that its rclone is gone.
        val outcome = phone.engine().sync(task)
        assertTrue(outcome.toString(), outcome is SyncOutcome.Done)
        assertArrayEquals(content, File(phone.remote, "sync/big.bin").readBytes())
    }

    /** A common state first, then a file that takes about a minute. */
    private suspend fun prepareLongRun(): ByteArray {
        File(phone.local, "small.txt").writeText("small")
        val first = phone.engine().sync(task)
        assertTrue(first.toString(), first is SyncOutcome.Done)
        return Random(1).nextBytes(3 * 1024 * 1024).also { File(phone.local, "big.bin").writeBytes(it) }
    }

    private suspend fun stopDuringTransfer(engine: SyncEngine) = kotlinx.coroutines.coroutineScope {
        val started = CompletableDeferred<Unit>()
        val run = launch(Dispatchers.Default) {
            val outcome = engine.sync(task) { if (it.bytes > 0) started.complete(Unit) }
            started.completeExceptionally(AssertionError("The run ended too early: $outcome"))
        }
        withTimeout(30_000) { started.await() }
        run.cancelAndJoin()
    }

    private companion object {
        val SLOW = mapOf("RCLONE_BWLIMIT" to "50k")
    }
}
