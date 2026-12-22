package io.github.chandrilan.syncline

import android.app.Application
import android.content.Context
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import io.github.chandrilan.syncline.data.Cause
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.EventEntity
import io.github.chandrilan.syncline.data.EventKind
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.ScheduleKind
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.SyncEngine
import io.github.chandrilan.syncline.engine.rclone.RcloneClient
import io.github.chandrilan.syncline.engine.rclone.RcloneCommand
import io.github.chandrilan.syncline.engine.rclone.RcloneExit
import io.github.chandrilan.syncline.engine.rclone.RcloneMessage
import io.github.chandrilan.syncline.state.Conditions
import io.github.chandrilan.syncline.state.WaitReason
import io.github.chandrilan.syncline.sync.PhoneState
import io.github.chandrilan.syncline.sync.SyncRunner
import io.github.chandrilan.syncline.sync.Watcher
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** With a real database, but an rclone that answers from a list. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class WatcherTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val database = SyncDatabase.open(context, name = null)
    private val hour = 3_600_000L
    private var now = 1_000 * 24 * hour
    private val told = mutableListOf<String>()
    private val notes = object : Watcher.Notes {
        override fun late(task: TaskEntity, event: EventEntity) {
            told += "late ${event.cause}"
        }

        override fun stuck(task: TaskEntity, since: Long, reason: WaitReason) {
            told += "stuck $reason"
        }
    }
    private val phone = PhoneState(0, 0, wasForceStopped = false, restricted = true, savesPower = false)
    private val watcher = Watcher(database, { phone }, { Conditions(unmetered = false) }, notes) { now }

    /** What the comparisons find, one after the other. */
    private val answers = ArrayDeque<List<String>>()
    private val commands = mutableListOf<RcloneCommand>()
    private val rclone = object : RcloneClient {
        override suspend fun run(command: RcloneCommand, onMessage: (RcloneMessage) -> Unit): RcloneExit {
            commands += command
            return RcloneExit(0, if ("--dry-run" in command.arguments) answers.removeFirst() else emptyList())
        }
    }
    private var taskId = 0L

    @Before
    fun addTask() = runBlocking {
        folder.root.resolve("a").writeText("x")
        taskId = database.tasks().add(TaskEntity(name = "Notes", localPath = folder.root.path, remote = "cloud", remotePath = "Notes", direction = Direction.Upload))
    }

    @After
    fun close() = database.close()

    private suspend fun run(): RunEntity {
        // Later than the files, which the comparison would otherwise excuse.
        now = maxOf(now, System.currentTimeMillis() + 5 * hour)
        val runner = SyncRunner(database, SyncEngine(rclone, folder.root.resolve("state").toPath()), watcher = watcher) { now }
        val id = database.runs().add(RunEntity(taskId = taskId, trigger = Trigger.Schedule, state = RunState.Waiting, startedAt = now))
        return runner.execute(id)!!.run
    }

    @Test
    fun `compares both sides once a day`() = runBlocking {
        answers += listOf("= a", "= b")
        assertEquals(RunState.Succeeded, run().state)
        assertEquals(2, commands.size)
        now += hour
        run()
        assertEquals(3, commands.size)
        now += 24 * hour
        answers += listOf("= a")
        run()
        assertEquals(5, commands.size)
        assertEquals(listOf(2 to 0, 1 to 0), database.events().of(taskId).map { it.files to it.differing })
    }

    @Test
    fun `what came in between is no problem`() = runBlocking {
        answers += listOf("= a", "+ new")
        answers += listOf("= a", "= new", "+ even newer")
        assertEquals(RunState.Succeeded, run().state)
        assertEquals(0, database.events().of(taskId).single().differing)
        // Run, comparison, run, comparison.
        assertEquals(4, commands.size)
    }

    @Test
    fun `what still differs after a second run is a problem until it is gone`() = runBlocking {
        repeat(2) { answers += listOf("= a", "* b") }
        val bad = run()
        assertEquals(Triple(RunState.Failed, Reason.SidesDiffer, 1), Triple(bad.state, bad.reason, bad.reasonTotal))
        assertEquals("b", database.events().of(taskId).single().paths)
        now += hour
        answers += listOf("= a", "= b")
        assertEquals(RunState.Succeeded, run().state)
    }

    @Test
    fun `tells of a late start, but not all the time`() = runBlocking {
        val schedule = ScheduleEntity(taskId = taskId, kind = ScheduleKind.Daily)
        watcher.due(schedule.copy(nextAt = now - 1_000))
        watcher.due(schedule.copy(nextAt = now - 5 * hour))
        now += 2 * hour
        watcher.due(schedule.copy(nextAt = now - 5 * hour))
        assertEquals(listOf("late Battery"), told)
        assertEquals(listOf(null, Cause.Battery, Cause.Battery), database.events().of(taskId).map { it.cause })
    }

    @Test
    fun `tells of a run that waits for days`() = runBlocking {
        database.runs().add(RunEntity(taskId = taskId, trigger = Trigger.NewFiles, state = RunState.Waiting, startedAt = now, wifiOnly = true))
        now += 48 * hour
        watcher.lookAround()
        assertEquals(emptyList<String>(), told)
        now += 48 * hour
        watcher.lookAround()
        watcher.lookAround()
        assertEquals(listOf("stuck Wifi"), told)
        assertEquals(EventKind.Stuck, database.events().of(taskId).single().kind)
    }

    /** Room itself refuses to open the database if the result is not exactly what it expects. */
    @Test
    fun `a database of the version before is kept`() {
        val file = context.getDatabasePath("old.db").apply { parentFile!!.mkdirs() }
        val new = SyncDatabase.open(context, "old.db")
        runBlocking { new.tasks().add(TaskEntity(name = "Kept", localPath = "/a", remote = "cloud", remotePath = "a", direction = Direction.Upload)) }
        new.close()
        // Back to version 1, which was the same without the events.
        val connection = AndroidSQLiteDriver().open(file.path)
        connection.execSQL("DROP TABLE event")
        connection.execSQL("DROP TABLE room_master_table")
        connection.execSQL("PRAGMA user_version = 1")
        connection.close()

        val database = SyncDatabase.open(context, "old.db")
        runBlocking {
            val task = database.tasks().all().single()
            assertEquals("Kept", task.name)
            database.events().add(EventEntity(taskId = task.id, kind = EventKind.Start, at = 1))
            database.tasks().delete(task)
            assertEquals(emptyList<EventEntity>(), database.events().of(task.id))
        }
        database.close()
    }
}
