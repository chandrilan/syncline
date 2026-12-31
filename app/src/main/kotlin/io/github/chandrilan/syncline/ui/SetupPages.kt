package io.github.chandrilan.syncline.ui

import android.content.Intent
import android.os.storage.StorageManager
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.state.Fix
import io.github.chandrilan.syncline.state.Start
import io.github.chandrilan.syncline.state.TaskDraft
import io.github.chandrilan.syncline.sync.Safety
import io.github.chandrilan.syncline.ui.folder.Details
import io.github.chandrilan.syncline.ui.history.PreviewScreen
import io.github.chandrilan.syncline.ui.more.Permission
import io.github.chandrilan.syncline.ui.setup.BrowseScreen
import io.github.chandrilan.syncline.ui.setup.DraftSaver
import io.github.chandrilan.syncline.ui.setup.EditScreen
import io.github.chandrilan.syncline.ui.setup.NameField
import io.github.chandrilan.syncline.ui.setup.PhoneFolders
import io.github.chandrilan.syncline.ui.setup.StorageFolders
import io.github.chandrilan.syncline.ui.setup.StorageName
import io.github.chandrilan.syncline.ui.setup.WizardScreen
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// Setting up and changing a sync.

private const val CAMERA = "/storage/emulated/0/DCIM/Camera"

private enum class Browsing { No, Phone, Storage }

@Composable
private fun Pages.Browse(where: Browsing, draft: TaskDraft, onBack: () -> Unit, onDone: (TaskDraft) -> Unit) {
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
internal fun Pages.WizardPage() {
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

@Composable
internal fun Pages.EditPage(id: Long) {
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
