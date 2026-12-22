package io.github.chandrilan.syncline

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.sync.Safety
import io.github.chandrilan.syncline.sync.SyncRunner
import io.github.chandrilan.syncline.sync.approvalKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The safety net, from the stored task to the stored history. */
@RunWith(AndroidJUnit4::class)
class SyncRunnerTest {
    private val phone = Phone()
    private val database = SyncDatabase.open(phone.context, name = null)
    private val runner = SyncRunner(database, phone.engine())
    private var taskId = 0L

    @Before
    fun addTask() = runBlocking {
        val task = TaskEntity(
            name = "test", localPath = phone.local.path, remote = "cloud", remotePath = "sync", direction = Direction.TwoWay,
        )
        taskId = database.tasks().add(task)
        database.tasks().update(Safety.withBackups(task.copy(id = taskId), "key"))
        repeat(8) { File(phone.local, "file $it").writeText("content $it") }
    }

    @After
    fun tidyUp() {
        database.close()
        phone.delete()
    }

    private suspend fun run(preview: Boolean = false, trigger: Trigger = Trigger.Manual): RunEntity {
        val setup = database.tasks().get(taskId)!!.approvalKey().takeIf { preview }
        val id = database.runs().add(
            RunEntity(taskId = taskId, trigger = trigger, preview = preview, setup = setup, state = RunState.Waiting, startedAt = 0),
        )
        return runner.execute(id)!!.run
    }

    private suspend fun approve() {
        val task = database.tasks().get(taskId)!!
        database.tasks().update(task.copy(approvedSetup = task.approvalKey()))
    }

    private fun remoteFiles() = File(phone.remote, "sync").list().orEmpty().toSet()

    @Test
    fun theFirstSyncNeedsAPreview() = runBlocking {
        assertEquals(Reason.NeedsPreview, run().reason)
        assertEquals(emptySet<String>(), remoteFiles())

        val preview = run(preview = true)
        assertEquals(preview.toString(), RunState.Succeeded, preview.state)
        assertEquals(8, preview.created)
        assertEquals(emptySet<String>(), remoteFiles())

        approve()
        val first = run()
        assertEquals(first.toString(), RunState.Succeeded, first.state)
        assertEquals(8, remoteFiles().size)
        assertEquals(8, database.runs().changes(first.id).size)
    }

    @Test
    fun manyDeletionsStopTheRunUntilTheUserAgrees() = runBlocking {
        approve()
        run()
        for (i in 0 until 5) File(phone.local, "file $i").delete()

        val refused = run()

        assertEquals(refused.toString(), Reason.TooManyDeletes, refused.reason)
        assertEquals(5, refused.reasonDeletes)
        assertEquals(8, remoteFiles().size)

        database.tasks().update(database.tasks().get(taskId)!!.copy(approvedDeletes = 5))
        val agreed = run()
        assertEquals(agreed.toString(), RunState.Succeeded, agreed.state)
        assertEquals(3, remoteFiles().size)
        assertNull(database.tasks().get(taskId)!!.approvedDeletes)
        // What was deleted is still there.
        val backups = File(phone.remote, ".syncline-backup").walk().filter { it.isFile }.map { it.name }.toSet()
        assertEquals((0 until 5).map { "file $it" }.toSet(), backups)
    }

    /** A run that wrongly counts as running would block every start by hand. */
    @Test
    fun aRunThatIsStoppedAtAnyMomentIsNotLeftRunning() = runBlocking {
        approve()
        for (i in 0 until 25) {
            File(phone.local, "file 0").writeText("version ${"x".repeat(i)}")
            val id = database.runs().add(RunEntity(taskId = taskId, trigger = Trigger.Manual, state = RunState.Waiting, startedAt = 0))
            val job = launch(Dispatchers.Default) { runner.execute(id) }
            delay(i * 20L)
            job.cancelAndJoin()
            assertTrue("after ${i * 20} ms", database.runs().get(id)!!.state != RunState.Running)
        }
    }

    /** Android starts work again as soon as its conditions are back, even if rclone is still tidying up. */
    @Test
    fun aRunStartedAgainWhileItStopsIsNotLost() = runBlocking {
        approve()
        val id = database.runs().add(RunEntity(taskId = taskId, trigger = Trigger.Schedule, state = RunState.Waiting, startedAt = 0))
        val first = launch(Dispatchers.Default) { runner.execute(id) }
        while (database.runs().get(id)!!.state == RunState.Waiting) delay(1)
        first.cancel()
        runner.execute(id)
        assertEquals(RunState.Succeeded, database.runs().get(id)!!.state)
    }

    @Test
    fun nothingRunsByItselfAfterARejectedLogin() = runBlocking {
        approve()
        database.tasks().setLoginRejected("cloud", true)

        val scheduled = run(trigger = Trigger.Schedule)

        assertEquals(Reason.LoginRejected, scheduled.reason)
        assertEquals(emptySet<String>(), remoteFiles())
        // By hand it may be tried again, and success lifts the stop.
        assertTrue(run().state == RunState.Succeeded)
        assertEquals(false, database.tasks().get(taskId)!!.loginRejected)
    }
}
