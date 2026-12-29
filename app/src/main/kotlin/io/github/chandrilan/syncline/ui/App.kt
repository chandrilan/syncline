package io.github.chandrilan.syncline.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import androidx.navigation3.ui.NavDisplay
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.data.ChangeEntity
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.engine.Conflicts
import io.github.chandrilan.syncline.engine.BackupPlace
import io.github.chandrilan.syncline.engine.Problem
import io.github.chandrilan.syncline.engine.RemoteFolder
import io.github.chandrilan.syncline.engine.storage.Provider
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.rclone.RunLogs
import io.github.chandrilan.syncline.state.Fix
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.state.Reliability
import io.github.chandrilan.syncline.state.Start
import io.github.chandrilan.syncline.state.StorageForm
import io.github.chandrilan.syncline.state.TaskDraft
import io.github.chandrilan.syncline.state.conditions
import io.github.chandrilan.syncline.storage.Transfer
import io.github.chandrilan.syncline.sync.Safety
import io.github.chandrilan.syncline.sync.asReason
import io.github.chandrilan.syncline.sync.options
import io.github.chandrilan.syncline.sync.toSyncTask
import io.github.chandrilan.syncline.ui.folder.ConflictScreen
import io.github.chandrilan.syncline.ui.folder.DeleteScreen
import io.github.chandrilan.syncline.ui.folder.Details
import io.github.chandrilan.syncline.ui.folder.DetailsScreen
import io.github.chandrilan.syncline.ui.folder.FolderAction
import io.github.chandrilan.syncline.ui.folder.FolderScreen
import io.github.chandrilan.syncline.ui.folder.ShownVersion
import io.github.chandrilan.syncline.ui.history.HistoryScreen
import io.github.chandrilan.syncline.ui.history.PreviewScreen
import io.github.chandrilan.syncline.ui.history.RunScreen
import io.github.chandrilan.syncline.ui.home.HomeScreen
import io.github.chandrilan.syncline.ui.more.AboutScreen
import io.github.chandrilan.syncline.ui.more.PasswordDialog
import io.github.chandrilan.syncline.ui.more.Permission
import io.github.chandrilan.syncline.ui.more.ReliabilityScreen
import io.github.chandrilan.syncline.ui.more.ReportScreen
import io.github.chandrilan.syncline.ui.more.SelfTestScreen
import io.github.chandrilan.syncline.ui.more.SettingsAction
import io.github.chandrilan.syncline.ui.more.SettingsScreen
import io.github.chandrilan.syncline.ui.more.TestableStorage
import io.github.chandrilan.syncline.ui.more.WelcomeScreen
import io.github.chandrilan.syncline.ui.setup.BrowseScreen
import io.github.chandrilan.syncline.ui.setup.DraftSaver
import io.github.chandrilan.syncline.ui.setup.EditScreen
import io.github.chandrilan.syncline.ui.setup.NameField
import io.github.chandrilan.syncline.ui.setup.PhoneFolders
import io.github.chandrilan.syncline.ui.setup.StorageFolders
import io.github.chandrilan.syncline.ui.setup.StorageName
import io.github.chandrilan.syncline.ui.setup.WizardScreen
import io.github.chandrilan.syncline.ui.storage.Check
import io.github.chandrilan.syncline.ui.storage.Connecting
import io.github.chandrilan.syncline.ui.storage.FormScreen
import io.github.chandrilan.syncline.ui.storage.NextcloudScreen
import io.github.chandrilan.syncline.ui.storage.ProvidersScreen
import io.github.chandrilan.syncline.ui.storage.StoragePage
import io.github.chandrilan.syncline.ui.storage.StoragesScreen
import io.github.chandrilan.syncline.ui.theme.LocalMotion
import java.io.File
import java.io.IOException
import java.nio.file.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Wider than this, the tabs and a page fit side by side: tablets and unfolded phones. */
private val TWO_PANES = 840.dp

/** Where a tap outside of the app leads. */
data class Arrival(val folder: Long)

/**
 * The whole app. Reads the state and hands it to screens that know nothing of where it comes from.
 *
 * @param arrival the folder of a notification or widget that was tapped, or null
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun App(app: SynclineApp, arrival: Arrival?, onArrived: () -> Unit) {
    val context = LocalContext.current
    val actions = remember(context) { AppActions(context) }
    val folders by app.overview.folders.collectAsStateWithLifecycle(null)
    val settings by app.settings.settings.collectAsStateWithLifecycle()
    val stack = rememberNavBackStack(*(if (settings.welcomed) arrayOf(Screen.Main()) else arrayOf(Screen.Main(), Screen.Welcome)))
    val navigator = remember(stack) { Navigator(stack) }

    var allowed by remember { mutableStateOf(granted(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = granted(context)
        app.overview.lookAgain()
        onPauseOrDispose { }
    }
    // Android's own question comes at most twice, after that only its settings help.
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { yes ->
        if (yes) allowed = granted(context) else context.openPermission(Permission.Notifications, isGranted = false)
    }
    val allow = { permission: Permission ->
        if (permission == Permission.Notifications && permission !in allowed) askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        else context.openPermission(permission, permission in allowed)
    }
    LaunchedEffect(arrival) {
        if (arrival != null) {
            navigator.home(Screen.Main(), Screen.Folder(arrival.folder))
            onArrived()
        }
    }
    val known = folders ?: return Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
    LaunchedEffect(Permission.Files in allowed) {
        // They stopped because the access was missing. Now that it is back nobody should have to start them.
        if (Permission.Files in allowed) known.filter { (it.status as? FolderStatus.NeedsYou)?.reason == Reason.NoStorageAccess }.forEach { actions.sync(it.task.id) }
    }
    Feel(known, settings.vibrate)
    OfferBackupPlace(app, actions, navigator)

    val online by remember { conditions(app).map { it.online } }.collectAsStateWithLifecycle(true)
    val pages = Pages(app, context, actions, navigator, known, allowed, online, allow)
    SharedTransitionLayout {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // The welcome fills the screen, there is nothing to put beside it.
            if (maxWidth >= TWO_PANES && navigator.details.none { it == Screen.Welcome }) {
                Row {
                    Box(Modifier.weight(.45f).fillMaxHeight()) { pages.Tabs(null) }
                    VerticalDivider()
                    Box(Modifier.weight(.55f).fillMaxHeight()) {
                        val shown = navigator.details.ifEmpty { listOfNotNull(known.firstOrNull()?.let { Screen.Folder(it.task.id) }) }
                        if (shown.isEmpty()) Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface)) else pages.Stack(shown, null)
                    }
                }
                BackHandler(enabled = navigator.details.size == 1) { navigator.back() }
            } else {
                pages.Stack(stack, this@SharedTransitionLayout)
            }
        }
    }
}

/** Says once for each storage where its backups go, and lets the user change that. */
@Composable
private fun OfferBackupPlace(app: SynclineApp, actions: AppActions, go: Navigator) {
    val config by app.storages.config.collectAsStateWithLifecycle()
    val changed by app.settings.places.collectAsStateWithLifecycle()
    val open = remember(config, changed) { config.storages.firstOrNull { app.backupPlaces.isOpen(it.name) } } ?: return
    val suggestion by produceState<String?>(null, open.name) { value = app.backupPlaces.suggest(open.name) }
    val place = suggestion ?: return
    val skip: () -> Unit = { app.background.launch { app.backupPlaces.skip(open.name, place) } }
    val moves by produceState(false, open.name) { value = app.database.tasks().all().any { it.remote == open.name && it.remoteBackup != null } }
    AlertDialog(
        onDismissRequest = skip,
        title = { Text(stringResource(R.string.backup_place)) },
        text = {
            val offer = stringResource(R.string.backup_place_offer, open.title, place)
            Text(if (moves) offer + " " + stringResource(R.string.backup_place_offer_moves) else offer)
        },
        confirmButton = {
            TextButton({ app.background.launch { actions.tellMoved(app.backupPlaces.change(open.name, place)) } }) { Text(stringResource(android.R.string.ok)) }
        },
        dismissButton = {
            Row {
                TextButton(skip) { Text(stringResource(R.string.backup_place_skip)) }
                TextButton({
                    skip()
                    go.home(Screen.Main(Tab.Storages), Screen.Storage(open.name))
                }) { Text(stringResource(R.string.backup_place_change)) }
            }
        },
    )
}

/** A tap on the finger when a sync that one looks at gets done, and another one when it needs the user. */
@Composable
private fun Feel(folders: List<Folder>, on: Boolean) {
    val haptic = LocalHapticFeedback.current
    var before by remember { mutableStateOf(emptyMap<Long, FolderStatus>()) }
    LaunchedEffect(folders) {
        val now = folders.associate { it.task.id to it.status }
        for ((id, status) in now) {
            if (!on || before[id] !is FolderStatus.Running || status is FolderStatus.Running) continue
            if (status is FolderStatus.UpToDate) haptic.performHapticFeedback(HapticFeedbackType.Confirm)
            else if (status.isYourTurn) haptic.performHapticFeedback(HapticFeedbackType.Reject)
        }
        before = now
    }
}

/** Connects the screens with the app. */
private class Pages(
    private val app: SynclineApp, private val context: Context, private val actions: AppActions, private val go: Navigator, private val folders: List<Folder>,
    private val allowed: Set<Permission>, private val online: Boolean, private val allow: (Permission) -> Unit,
) {
    private fun folder(id: Long) = folders.firstOrNull { it.task.id == id }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Composable
    fun Stack(stack: List<NavKey>, sharing: SharedTransitionScope?) {
        val moves = LocalMotion.current
        val still: ContentTransform = EnterTransition.None togetherWith ExitTransition.None
        fun into(): ContentTransform = if (!moves) still else (fadeIn(SOFT) + slideInHorizontally(SLIDE) { it / 8 }) togetherWith (fadeOut(SOFT) + slideOutHorizontally(SLIDE) { -it / 12 })
        fun out(): ContentTransform = if (!moves) still else (fadeIn(SOFT) + slideInHorizontally(SLIDE) { -it / 12 }) togetherWith (fadeOut(SOFT) + slideOutHorizontally(SLIDE) { it / 8 })
        NavDisplay(
            backStack = stack, onBack = { go.back() },
            entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
            transitionSpec = { into() }, popTransitionSpec = { out() },
            predictivePopTransitionSpec = { _: Int -> out() },
            entryProvider = entryProvider {
                entry<Screen.Main>(clazzContentKey = { "main" }) { Tabs(sharing) }
                entry<Screen.Folder> { FolderPage(it.id, sharing) }
                entry<Screen.Edit> { EditPage(it.id) }
                entry<Screen.Delete> { key ->
                    folder(key.id)?.let { DeleteScreen(it, onKeep = go::back) { actions.delete(key.id); go.closeAll() } } ?: Gone()
                }
                entry<Screen.Details> { DetailsPage(it) }
                entry<Screen.Run> { RunPage(it.id) }
                entry<Screen.Preview> { PreviewPage(it) }
                entry<Screen.Conflict> { ConflictPage(it.task) }
                entry<Screen.NewSync> { WizardPage() }
                entry<Screen.Providers> { ProvidersPage() }
                entry<Screen.Connect> { ConnectPage(it) }
                entry<Screen.Storage> { StorageDetails(it.name) }
                entry<Screen.Settings> { SettingsPage() }
                entry<Screen.About> { AboutPage() }
                entry<Screen.SelfTest> { SelfTestPage() }
                entry<Screen.Reliability> { ReliabilityPage() }
                entry<Screen.Report> { ReportPage(it.task) }
                entry<Screen.Welcome> {
                    val leave = { app.settings.update { it.copy(welcomed = true) } }
                    WelcomeScreen(allowed, allow, onLater = { leave(); go.home(Screen.Main()) }) {
                        leave()
                        go.home(Screen.Main(Tab.Storages), Screen.Connect(thenNew = true))
                    }
                }
            },
        )
    }

    /** What the page was about does not exist any more. */
    @Composable
    private fun Gone() = LaunchedEffect(Unit) { go.closeAll() }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Composable
    private fun Modifier.shared(sharing: SharedTransitionScope?, id: Long): Modifier {
        if (sharing == null || !LocalMotion.current) return this
        val scope = LocalNavAnimatedContentScope.current
        return with(sharing) { this@shared.sharedBounds(rememberSharedContentState("folder $id"), scope) }
    }

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Composable
    fun Tabs(sharing: SharedTransitionScope?) {
        val config by app.storages.config.collectAsStateWithLifecycle()
        val main = go.main
        val scope = rememberCoroutineScope()
        BackHandler(enabled = main.tab != Tab.Folders && go.details.isEmpty()) { go.home(Screen.Main()) }
        MainScreen(main.tab, { go.home(Screen.Main(it)) }, ::startNew) { bottom ->
            when (main.tab) {
                Tab.Folders -> HomeScreen(
                    folders, { go.home(main, Screen.Folder(it.task.id)) }, { go.home(main, Screen.Settings) }, bottomSpace = bottom, layerModifier = { Modifier.shared(sharing, it.task.id) },
                    onAction = { folder, action ->
                        // On a tablet another folder may be open.
                        if (go.details.isNotEmpty()) go.home(main)
                        scope.launch { act(folder.task.id, action) }
                    },
                )
                Tab.History -> {
                    val runs by remember { app.database.runs().observeHistory(HISTORY) }.collectAsStateWithLifecycle(emptyList())
                    val leftOut by remember { app.database.runs().observeLeftOut() }.collectAsStateWithLifecycle(emptyList())
                    HistoryScreen(runs, folders.map { it.task }, main.history, { go.home(main.copy(history = it)) }, bottom, leftOut.toSet()) { go.open(Screen.Run(it.id)) }
                }
                Tab.Storages -> {
                    val free by produceState(emptyMap(), config) {
                        for (storage in config.storages) freeSpace(storage.name)?.let { value = value + (storage.name to it) }
                    }
                    var importing by rememberSaveable { mutableStateOf(false) }
                    StoragesScreen(
                        config.storages, folders.map { it.task }, free, { go.open(Screen.Storage(it.name)) }, { go.open(Screen.Connect(it)) }, { go.open(Screen.Providers) },
                        { importing = true }, bottom,
                    )
                    if (importing) Import { importing = false }
                }
            }
        }
    }

    private suspend fun freeSpace(name: String): Long? = ((app.remotes.space(name) as? Storages.Answer.Ok)?.value?.free)?.takeIf { it >= 0 }

    private fun startNew() {
        // The first thing a sync needs is somewhere to go.
        if (app.storages.config.value.storages.isEmpty()) go.home(Screen.Main(Tab.Storages), Screen.Connect(thenNew = true)) else go.open(Screen.NewSync)
    }

    // Folder

    @OptIn(ExperimentalSharedTransitionApi::class)
    @Composable
    private fun FolderPage(id: Long, sharing: SharedTransitionScope?) {
        val folder = folder(id) ?: return Gone()
        val config by app.storages.config.collectAsStateWithLifecycle()
        val last by remember(id) { app.database.runs().observe(id) }.collectAsStateWithLifecycle(emptyList())
        val scope = rememberCoroutineScope()
        val fix = fixer(folder)
        val onBack: (() -> Unit)? = if (go.details.isEmpty()) null else go::back
        FolderScreen(
            folder, config[folder.task.remote]?.title ?: folder.task.remote,
            last.firstOrNull { !it.preview && it.state != RunState.Running && it.state != RunState.Waiting },
            folders.firstOrNull { it.task.id == folder.task.followUp }?.task?.name, onBack,
            onAction = { scope.launch { act(id, it) } },
            onFix = { fix(it, (folder.status as? FolderStatus.NeedsYou)?.run) }, headModifier = Modifier.shared(sharing, id),
        )
    }

    private suspend fun act(id: Long, action: FolderAction) = when (action) {
        FolderAction.Sync -> actions.sync(id)
        FolderAction.Stop -> actions.stop(id)
        FolderAction.Pause -> actions.setPaused(id, true)
        FolderAction.Resume -> actions.setPaused(id, false)
        FolderAction.Solve -> go.open(Screen.Conflict(id))
        FolderAction.Preview -> go.open(Screen.Preview(id, actions.preview(id)))
        FolderAction.Edit -> go.open(Screen.Edit(id))
        FolderAction.History -> go.home(Screen.Main(Tab.History, id))
        FolderAction.Details -> go.open(Screen.Details(id))
        FolderAction.Merge -> go.open(Screen.Preview(id, actions.mergeAgain(id)))
        FolderAction.Delete -> go.open(Screen.Delete(id))
    }

    /** Carries out the solution of a problem. */
    @Composable
    private fun fixer(folder: Folder): (Fix, RunEntity?) -> Unit {
        val scope = rememberCoroutineScope()
        val id = folder.task.id
        return { fix, run ->
            when (fix) {
                Fix.Preview -> scope.launch { go.open(Screen.Preview(id, actions.preview(id))) }
                Fix.LookAtFiles -> if (run != null) go.open(Screen.Run(run.id))
                Fix.BringBack -> {
                    actions.bringBack(id)
                    go.home(screens = arrayOf(Screen.Folder(id)))
                }
                Fix.AllowDeletes, Fix.GoOn -> if (run != null) {
                    actions.allowDeletes(run.id)
                    go.home(screens = arrayOf(Screen.Folder(id)))
                }
                Fix.MergeAgain -> scope.launch { go.open(Screen.Preview(id, actions.mergeAgain(id))) }
                Fix.Retry -> if (run?.preview == true) scope.launch { go.replace(Screen.Preview(id, actions.preview(id))) } else actions.sync(id)
                Fix.Edit -> go.open(Screen.Edit(id))
                Fix.Login -> go.open(login(folder.task.remote))
                Fix.AllowAccess -> allow(Permission.Files)
                Fix.MakeRoom -> context.startActivity(Intent(StorageManager.ACTION_MANAGE_STORAGE))
                Fix.Log -> go.open(Screen.Details(id, run?.id))
                Fix.Report -> go.open(Screen.Report(id))
            }
        }
    }

    /** The page for a new login of a storage that exists. */
    private fun login(name: String): Screen.Connect {
        val storage = app.storages.config.value[name]
        val nextcloud = storage?.options?.get("vendor") == "nextcloud" && (storage.needsLogin || "/remote.php/dav/files/" in storage.options["url"].orEmpty())
        return Screen.Connect(if (nextcloud) null else storage?.type ?: "webdav", replaces = name)
    }

    @Composable
    private fun EditPage(id: Long) {
        val folder = folder(id) ?: return Gone()
        var draft by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf(TaskDraft.of(folder)) }
        var browsing by rememberSaveable { mutableStateOf(Browsing.No) }
        val scope = rememberCoroutineScope()
        if (browsing != Browsing.No) return Browse(browsing, draft, { browsing = Browsing.No }) { draft = it; browsing = Browsing.No }
        val config by app.storages.config.collectAsStateWithLifecycle()
        EditScreen(
            folder, draft, config.storages.map { StorageName(it.name, it.title) }, folders.map { it.task }, { draft = it }, { browsing = Browsing.Phone }, { browsing = Browsing.Storage },
            go::back,
            onSave = {
                scope.launch {
                    val preview = actions.save(id, draft)
                    if (preview != null) go.replace(Screen.Preview(id, preview)) else go.back()
                }
            },
            onPause = { actions.setPaused(id, !folder.task.paused); go.back() }, onDelete = { go.open(Screen.Delete(id)) },
        )
    }

    @Composable
    private fun DetailsPage(key: Screen.Details) {
        val folder = folder(key.id) ?: return Gone()
        val details by produceState<Details?>(null, key, folder.task) {
            value = withContext(Dispatchers.IO) {
                val inspection = runCatching { app.engine.inspect(folder.task.toSyncTask(), folder.task.options()) }.getOrNull()
                val run = key.run ?: app.database.runs().latest(key.id)?.id
                Details(
                    inspection?.let { "rclone " + it.command.arguments.joinToString(" ", transform = RunLogs::quote) }, inspection?.common, inspection?.from?.toEpochMilli(), inspection?.files,
                    run?.let(app.runLogs::read), Permission.Battery !in allowed,
                )
            }
        }
        DetailsScreen(
            folder, details,
            onCopy = { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(folder.task.name, it)) },
            onReport = { go.open(Screen.Report(key.id)) }, onBack = go::back,
        )
    }

    // Runs

    @Composable
    private fun changes(run: RunEntity?): List<ChangeEntity> {
        val changes by produceState(emptyList(), run?.id, run?.state) { value = run?.let { app.database.runs().changes(it.id) }.orEmpty() }
        return changes
    }

    @Composable
    private fun observed(id: Long): RunEntity? {
        val run by remember(id) { app.database.runs().observeRun(id) }.collectAsStateWithLifecycle(null)
        return run
    }

    @Composable
    private fun RunPage(id: Long) {
        val run = observed(id) ?: return
        RunScreen(run, folder(run.taskId)?.task, changes(run), go::back) { go.open(Screen.Details(run.taskId, id)) }
    }

    @Composable
    private fun PreviewPage(key: Screen.Preview) {
        val folder = folder(key.task) ?: return Gone()
        val run = observed(key.run)
        val fix = fixer(folder)
        PreviewScreen(
            run, folder.task, changes(run), stringResource(R.string.preview_agree), online, go::back,
            onAgree = {
                actions.approve(key.run)
                go.home(screens = arrayOf(Screen.Folder(key.task)))
            },
            onFix = { fix(it, run) },
        )
    }

    @Composable
    private fun ConflictPage(id: Long) {
        val folder = folder(id) ?: return Gone()
        val path = folder.conflicts.firstOrNull()
        val versions by produceState(emptyList(), folder.conflicts) {
            value = if (path == null) emptyList() else withContext(Dispatchers.IO) {
                Conflicts.versions(Paths.get(folder.task.localPath), path).map { ShownVersion(it, beginning(it)) }
            }
        }
        if (path != null && versions.isEmpty()) return Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
        ConflictScreen(path, versions, folder.conflicts.size - 1, go::back, actions::open) { keep -> path?.let { actions.solve(id, it, keep) } }
    }

    /** The first lines, if it is a text. */
    private fun beginning(version: Conflicts.Version): String? = try {
        val bytes = version.file.toFile().inputStream().use { it.readNBytes(600) }
        val text = bytes.toString(Charsets.UTF_8)
        // The last character may be cut in half.
        text.dropLast(1).takeIf { it.isNotBlank() && '\uFFFD' !in it && '\u0000' !in it }
    } catch (_: IOException) {
        null
    }

    // Setup

    private enum class Browsing { No, Phone, Storage }

    @Composable
    private fun Browse(where: Browsing, draft: TaskDraft, onBack: () -> Unit, onDone: (TaskDraft) -> Unit) {
        if (where == Browsing.Phone) {
            BrowseScreen(stringResource(R.string.folders_phone), remember { PhoneFolders(context) }, onBack) { onDone(draft.copy(localPath = it)) }
        } else {
            val shares = remember(draft.remote) { Safety.hasShares(app.storages.text(), draft.remote) }
            val config by app.storages.config.collectAsStateWithLifecycle()
            val title = config[draft.remote]?.title ?: draft.remote
            val source = remember(draft.remote) { StorageFolders(app.remotes, draft.remote, shares) }
            BrowseScreen(stringResource(R.string.folders_cloud, title), source, onBack) { onDone(draft.copy(remotePath = it)) }
        }
    }

    @Composable
    private fun WizardPage() {
        val config by app.storages.config.collectAsStateWithLifecycle()
        var draft by rememberSaveable(stateSaver = DraftSaver) { mutableStateOf(TaskDraft(remote = config.storages.firstOrNull()?.name.orEmpty())) }
        var step by rememberSaveable { mutableStateOf(0) }
        var browsing by rememberSaveable { mutableStateOf(Browsing.No) }
        // The task and its preview, once there is one.
        var stored by rememberSaveable { mutableStateOf<Pair<Long, Long>?>(null) }
        val scope = rememberCoroutineScope()
        val cameraName = stringResource(R.string.camera_name)
        if (browsing != Browsing.No) return Browse(browsing, draft, { browsing = Browsing.No }) { draft = it; browsing = Browsing.No }
        val back: () -> Unit = {
            stored?.let { actions.delete(it.first) }
            stored = null
            if (step == 0) go.back() else step -= 1
        }
        BackHandler(onBack = back)
        val now = stored
        if (step == 3 && now != null) {
            val run = observed(now.second)
            PreviewScreen(
                run, folder(now.first)?.task, changes(run), stringResource(R.string.let_us_go), online, back,
                onAgree = {
                    actions.begin(now.first, now.second, draft)
                    go.home(Screen.Main())
                },
                onFix = { fix ->
                    when (fix) {
                        Fix.Retry -> scope.launch { stored = now.first to actions.preview(now.first) }
                        Fix.AllowAccess -> allow(Permission.Files)
                        Fix.Login -> go.open(login(draft.remote))
                        Fix.Log -> go.open(Screen.Details(now.first, now.second))
                        Fix.Report -> go.open(Screen.Report(now.first))
                        Fix.MakeRoom -> context.startActivity(Intent(StorageManager.ACTION_MANAGE_STORAGE))
                        Fix.AllowDeletes, Fix.GoOn -> {
                            actions.begin(now.first, now.second, draft, allowDeletes = true)
                            go.home(Screen.Main())
                        }
                        Fix.LookAtFiles -> go.open(Screen.Run(now.second))
                        // Solved by other folders or another direction.
                        Fix.Edit, Fix.BringBack, Fix.MergeAgain, Fix.Preview -> {
                            back()
                            step = 0
                        }
                    }
                },
                extra = { NameField(draft.name) { draft = draft.copy(name = it) } },
            )
            return
        }
        WizardScreen(
            draft, minOf(step, 2), config.storages.map { StorageName(it.name, it.title) }, folders.map { it.task }, { draft = it }, { browsing = Browsing.Phone }, { browsing = Browsing.Storage },
            onCamera = if (draft.localPath != null || folders.any { it.task.localPath == CAMERA }) null else ({
                draft = draft.copy(
                    name = cameraName, localPath = CAMERA, remotePath = draft.remotePath, direction = Direction.Upload, delete = false,
                    start = Start.NewFiles,
                )
                // Only where to is still open.
                browsing = Browsing.Storage
            }),
            onBack = back,
            onLater = if (step == 0 && folders.isEmpty()) ({ go.home(Screen.Main()) }) else null,
            onNext = {
                if (step < 2) step += 1 else scope.launch {
                    draft = draft.copy(name = draft.name.ifBlank { draft.localPath.orEmpty().substringAfterLast('/') })
                    val id = actions.create(draft)
                    stored = id to actions.preview(id)
                    step = 3
                }
            },
        )
    }

    // Storages

    @Composable
    private fun providers(): List<Provider>? {
        val providers by produceState<List<Provider>?>(null) { value = withContext(Dispatchers.IO) { runCatching { app.remotes.providers() }.getOrDefault(emptyList()) } }
        return providers
    }

    @Composable
    private fun ProvidersPage() {
        val providers = providers().orEmpty().filter { it.usesCredentials && it.type !in StorageForm.TESTED }
        ProvidersScreen(providers, go::back) { go.open(Screen.Connect(it.type)) }
    }

    @Composable
    private fun ConnectPage(key: Screen.Connect) {
        val state by app.logins.state.collectAsStateWithLifecycle()
        val config by app.storages.config.collectAsStateWithLifecycle()
        val old = key.replaces?.let { config[it] }
        val scope = rememberCoroutineScope()
        var next by remember { mutableStateOf<(() -> Unit)?>(null) }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { next?.invoke(); next = null }
        LaunchedEffect(key) { if (app.logins.state.value !is Connecting.Browser) app.logins.reset() }
        val leave = { app.logins.reset(); go.back() }
        BackHandler(onBack = leave)
        LaunchedEffect(state) {
            val done = state as? Connecting.Done ?: return@LaunchedEffect
            app.logins.reset()
            if (key.replaces != null) go.back() else if (key.thenNew) go.home(Screen.Main(), Screen.NewSync) else go.home(Screen.Main(Tab.Storages), Screen.Storage(done.name))
        }
        /** Android asks before an app may talk to the home network. Finding out whether that is needed holds nothing up. */
        fun reach(host: String?, block: () -> Unit) {
            block()
            scope.launch {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CINNAMON_BUN && context.needsLocalNetwork(host) && app.logins.state.value != Connecting.Browser) {
                    next = block
                    ask.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                }
            }
        }
        if (key.type == null) {
            var address by rememberSaveable { mutableStateOf(old?.options?.get("url")?.substringBefore("/remote.php").orEmpty()) }
            NextcloudScreen(address, state, { address = it; app.logins.reset() }, leave, onLater = if (key.thenNew) ({ app.logins.reset(); go.home(Screen.Main()) }) else null) {
                reach(StorageForm.host(mapOf("url" to address))) { app.logins.nextcloud(address, key.replaces, ::browse) }
            }
            return
        }
        val provider = providers()?.firstOrNull { it.type == key.type } ?: return Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface))
        // Passwords are not among what Android stores, so they are gone if it closes the app in between.
        var values by remember { mutableStateOf(old?.let { StorageForm.values(provider, it) }.orEmpty()) }
        val other = old != null && values.isNotEmpty() && !StorageForm.isSameAccount(old, StorageForm.storage(provider, old.name, values))
        FormScreen(provider, values, state, other, { values = it }, leave) {
            reach(StorageForm.host(values)) { app.logins.form(StorageForm.storage(provider, "new", values), key.replaces) }
        }
    }

    private fun browse(address: String): Boolean = try {
        context.startActivity(Intent(Intent.ACTION_VIEW, address.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    }

    @Composable
    private fun StorageDetails(name: String) {
        val config by app.storages.config.collectAsStateWithLifecycle()
        val storage = config[name] ?: return Gone()
        var check by remember { mutableStateOf<Check?>(null) }
        val scope = rememberCoroutineScope()
        val space by produceState<Storages.Space?>(null, name) { value = (app.remotes.space(name) as? Storages.Answer.Ok)?.value }
        var choosing by rememberSaveable { mutableStateOf(false) }
        val changed by app.settings.places.collectAsStateWithLifecycle()
        val place = remember(config, changed) { app.backupPlaces.current(name).takeIf { app.backupPlaces.applies(name) } }
        if (choosing) {
            val source = remember(name) { StorageFolders(app.remotes, name, hasShares = false, showBackups = true) }
            return BrowseScreen(stringResource(R.string.backup_place), source, { choosing = false }) { parent ->
                choosing = false
                app.background.launch {
                    actions.tell(R.string.backup_place_moving)
                    actions.tellMoved(app.backupPlaces.change(name, BackupPlace.inside(parent)))
                }
            }
        }
        StoragePage(
            storage, folders.map { it.task }.filter { it.remote == name }, space, check, go::back,
            onCheck = {
                if (check != Check.Running) scope.launch {
                    check = Check.Running
                    check = when (val answer = app.remotes.list(RemoteFolder(name, ""))) {
                        is Storages.Answer.Ok -> Check.Ok
                        is Storages.Answer.Failed -> Check.Failed(answer.problem.asReason(), (answer.problem as? Problem.Other)?.message)
                    }
                }
            },
            onLogin = { go.open(login(name)) },
            onRename = { title -> app.background.launch { app.storages.update { config -> config[name]?.let { config.with(it.titled(title)) } ?: config } } },
            onRemove = {
                app.background.launch { if (!app.removeStorage(name)) actions.tell(R.string.storage_password_left) }
                go.closeAll()
            },
            backupPlace = place, onBackupPlace = { choosing = true },
        )
    }

    // Settings and more

    @Composable
    private fun version(): String = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

    @Composable
    private fun SettingsPage() {
        val settings by app.settings.settings.collectAsStateWithLifecycle()
        var importing by rememberSaveable { mutableStateOf(false) }
        var exporting by rememberSaveable { mutableStateOf(false) }
        SettingsScreen(
            settings, allowed, version(), app.settings::update, allow,
            onAction = {
                when (it) {
                    SettingsAction.SelfTest -> go.open(Screen.SelfTest)
                    SettingsAction.Reliability -> go.open(Screen.Reliability)
                    SettingsAction.Export -> exporting = true
                    SettingsAction.Import -> importing = true
                    SettingsAction.Report -> go.open(Screen.Report())
                    SettingsAction.About -> go.open(Screen.About)
                }
            },
            onBack = go::back,
        )
        if (importing) Import { importing = false }
        if (exporting) Export { exporting = false }
    }

    @Composable
    private fun SelfTestPage() {
        val report by app.selfTests.report.collectAsStateWithLifecycle()
        val config by app.storages.config.collectAsStateWithLifecycle()
        val places by produceState(emptyMap<String, String?>(), config) { value = config.storages.associate { it.name to app.selfTests.share(it.name) } }
        SelfTestScreen(
            report, config.storages.filter { it.name in places }.map { TestableStorage(it.name, it.title, places[it.name] != null) },
            Permission.Files in allowed, Permission.Battery !in allowed,
            onStart = { name -> places[name]?.let { share -> app.background.launch { app.selfTests.start(name, share) } } },
            onStop = { app.background.launch { app.selfTests.stop() } }, onPermission = allow, onReport = { go.open(Screen.Report()) }, onBack = go::back,
        )
    }

    @Composable
    private fun ReliabilityPage() {
        val reliability by remember { app.database.events().observe().map { Reliability.of(it, System.currentTimeMillis()) } }.collectAsStateWithLifecycle(null)
        ReliabilityScreen(
            reliability, folders.map { it.task }, Permission.Battery !in allowed, allow, { go.open(Screen.SelfTest) }, { go.open(Screen.Folder(it)) }, go::back,
        )
    }

    @Composable
    private fun Export(onEnd: () -> Unit) {
        val scope = rememberCoroutineScope()
        var password by remember { mutableStateOf<String?>(null) }
        var message by remember { mutableStateOf<Int?>(null) }
        val target = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
            val secret = password
            if (uri != null && secret == null) {
                // Android started the app again in between, and the password is nowhere but in memory.
                runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }
                message = R.string.export_failed
            } else if (uri == null || secret == null) onEnd() else scope.launch {
                val done = withContext(Dispatchers.Default) { write(uri, app.transfer.export(secret)) }
                message = if (done) R.string.export_done else R.string.export_failed
            }
        }
        message?.let { return Message(stringResource(it), onEnd) }
        if (password == null) PasswordDialog(stringResource(R.string.export_password), stringResource(R.string.export_password_text), isNew = true, error = null, onEnd) {
            password = it
            target.launch("syncline-export.bin")
        }
    }

    private fun write(uri: Uri, bytes: ByteArray): Boolean = try {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null
    } catch (_: IOException) {
        false
    }

    @Composable
    private fun Import(onEnd: () -> Unit) {
        val scope = rememberCoroutineScope()
        val words = LocalResources.current
        var bytes by remember { mutableStateOf<ByteArray?>(null) }
        var result by remember { mutableStateOf<Transfer.Result?>(null) }
        fun read(password: String?) = scope.launch { result = bytes?.let { withContext(Dispatchers.Default) { app.transfer.import(it, password) } } }
        val source = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri == null) onEnd() else scope.launch {
                bytes = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)?.use { it.readNBytes(MAX_IMPORT) } }.getOrNull() ?: ByteArray(0) }
                read(null)
            }
        }
        LaunchedEffect(Unit) { source.launch(arrayOf("*/*")) }
        when (val now = result) {
            null -> Unit
            Transfer.Result.Unknown -> Message(stringResource(R.string.import_no_export), onEnd)
            Transfer.Result.NeedsPassword, Transfer.Result.WrongPassword ->
                PasswordDialog(
                    stringResource(R.string.import_password), null, isNew = false, error = if (now == Transfer.Result.WrongPassword) stringResource(R.string.import_wrong) else null, onEnd,
                ) { read(it) }
            is Transfer.Result.Done -> {
                val storages = words.getQuantityString(R.plurals.count_storages, now.storages, now.storages)
                val tasks = words.getQuantityString(R.plurals.storage_folders, now.tasks, now.tasks)
                val text = when {
                    now.storages + now.tasks == 0 -> stringResource(R.string.import_nothing)
                    now.tasks == 0 -> stringResource(R.string.import_done_storages, storages)
                    else -> stringResource(R.string.import_done, storages, tasks)
                }
                Message(if (now.skipped.isEmpty()) text else text + "\n\n" + stringResource(R.string.import_skipped, now.skipped.joinToString(", ")), onEnd)
            }
        }
    }

    @Composable
    private fun Message(text: String, onEnd: () -> Unit) =
        AlertDialog(onDismissRequest = onEnd, text = { Text(text) }, confirmButton = { TextButton(onEnd) { Text(stringResource(R.string.done)) } })

    @Composable
    private fun AboutPage() {
        val rclone by produceState<String?>(null) { value = app.remotes.version() }
        val licenses = remember {
            context.assets.list("licenses").orEmpty().sorted().map { it.substringBeforeLast('.') to context.assets.open("licenses/$it").bufferedReader().use { file -> file.readText() } }
        }
        AboutScreen(version(), rclone, licenses, onCode = { browse(SOURCE) }, onBack = go::back)
    }

    @Composable
    private fun ReportPage(task: Long?) {
        val scope = rememberCoroutineScope()
        val report by produceState<Pair<File, String>?>(null) { value = app.reports.text(task).let { app.reports.write(it) to it } }
        val target = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            // Not from this page: Android may have started the app again while the user chose a place.
            if (uri != null) app.background.launch { write(uri, app.reports.text(task).toByteArray()) }
        }
        ReportScreen(
            report?.second,
            onShare = {
                val file = report?.first ?: return@ReportScreen
                val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = ClipData.newRawUri(null, uri)
                context.startActivity(Intent.createChooser(send, null))
            },
            onSave = { target.launch("syncline-report.txt") }, onBack = go::back,
        )
    }

    private companion object {
        const val HISTORY = 500
        const val MAX_IMPORT = 5_000_000
        const val CAMERA = "/storage/emulated/0/DCIM/Camera"
        const val SOURCE = "https://github.com/chandrilan/syncline"
        val SOFT = spring<Float>(stiffness = Spring.StiffnessMediumLow)
        val SLIDE = spring<IntOffset>(dampingRatio = .85f, stiffness = Spring.StiffnessMediumLow)
    }
}
