package io.github.chandrilan.syncline.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.rememberNavBackStack
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.SynclineApp
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.state.conditions
import io.github.chandrilan.syncline.ui.more.Permission
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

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
