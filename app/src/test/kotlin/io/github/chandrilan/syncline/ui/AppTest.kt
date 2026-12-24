package io.github.chandrilan.syncline.ui

import android.app.NotificationManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeTimeoutException
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import io.github.chandrilan.syncline.MainActivity
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.state.TaskDraft
import io.github.chandrilan.syncline.ui.theme.Brightness
import kotlinx.coroutines.runBlocking
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowEnvironment

/** Clicks through the real app, with its database but without rclone and Android's own pages. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "en-$PHONE")
class AppTest {
    companion object {
        /** Before the app itself starts. */
        @JvmStatic
        @BeforeClass
        fun prepare() = FakeKeyStore.install()
    }

    private val app: SynclineApp get() = ApplicationProvider.getApplicationContext()

    /** Before the activity starts. */
    @get:Rule(order = 0)
    val setup = object : ExternalResource() {
        override fun before() {
            // Android does this when it starts the app.
            if (!WorkManager.isInitialized()) WorkManager.initialize(app, Configuration.Builder().build())
            ShadowEnvironment.addExternalDir("shared")
            app.settings.update { it.copy(welcomed = true, still = true) }
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun click(text: String) = compose.onAllNodesWithText(text).onFirst().performClick()
    private fun find(text: String) = compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    private fun wait(text: String) = try {
        compose.waitUntil(10_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    } catch (e: ComposeTimeoutException) {
        throw AssertionError("no \"$text\" in\n" + compose.onRoot().printToString(maxDepth = 20), e)
    }

    private fun addTask() = runBlocking {
        app.storages.update { it.with(Storage("cloud", mapOf("type" to "webdav")).titled("My cloud")) }
        app.database.tasks().add(TaskEntity(name = "Notes", localPath = "/storage/emulated/0/Notes", remote = "cloud", remotePath = "Notes", direction = Direction.Upload))
    }

    @Test
    fun `without a storage the first thing is to connect one`() {
        wait("All quiet so far")
        compose.onNodeWithContentDescription("New sync").performClick()
        wait("Connect Nextcloud")
        compose.onNodeWithText("Log in with the browser").assertIsNotEnabled()
        compose.onNodeWithContentDescription("Back").performClick()
        wait("No storage is connected yet.")
    }

    @Test
    fun `the first start can be left without any setup`() {
        compose.activityRule.scenario.close()
        app.settings.update { it.copy(welcomed = false) }
        ActivityScenario.launch(MainActivity::class.java).use {
            wait("Welcome to Syncline")
            find("Set up later")
            click("Set up later")
            wait("All quiet so far")
            assert(app.settings.settings.value.welcomed)
        }
    }

    @Test
    fun `the first storage and the first folder can wait`() {
        wait("All quiet so far")
        compose.onNodeWithContentDescription("New sync").performClick()
        wait("Connect Nextcloud")
        find("Set up later")
        click("Set up later")
        wait("All quiet so far")
        runBlocking { app.storages.update { it.with(Storage("cloud", mapOf("type" to "webdav")).titled("My cloud")) } }
        compose.onNodeWithContentDescription("New sync").performClick()
        wait("Which folders?")
        find("Set up later")
        click("Set up later")
        wait("All quiet so far")
    }

    @Test
    fun `a folder opens, can be changed and deleted`() {
        addTask()
        wait("Notes")
        click("Notes")
        wait("Sync now")
        compose.onNodeWithContentDescription("Edit").performClick()
        wait("My cloud")
        find("Delete sync")
        click("Delete sync")
        wait("Delete Notes?")
        click("Delete sync")
        wait("All quiet so far")
        runBlocking { assert(app.database.tasks().all().isEmpty()) }
    }

    @Test
    fun `holding a folder offers what can be done, and nothing speaks of it once it is deleted`() {
        addTask()
        val manager = app.getSystemService(NotificationManager::class.java)
        val task = runBlocking { app.database.tasks().all().single() }
        val run = RunEntity(taskId = task.id, trigger = Trigger.Manual, state = RunState.Blocked, startedAt = 0, reason = Reason.FolderEmpty)
        app.notifications.report(task, run, news = true)
        assert(manager.activeNotifications.size == 1)
        wait("Notes")
        compose.onAllNodesWithText("Notes").onFirst().performTouchInput { longClick() }
        wait("Preview")
        click("Delete sync")
        wait("Delete Notes?")
        click("Delete sync")
        compose.waitUntil(10_000) { manager.activeNotifications.isEmpty() }
    }

    @Test
    fun `a new sync starts although its preview was refused, if the user wants the deletions`() = runBlocking {
        addTask()
        val task = app.database.tasks().all().single().copy(delete = true, paused = true).also { app.database.tasks().update(it) }
        val preview = app.database.runs().add(
            RunEntity(taskId = task.id, trigger = Trigger.Manual, preview = true, state = RunState.Blocked, startedAt = 0, reason = Reason.TooManyDeletes, reasonDeletes = 20),
        )
        AppActions(app).begin(task.id, preview, TaskDraft.of(Folder(task, emptyList(), FolderStatus.New)), allowDeletes = true)
        compose.waitUntil(10_000) { runBlocking { app.database.tasks().get(task.id)!!.let { it.approvedDeletes == 20 && !it.paused } } }
    }

    @Test
    fun `the way through a new sync`() {
        addTask()
        wait("Notes")
        compose.onNodeWithContentDescription("New sync").performClick()
        wait("Which folders?")
        compose.onNodeWithText("Next").assertIsNotEnabled()
        click("On the phone")
        // Robolectric has no storage to look into.
        wait("There are no more folders here.")
    }

    @Test
    fun `a screen reader hears whether something is open, and of the start page only the headline`() {
        addTask()
        wait("Notes")
        val speaksUp = SemanticsMatcher.keyIsDefined(SemanticsProperties.LiveRegion)
        compose.onNode(speaksUp).assertTextEquals("Not everything is copied yet")
        click("Notes")
        wait("Sync now")
        find("Advanced")
        val advanced = compose.onNodeWithText("Advanced")
        advanced.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ToggleableState))
        advanced.performSemanticsAction(SemanticsActions.Expand)
        find("Delete limit")
        find("Advanced")
        advanced.performSemanticsAction(SemanticsActions.Collapse)
        compose.waitUntil { compose.onAllNodesWithText("Delete limit").fetchSemanticsNodes().isEmpty() }
    }

    @Test
    fun `settings are kept`() {
        wait("All quiet so far")
        compose.onNodeWithContentDescription("Settings").performClick()
        wait("Appearance")
        click("Dark")
        compose.waitForIdle()
        assert(app.settings.settings.value.brightness == Brightness.Dark)
        find("About Syncline")
        compose.onNodeWithText("About Syncline").assertIsDisplayed().performClick()
        wait("Licenses")
        compose.onNodeWithText("Source code").assertIsEnabled()
    }

    @Test
    @Config(qualifiers = "en-w1000dp-h800dp")
    fun `a tablet shows folders and a page side by side`() {
        addTask()
        wait("Sync now")
        compose.onNodeWithText("Folders").assertIsDisplayed()
        click("History")
        wait("No sync has run yet.")
        compose.onNodeWithText("Sync now").assertIsDisplayed()
    }
}
