package io.github.chandrilan.syncline.ui

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.Reliability
import io.github.chandrilan.syncline.ui.more.AboutScreen
import io.github.chandrilan.syncline.ui.more.Permission
import io.github.chandrilan.syncline.ui.more.ReliabilityScreen
import io.github.chandrilan.syncline.ui.more.ReportScreen
import io.github.chandrilan.syncline.ui.more.SelfTestScreen
import io.github.chandrilan.syncline.ui.more.SettingsAction
import io.github.chandrilan.syncline.ui.more.SettingsScreen
import io.github.chandrilan.syncline.ui.more.TestableStorage
import java.io.File
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

// Settings and more.

private const val SOURCE = "https://github.com/chandrilan/syncline"

@Composable
private fun Pages.version(): String = remember { context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty() }

@Composable
internal fun Pages.SettingsPage() {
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
internal fun Pages.SelfTestPage() {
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
internal fun Pages.ReliabilityPage() {
    val reliability by remember { app.database.events().observe().map { Reliability.of(it, System.currentTimeMillis()) } }.collectAsStateWithLifecycle(null)
    ReliabilityScreen(
        reliability, folders.map { it.task }, Permission.Battery !in allowed, allow, { go.open(Screen.SelfTest) }, { go.open(Screen.Folder(it)) }, go::back,
    )
}

@Composable
internal fun Pages.AboutPage() {
    val rclone by produceState<String?>(null) { value = app.remotes.version() }
    val licenses = remember {
        context.assets.list("licenses").orEmpty().sorted().map { it.substringBeforeLast('.') to context.assets.open("licenses/$it").bufferedReader().use { file -> file.readText() } }
    }
    AboutScreen(version(), rclone, licenses, onCode = { browse(SOURCE) }, onBack = go::back)
}

@Composable
internal fun Pages.ReportPage(task: Long?) {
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
