package io.github.chandrilan.syncline.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.storage.StorageManager
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.rclone.RunLogs
import io.github.chandrilan.syncline.state.Fix
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.sync.options
import io.github.chandrilan.syncline.sync.toSyncTask
import io.github.chandrilan.syncline.ui.folder.Details
import io.github.chandrilan.syncline.ui.folder.DetailsScreen
import io.github.chandrilan.syncline.ui.folder.FolderAction
import io.github.chandrilan.syncline.ui.folder.FolderScreen
import io.github.chandrilan.syncline.ui.more.Permission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// The page of one folder, and what one can do with it and about its problems.

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun Pages.FolderPage(id: Long, sharing: SharedTransitionScope?) {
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

internal suspend fun Pages.act(id: Long, action: FolderAction) = when (action) {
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
internal fun Pages.fixer(folder: Folder): (Fix, RunEntity?) -> Unit {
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

@Composable
internal fun Pages.DetailsPage(key: Screen.Details) {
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
