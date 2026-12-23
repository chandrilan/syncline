package io.github.chandrilan.syncline

import android.app.NotificationManager
import android.os.BatteryManager
import android.os.Environment
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.ScheduleKind
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalTime
import java.util.UUID

/** The whole app: what it plans with Android, and what Android then starts. */
@RunWith(AndroidJUnit4::class)
class BackgroundTest {
    private val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as SynclineApp
    private val scheduler = app.scheduler
    private lateinit var local: File
    private lateinit var remote: File
    private var taskId = 0L

    @Before
    fun setUp() = runBlocking {
        Phone.shell("appops set --uid ${app.packageName} MANAGE_EXTERNAL_STORAGE allow")
        Phone.shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        deleteTasks()
        val id = UUID.randomUUID()
        local = File(Environment.getExternalStorageDirectory(), "syncline-test-$id").apply { mkdirs() }
        remote = File(app.cacheDir, "remote-$id").apply { mkdirs() }
        File(app.filesDir, "rclone.conf").writeText("[cloud]\ntype = alias\nremote = ${remote.path}\n")
        File(local, "first.txt").writeText("first")
    }

    @After
    fun tidyUp() {
        runBlocking { deleteTasks() }
        local.deleteRecursively()
        remote.deleteRecursively()
    }

    private suspend fun deleteTasks() {
        for (task in app.database.tasks().all()) scheduler.delete(task)
    }

    private suspend fun addTask(watch: Boolean = false): Long {
        taskId = scheduler.add(
            TaskEntity(
                name = "test", localPath = local.path, remote = "cloud", remotePath = "sync", direction = Direction.Upload,
                watch = watch,
            ),
        )
        return taskId
    }

    private suspend fun waitFor(what: String, seconds: Int = 120, condition: (RunEntity) -> Boolean): RunEntity {
        val found = withTimeoutOrNull(seconds * 1000L) {
            var latest = app.database.runs().latest(taskId)
            while (latest == null || !condition(latest)) {
                delay(500)
                latest = app.database.runs().latest(taskId)
            }
            latest
        }
        if (found == null) fail("$what, but the latest run is ${app.database.runs().latest(taskId)}")
        return found!!
    }

    private val uploaded get() = File(remote, "sync/first.txt")

    @Test
    fun aRunStartedByHandWorks() = runBlocking {
        addTask()
        ActivityScenario.launch(MainActivity::class.java).use {
            val id = scheduler.request(taskId, Trigger.Manual)
            waitFor("expected success") { it.id == id && it.state == RunState.Succeeded }
            // From Android 14 on it is a data transfer and not work of WorkManager.
            val asWork = WorkManager.getInstance(app).getWorkInfosByTagFlow("run-$id").first()
            assertEquals(android.os.Build.VERSION.SDK_INT < 34, asWork.isNotEmpty())
            assertSuccessIsQuiet()
        }
        assertEquals("first", uploaded.readText())
    }

    private suspend fun assertSuccessIsQuiet() {
        val manager = app.getSystemService(NotificationManager::class.java)
        val told = withTimeoutOrNull(10_000) {
            var found = manager.activeNotifications.firstOrNull { it.id == taskId.toInt() }
            while (found == null) {
                delay(200)
                found = manager.activeNotifications.firstOrNull { it.id == taskId.toInt() }
            }
            found
        }
        assertNotNull("no notification about the run", told)
        val channel = manager.getNotificationChannel(told!!.notification.channelId)
        assertEquals("done", channel.id)
        assertEquals(NotificationManager.IMPORTANCE_LOW, channel.importance)
    }

    @Test
    fun aScheduleStartsItsRunAtItsTime(): Unit = runBlocking {
        addTask()
        val soon = LocalTime.now().plusMinutes(1)
        val id = scheduler.save(
            ScheduleEntity(taskId = taskId, kind = ScheduleKind.Daily, minuteOfDay = soon.hour * 60 + soon.minute),
        )

        val run = waitFor("expected the scheduled run", seconds = 240) { it.state == RunState.Succeeded }

        assertEquals(Trigger.Schedule, run.trigger)
        assertEquals("first", uploaded.readText())
        // And the next day is planned.
        withTimeoutOrNull(10_000) {
            while (app.database.schedules().get(id)!!.nextAt!! < System.currentTimeMillis() + 23 * 3_600_000) delay(200)
        }.also { assertNotNull(it) }
    }

    @Test
    fun aNewFileStartsARun() = runBlocking {
        addTask(watch = true)
        delay(2_000)

        File(local, "photo.jpg").writeText("a new photo")

        val run = waitFor("expected a run for the new file", seconds = 180) { it.state == RunState.Succeeded }
        assertEquals(Trigger.NewFiles, run.trigger)
        assertEquals("a new photo", File(remote, "sync/photo.jpg").readText())
    }

    /** A missing folder is told once and not again with every planned run. */
    @Test
    fun aProblemThatStaysIsToldOnce() = runBlocking {
        addTask()
        local.deleteRecursively()
        val told = mutableListOf<Boolean>()
        repeat(2) {
            val id = scheduler.request(taskId, Trigger.Schedule)
            waitFor("expected a problem") { it.id == id && it.reason == Reason.FolderMissing }
            delay(1_000)
            told += app.database.runs().get(id)!!.told
        }
        assertEquals(listOf(true, false), told)
    }

    /** The clock is corrected before a start that is overdue came to be, as after a night switched off. */
    @Test
    fun aChangeOfTheClockForgetsNoStart() = runBlocking {
        addTask()
        val id = scheduler.save(ScheduleEntity(taskId = taskId, kind = ScheduleKind.Interval, intervalMinutes = 600))
        val schedules = app.database.schedules()
        schedules.update(schedules.get(id)!!.copy(nextAt = System.currentTimeMillis() - 60_000))

        scheduler.planAgain()

        assertEquals(Trigger.Schedule, waitFor("expected the overdue run") { it.state == RunState.Succeeded }.trigger)
        assertTrue(schedules.get(id)!!.nextAt!! > System.currentTimeMillis())
    }

    /** As on the beta of Android 18, which sometimes sets no alarm for work that waits for a time. */
    @Test
    fun aScheduleThatAndroidForgetsIsStarted() = runBlocking {
        addTask()
        val id = scheduler.save(ScheduleEntity(taskId = taskId, kind = ScheduleKind.Interval, intervalMinutes = 600))
        val alarm = Regex("""RTC_WAKEUP #\d+: Alarm\{.*\}\s+tag=\S*GuardReceiver""")
        assertTrue("no alarm for the schedule", Phone.shell("dumpsys alarm").contains(alarm))
        val schedules = app.database.schedules()
        schedules.update(schedules.get(id)!!.copy(nextAt = System.currentTimeMillis() - 60_000))

        scheduler.check()

        assertEquals(Trigger.Schedule, waitFor("expected the overdue run") { it.state == RunState.Succeeded }.trigger)
        assertTrue(schedules.get(id)!!.nextAt!! > System.currentTimeMillis())
    }

    /** As after Android ended the app and forgot to start the run again. */
    @Test
    fun aRunThatNobodyWillStartIsStarted() = runBlocking {
        addTask()
        val owed = app.database.runs().add(
            RunEntity(taskId = taskId, trigger = Trigger.Schedule, state = RunState.Waiting, startedAt = System.currentTimeMillis()),
        )

        scheduler.check()

        waitFor("expected the owed run") { it.id == owed && it.state == RunState.Succeeded }
        assertEquals("first", uploaded.readText())
    }

    /** The run for new photos must not wait until the phone is charged at night. */
    @Test
    fun aRunThatWaitsForTheChargerHoldsUpNoOther() = runBlocking {
        addTask()
        // Unplugging alone leaves the state at "charging", which no real phone does.
        Phone.shell("dumpsys battery set status 3")
        Phone.shell("dumpsys battery unplug")
        try {
            // Android takes a moment to notice, and would start the run until then.
            val battery = app.getSystemService(BatteryManager::class.java)
            withTimeoutOrNull(30_000) { while (battery.isCharging) delay(100) }.also { assertNotNull("still charging", it) }
            delay(2_000)
            val night = scheduler.request(taskId, Trigger.Schedule, chargingOnly = true)
            delay(1_000)
            assertEquals(RunState.Waiting, app.database.runs().get(night)!!.state)
            val photos = scheduler.request(taskId, Trigger.NewFiles)
            waitFor("expected the run for new files") { it.id == photos && it.state == RunState.Succeeded }
        } finally {
            Phone.shell("dumpsys battery reset")
        }
        Unit
    }

    @Test
    fun aProblemIsLoudAndRetryWorks() = runBlocking {
        addTask()
        val manager = app.getSystemService(NotificationManager::class.java)
        ActivityScenario.launch(MainActivity::class.java).use {
            local.deleteRecursively()
            scheduler.request(taskId, Trigger.Manual)
            waitFor("expected a problem") { it.reason == Reason.FolderMissing }
            val problem = withTimeoutOrNull(10_000) {
                var found = manager.activeNotifications.firstOrNull { it.id == taskId.toInt() }
                while (found == null) {
                    delay(200)
                    found = manager.activeNotifications.firstOrNull { it.id == taskId.toInt() }
                }
                found
            }!!
            assertEquals("problems", problem.notification.channelId)

            local.mkdirs()
            File(local, "first.txt").writeText("first")
            val refused = app.database.runs().latest(taskId)!!.id
            problem.notification.actions.single().actionIntent.send()

            val retried = waitFor("expected the retry to succeed") { it.id > refused && it.state == RunState.Succeeded }
            assertEquals(Trigger.Manual, retried.trigger)
            assertTrue(uploaded.exists())
        }
    }
}
