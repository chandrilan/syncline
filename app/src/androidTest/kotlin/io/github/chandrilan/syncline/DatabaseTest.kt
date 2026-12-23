package io.github.chandrilan.syncline

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.chandrilan.syncline.data.ChangeEntity
import io.github.chandrilan.syncline.data.ChangeKind
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.ScheduleKind
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.Side
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private val database = SyncDatabase.open(InstrumentationRegistry.getInstrumentation().targetContext, name = null)
    private val task = TaskEntity(name = "a", localPath = "/a", remote = "cloud", remotePath = "a", direction = Direction.Upload)

    @After
    fun close() = database.close()

    private fun run(taskId: Long) = RunEntity(taskId = taskId, trigger = Trigger.Schedule, state = RunState.Running, startedAt = 1)

    @Test
    fun keepsHistoryAndProgressAndDeletesThemWithTheTask() = runBlocking {
        val id = database.tasks().add(task)
        database.schedules().add(ScheduleEntity(taskId = id, kind = ScheduleKind.Interval, intervalMinutes = 60))
        val runId = database.runs().add(run(id))
        database.runs().progress(runId, 5, 10, 1, 2)
        database.runs().addChanges(listOf(ChangeEntity(runId, Side.Remote, "x", ChangeKind.Created)))
        assertEquals(5L, database.runs().latest(id)!!.bytes)

        database.tasks().delete(task.copy(id = id))

        assertEquals(emptyList<ScheduleEntity>(), database.schedules().all())
        assertEquals(null, database.runs().get(runId))
        assertEquals(emptyList<ChangeEntity>(), database.runs().changes(runId))
    }

    @Test
    fun runsThatTheLastProcessLeftOpenWaitAgain() = runBlocking {
        val id = database.tasks().add(task)
        val runId = database.runs().add(run(id))

        database.runs().closeLeftovers(now = 7)

        assertEquals(listOf(runId to 7L), database.runs().waiting().map { it.id to it.finishedAt })
    }

    @Test
    fun aRejectedLoginStopsAllTasksOfThatStorage() = runBlocking {
        val first = database.tasks().add(task)
        val second = database.tasks().add(task.copy(name = "b"))
        val elsewhere = database.tasks().add(task.copy(name = "c", remote = "other"))

        database.tasks().setLoginRejected("cloud", true)

        assertEquals(listOf(true, true, false), listOf(first, second, elsewhere).map { database.tasks().get(it)!!.loginRejected })
    }

    @Test
    fun keepsOnlyTheNewestRuns() = runBlocking {
        val id = database.tasks().add(task)
        val runs = List(5) { database.runs().add(run(id)) }

        database.runs().prune(id, keep = 2)

        assertEquals(listOf(null, null, null, runs[3], runs[4]), runs.map { database.runs().get(it)?.id })
    }
}
