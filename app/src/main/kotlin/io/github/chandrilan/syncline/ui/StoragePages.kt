package io.github.chandrilan.syncline.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.res.stringResource
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.engine.BackupPlace
import io.github.chandrilan.syncline.engine.Problem
import io.github.chandrilan.syncline.engine.RemoteFolder
import io.github.chandrilan.syncline.engine.storage.Provider
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.state.StorageForm
import io.github.chandrilan.syncline.sync.asReason
import io.github.chandrilan.syncline.sync.options
import io.github.chandrilan.syncline.ui.setup.BrowseScreen
import io.github.chandrilan.syncline.ui.setup.StorageFolders
import io.github.chandrilan.syncline.ui.storage.Check
import io.github.chandrilan.syncline.ui.storage.Connecting
import io.github.chandrilan.syncline.ui.storage.FormScreen
import io.github.chandrilan.syncline.ui.storage.NextcloudScreen
import io.github.chandrilan.syncline.ui.storage.ProvidersScreen
import io.github.chandrilan.syncline.ui.storage.StoragePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Connecting a storage and looking after it.

@Composable
private fun Pages.providers(): List<Provider>? {
    val providers by produceState<List<Provider>?>(null) { value = withContext(Dispatchers.IO) { runCatching { app.remotes.providers() }.getOrDefault(emptyList()) } }
    return providers
}

@Composable
internal fun Pages.ProvidersPage() {
    val providers = providers().orEmpty().filter { it.usesCredentials && it.type !in StorageForm.TESTED }
    ProvidersScreen(providers, go::back) { go.open(Screen.Connect(it.type)) }
}

@Composable
internal fun Pages.ConnectPage(key: Screen.Connect) {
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

internal fun Pages.browse(address: String): Boolean = try {
    context.startActivity(Intent(Intent.ACTION_VIEW, address.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
}

/** The page for a new login of a storage that exists. */
internal fun Pages.login(name: String): Screen.Connect {
    val storage = app.storages.config.value[name]
    val nextcloud = storage?.options?.get("vendor") == "nextcloud" && (storage.needsLogin || "/remote.php/dav/files/" in storage.options["url"].orEmpty())
    return Screen.Connect(if (nextcloud) null else storage?.type ?: "webdav", replaces = name)
}

@Composable
internal fun Pages.StorageDetails(name: String) {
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
