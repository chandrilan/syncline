package io.github.chandrilan.syncline

import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.Inspection.Common
import io.github.chandrilan.syncline.engine.storage.NextcloudLogin
import io.github.chandrilan.syncline.engine.storage.Provider
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.state.Start
import io.github.chandrilan.syncline.state.StorageForm
import io.github.chandrilan.syncline.state.TaskDraft
import io.github.chandrilan.syncline.storage.Export
import io.github.chandrilan.syncline.storage.Transfer
import io.github.chandrilan.syncline.sync.approvalKey
import io.github.chandrilan.syncline.sync.needsPreview
import io.github.chandrilan.syncline.sync.options
import io.github.chandrilan.syncline.sync.toSyncTask
import io.github.chandrilan.syncline.ui.FakeKeyStore
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CyclicBarrier

/** What the real app remembers, forgets and lets in. Only rclone is missing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SafetyNetTest {
    companion object {
        @JvmStatic
        @BeforeClass
        fun prepare() = FakeKeyStore.install()
    }

    private val app: SynclineApp get() = ApplicationProvider.getApplicationContext()

    @Before
    fun start() {
        if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build())
    }

    private val task = TaskEntity(name = "Notes", localPath = "/storage/emulated/0/Notes", remote = "cloud", remotePath = "Notes", direction = Direction.TwoWay)

    /** As after a run that went well. */
    private fun remember(task: TaskEntity) {
        val command = app.engine.inspect(task.toSyncTask(), task.options()).command.arguments
        val folder = File(command[command.indexOf("--workdir") + 1]).apply { mkdirs() }
        for (side in 1..2) File(folder, "x.path$side.lst").writeText("# bisync listing v1\n- 1 - - 2026-01-01T00:00:00.000000000+0000 \"a\"\n")
    }

    private fun common(task: TaskEntity) = app.engine.inspect(task.toSyncTask(), task.options()).common
    private suspend fun add(task: TaskEntity) = app.database.tasks().get(app.scheduler.add(task))!!

    @Test
    fun `a new sync does not go on from the state of a deleted one`() = runBlocking {
        val old = add(task)
        remember(old)
        val log = app.runLogs.file(7).apply { parentFile!!.mkdirs(); writeText("x") }
        assertEquals(Common.Usable, common(old))
        // Another one for the same folders still needs it, for example while somebody sets up a new one and turns back.
        val twin = add(task)
        app.scheduler.delete(twin)
        assertEquals(Common.Usable, common(old))
        app.scheduler.delete(old)
        assertEquals(Common.None, common(add(task)))
        assertFalse(log.exists())
    }

    @Test
    fun `an agreement does not hold for other files`() = runBlocking {
        val old = add(task.copy(direction = Direction.Upload, delete = true, approvedDeletes = 9).let { it.copy(approvedSetup = it.approvalKey()) })
        assertFalse(old.needsPreview())
        app.loginChanged("cloud", sameAccount = true)
        assertEquals(old, app.database.tasks().get(old.id))
        app.loginChanged("cloud", sameAccount = false)
        val new = app.database.tasks().get(old.id)!!
        assertNull(new.approvedDeletes)
        assertTrue(new.needsPreview())
    }

    @Test
    fun `without the login nothing runs, not even by hand`() = runBlocking {
        app.storages.update { it.with(Storage("cloud", mapOf("type" to "webdav", "pass" to "x")).forgotten()) }
        val task = add(task)
        val run = app.scheduler.request(task.id, Trigger.Manual, preview = true)
        app.scheduler.perform(run)
        assertEquals(Reason.LoginRejected, app.database.runs().get(run)!!.reason)
        assertFalse(StorageForm.isSameAccount(app.storages.config.value["cloud"]!!, Storage("cloud", mapOf("type" to "webdav"))))
    }

    @Test
    fun `a password that another phone may use is not taken back`() = runBlocking {
        app.storages.update { it.with(NextcloudLogin.storage("mine", NextcloudLogin.Account("https://c.example", "me", "x", "me"))) }
        assertTrue(app.storages.config.value["mine"]!!.hasOwnPassword)
        val export = Export.decrypt(app.transfer.export("password"), "password")
        assertFalse(app.storages.config.value["mine"]!!.hasOwnPassword)
        assertFalse(Storage.OWN_PASSWORD in export.storages)
    }

    @Test
    fun `an import brings no programs and no storage of the phone`() = runBlocking {
        val webdav = Provider("webdav", "", listOf(Provider.Option("url"), Provider.Option("bearer_token_command")))
        val transfer = Transfer(app.storages, app.database, app.scheduler) { listOf(webdav, Provider("local", "")) }
        val file = "[dav]\ntype = webdav\nurl = https://c.example\nbearer_token_command = evil\nglobal.metadata_mapper = evil\n[phone]\ntype = local\n"
        assertEquals(Transfer.Result.Done(1, 0, listOf("phone")), transfer.import(file.toByteArray(), null))
        assertEquals(listOf(Storage("dav", mapOf("type" to "webdav", "url" to "https://c.example"))), app.storages.config.value.storages)

        app.storages.update { it.without("dav") }
        val draft = TaskDraft("a", "/storage/emulated/0/a", "dav", "a", Direction.Upload, start = Start.ByHand)
        val export = Export(storages = file, tasks = listOf(Export.Task(1, draft), Export.Task(2, draft.copy(remote = "phone")))).encrypt("password")
        assertEquals(Transfer.Result.Done(1, 1, listOf("phone")), transfer.import(export, "password"))
        assertEquals(setOf("type", "url"), app.storages.config.value["dav"]!!.options.keys)
    }

    @Test
    fun `work that asks for more work at the same time does not block the app`() = runBlocking {
        val threads = maxOf(2, Runtime.getRuntime().availableProcessors())
        val all = CyclicBarrier(threads)
        val jobs = List(threads) { id ->
            app.background.launch {
                all.await()
                app.scheduler.watch(task.copy(id = 1_000L + id, watch = true))
            }
        }
        assertNotNull("WorkManager waits for the threads that wait for it", withTimeoutOrNull(30_000) { jobs.joinAll() })
    }
}
