package io.github.chandrilan.syncline.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.data.ChangeEntity
import io.github.chandrilan.syncline.data.ChangeKind
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.Conflicts
import io.github.chandrilan.syncline.engine.Inspection
import io.github.chandrilan.syncline.engine.Side
import io.github.chandrilan.syncline.engine.storage.Provider
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FilterRule
import io.github.chandrilan.syncline.state.Settings
import io.github.chandrilan.syncline.state.Start
import io.github.chandrilan.syncline.state.TaskDraft
import io.github.chandrilan.syncline.ui.folder.ConflictScreen
import io.github.chandrilan.syncline.ui.folder.DeleteScreen
import io.github.chandrilan.syncline.ui.folder.Details
import io.github.chandrilan.syncline.ui.folder.DetailsScreen
import io.github.chandrilan.syncline.ui.folder.FolderScreen
import io.github.chandrilan.syncline.ui.folder.ShownVersion
import io.github.chandrilan.syncline.ui.history.HistoryScreen
import io.github.chandrilan.syncline.ui.history.PreviewScreen
import io.github.chandrilan.syncline.ui.history.RunScreen
import io.github.chandrilan.syncline.ui.more.AboutScreen
import io.github.chandrilan.syncline.ui.more.Permission
import io.github.chandrilan.syncline.ui.more.ReportScreen
import io.github.chandrilan.syncline.ui.more.SettingsScreen
import io.github.chandrilan.syncline.ui.more.WelcomeScreen
import io.github.chandrilan.syncline.ui.setup.BrowseScreen
import io.github.chandrilan.syncline.ui.setup.EditScreen
import io.github.chandrilan.syncline.ui.setup.Filters
import io.github.chandrilan.syncline.ui.setup.RuleForm
import io.github.chandrilan.syncline.ui.setup.FolderSource
import io.github.chandrilan.syncline.ui.setup.Listing
import io.github.chandrilan.syncline.ui.setup.StorageName
import io.github.chandrilan.syncline.ui.setup.WizardScreen
import io.github.chandrilan.syncline.ui.storage.Connecting
import io.github.chandrilan.syncline.ui.storage.FormScreen
import io.github.chandrilan.syncline.ui.storage.NextcloudScreen
import io.github.chandrilan.syncline.ui.storage.StoragePage
import io.github.chandrilan.syncline.ui.storage.StoragesScreen
import io.github.chandrilan.syncline.data.Cause
import io.github.chandrilan.syncline.data.EventEntity
import io.github.chandrilan.syncline.data.EventKind
import io.github.chandrilan.syncline.engine.SelfTest
import io.github.chandrilan.syncline.engine.SelfTest.Verdict
import io.github.chandrilan.syncline.selftest.SelfTestReport
import io.github.chandrilan.syncline.state.Reliability
import io.github.chandrilan.syncline.ui.more.ReliabilityScreen
import io.github.chandrilan.syncline.ui.more.SelfTestScreen
import io.github.chandrilan.syncline.ui.more.TestableStorage
import java.nio.file.Paths
import java.time.Instant
import org.junit.Test

/** Every page below the start page. */
class PagePicturesTest : Pictures() {
    private val names = listOf(StorageName("cloud", "Meine Nextcloud"))
    private val storage = Storage("cloud", mapOf("type" to "webdav", Storage.TITLE to "Meine Nextcloud"))
    private val done = RunEntity(
        3, 2, Trigger.Schedule, state = RunState.Succeeded, startedAt = NOW - 720_000, finishedAt = NOW - 700_000, created = 2, updated = 1, deleted = 1,
    )
    private val changes = listOf(
        ChangeEntity(3, Side.Remote, "Steuer/2026/Belege.pdf", ChangeKind.Created), ChangeEntity(3, Side.Remote, "Skizze.png", ChangeKind.Created),
        ChangeEntity(3, Side.Local, "Einkauf.md", ChangeKind.Updated), ChangeEntity(3, Side.Local, "Alt.txt", ChangeKind.Deleted),
    )

    private fun folder(name: String, folder: Folder, look: Look = Look()) =
        picture("folder-$name", look) { FolderScreen(folder, "Meine Nextcloud", done, null, {}, {}, {}) }

    @Test fun folderSafe() = folder("safe", Examples.documents)
    @Test fun folderRunning() = folder("running", Examples.running)
    @Test fun folderDeletes() = folder("too-many-deletes", Examples.problem(Reason.TooManyDeletes))
    @Test fun folderDark() = folder("login-dark", Examples.problem(Reason.LoginRejected), Look(dark = true, systemColors = true))
    @Test fun folderLarge() = folder("large-type", Examples.problem(Reason.FolderEmpty), Look(fontScale = 1.8f, language = "en"))

    @Test fun run() = picture("run") { RunScreen(done, Examples.documents.task, changes, {}, {}) }
    @Test fun runLarge() = picture("run-large-type", Look(fontScale = 2f)) { RunScreen(done, Examples.documents.task, changes, {}, {}) }
    @Test fun runTablet() = picture("run-tablet", Look(size = "w800dp-h1000dp")) { RunScreen(done, Examples.documents.task, changes, {}, {}) }
    @Test fun preview() = picture("preview") { PreviewScreen(done.copy(preview = true), Examples.documents.task, changes, "Los geht’s", true, {}, {}, {}) }
    @Test fun previewRefused() = picture("preview-refused") {
        PreviewScreen(
            done.copy(preview = true, state = RunState.Blocked, reason = Reason.FolderMissing, reasonSide = Side.Remote, created = 0, updated = 0, deleted = 0),
            Examples.documents.task, emptyList(), "Los geht’s", true, {}, {}, {},
        )
    }

    @Test fun history() = picture("history") {
        val runs = listOf(
            done.copy(id = 9), done.copy(id = 8, taskId = 1, startedAt = NOW - 4_000_000, created = 48, updated = 0, deleted = 0),
            done.copy(id = 7, startedAt = NOW - 90_000_000, state = RunState.Blocked, reason = Reason.TooManyDeletes), done.copy(id = 6, taskId = 3, created = 0, updated = 0, deleted = 0),
            // Nothing changed, but something was left out, so it is not hidden.
            done.copy(id = 5, taskId = 3, startedAt = NOW - 95_000_000, created = 0, updated = 0, deleted = 0),
        )
        HistoryScreen(runs, Examples.safe.map { it.task }, null, {}, leftOut = setOf(5)) {}
    }

    @Test fun conflict() = picture("conflict") {
        fun version(side: Side, minutes: Long, text: String) =
            ShownVersion(Conflicts.Version(Paths.get("/x/Reiseplan.md.conflict1"), side, Instant.ofEpochMilli(NOW - minutes * 60_000), 2_100), text)
        ConflictScreen(
            "Reise/Reiseplan.md", listOf(version(Side.Local, 14, "Zug um 9:12\nHotel am Hafen\nMuseum am Samstag"), version(Side.Remote, 37, "Zug um 8:40\nHotel am Hafen")), 2, {}, {}, {},
        )
    }

    @Test fun details() = picture("details") {
        DetailsScreen(
            Examples.documents,
            Details("rclone bisync /storage/emulated/0/Documents cloud:Dokumente --resilient --recover", Inspection.Common.Usable, NOW - 720_000, 842, "09:16:02 INFO   Bisync successful", true),
            {}, {}, {},
        )
    }

    @Test fun delete() = picture("delete") { DeleteScreen(Examples.music, {}, {}) }

    private fun wizard(step: Int, draft: TaskDraft) = picture("wizard-${step + 1}") { WizardScreen(draft, step, names, emptyList(), {}, {}, {}, {}, {}) {} }
    private val draft = TaskDraft("", "/storage/emulated/0/Documents/Scans", "cloud", "Dokumente/Scans", Direction.Upload, delete = true, start = Start.Interval)

    @Test fun wizardFolders() = wizard(0, draft.copy(remotePath = null))
    @Test fun wizardDirection() = wizard(1, draft)
    @Test fun wizardWhen() = wizard(2, draft)
    @Test fun edit() = edit("edit", Look(size = "h1700dp"))
    @Test fun editLarge() = edit("edit-large-type", Look(size = "h1700dp", fontScale = 2f))
    private fun edit(name: String, look: Look) = picture(name, look) { EditScreen(Examples.documents, TaskDraft.of(Examples.documents), names, Examples.safe.map { it.task }, {}, {}, {}, {}, {}, {}, {}) }

    @Test fun filters() = picture("filters") {
        Column(Modifier.padding(20.dp)) { Filters(TaskDraft.DEFAULT_FILTERS + "\n+ *.{jpg,JPG,mp4,MP4}\n- *", null) {} }
    }
    @Test fun filterRule() = picture("filter-rule") { Column(Modifier.padding(24.dp)) { RuleForm(FilterRule.Wish.Skip, FilterRule.Kind.Ending, "jpg, mp4", {}, {}, {}) } }

    @Test fun browse() = picture("browse") {
        BrowseScreen("Ordner auf dem Handy", object : FolderSource {
            override val start get() = listOf("/storage/emulated/0")
            override suspend fun list(path: List<String>) = Listing.Folders(listOf("DCIM", "Documents"), listOf("Einkauf.md" to 2_100L, "Urlaubsvideo.mp4" to 310_000_000L))
            override suspend fun create(path: List<String>) = true
            override fun choose(path: List<String>) = path.joinToString("/")
            override fun title(name: String) = "Interner Speicher"
        }, {}, {})
    }

    @Test fun storages() = picture("storages") { StoragesScreen(listOf(storage), Examples.safe.map { it.task }, mapOf("cloud" to 212_000_000_000), {}, {}, {}, {}) }
    @Test fun storage() = picture("storage") { StoragePage(storage, Examples.safe.map { it.task }, Storages.Space(500_000_000_000, free = 212_000_000_000), null, {}, {}, {}, {}, {}) }
    @Test fun nextcloud() = picture("connect-nextcloud") { NextcloudScreen("cloud.example.org", Connecting.Browser, {}, {}) {} }
    @Test fun sftp() = picture("connect-sftp") {
        fun option(name: String, help: String = "", password: Boolean = false) = Provider.Option(name, help, isPassword = password)
        val provider = Provider("sftp", "SSH/SFTP", listOf(option("host"), option("user"), option("port"), option("pass", password = true), option("key_pem")))
        FormScreen(provider, mapOf("host" to "nas.local", "user" to "erika"), Connecting.Failed(Reason.LoginRejected), false, {}, {}, {})
    }

    @Test fun settings() = picture("settings", Look(size = "h1500dp")) { SettingsScreen(Settings(), setOf(Permission.Files), "0.5.0", {}, {}, {}, {}) }
    @Test fun welcome() = picture("welcome") { WelcomeScreen(setOf(Permission.Files), {}, {}, {}) }
    @Test fun about() = picture("about") { AboutScreen("0.5.0", "rclone v1.76.1", listOf("LICENSE" to "AGPL", "NOTICE" to "…"), {}, {}) }
    @Test fun report() = picture("report") { ReportScreen("Syncline error report\n\nsync-1, TwoWay\n  phone: /storage/emulated/0/folder-1", {}, {}, {}) }

    private val testable = listOf(TestableStorage("cloud", "Meine Nextcloud"))
    private fun tested(vararg verdicts: Verdict, background: Verdict? = null) = SelfTestReport(
        NOW - 600_000, "cloud", "", "0123abcd", listOf(SelfTestReport.Volume("/storage/emulated/0", false)),
        SelfTest.Check.entries.zip(verdicts.toList()) { check, verdict -> SelfTestReport.Result(0, check.name, verdict, "an upload missed a change of the same size".takeIf { verdict == Verdict.Failed }) },
        done = NOW.takeIf { verdicts.size == SelfTest.Check.entries.size }, background = background?.let { SelfTestReport.Background(NOW, NOW, it) },
    )

    @Test fun selfTestNew() = picture("self-test-new") { SelfTestScreen(null, testable, true, true, {}, {}, {}, {}, {}) }
    @Test fun selfTestRunning() = picture("self-test-running") { SelfTestScreen(tested(Verdict.Passed, Verdict.Passed), testable, true, false, {}, {}, {}, {}, {}) }
    @Test fun selfTestPassed() = picture("self-test-passed", Look(dark = true)) {
        SelfTestScreen(tested(*Array(7) { Verdict.Passed }, background = Verdict.Passed), testable, true, false, {}, {}, {}, {}, {})
    }
    @Test fun selfTestFailed() = picture("self-test-failed", Look(size = "h1100dp")) {
        SelfTestScreen(tested(Verdict.Passed, Verdict.Passed, Verdict.Failed, *Array(4) { Verdict.Passed }, background = Verdict.Passed), testable, true, false, {}, {}, {}, {}, {})
    }
    @Test fun reliability() = picture("reliability", Look(size = "h1300dp")) {
        val hour = 3_600_000L
        val events = listOf(
            EventEntity(1, 2, EventKind.Start, NOW - 200 * hour, NOW - 200 * hour), EventEntity(2, 2, EventKind.Start, NOW - 30 * hour, NOW - 35 * hour, Cause.Battery, skipped = 9),
            EventEntity(3, 2, EventKind.Start, NOW - 3 * hour, NOW - 3 * hour), EventEntity(4, 1, EventKind.Comparison, NOW - 2 * hour, files = 842),
            EventEntity(5, 1, EventKind.Wait, NOW - 60 * hour, NOW - 110 * hour, Cause.Conditions),
        )
        ReliabilityScreen(Reliability.of(events, NOW), Examples.safe.map { it.task }, true, {}, {}, {}, {})
    }
    @Test fun reliabilityDiffering() = picture("reliability-differing") {
        val events = listOf(EventEntity(1, 2, EventKind.Comparison, NOW - 7_200_000, files = 842, differing = 2, paths = "Reise/Plan.md\nSteuer.pdf"))
        ReliabilityScreen(Reliability.of(events, NOW), Examples.safe.map { it.task }, false, {}, {}, {}, {})
    }

    @Test fun main() = main("main", Look())
    @Test fun mainLarge() = main("main-large-type", Look(fontScale = 2f))
    private fun main(name: String, look: Look) = picture(name, look) { MainScreen(Tab.Folders, {}, {}) { io.github.chandrilan.syncline.ui.home.HomeScreen(Examples.safe, {}, {}, bottomSpace = it) } }
}
