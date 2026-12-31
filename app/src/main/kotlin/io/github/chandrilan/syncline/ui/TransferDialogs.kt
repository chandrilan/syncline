package io.github.chandrilan.syncline.ui

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.storage.Transfer
import io.github.chandrilan.syncline.ui.more.PasswordDialog
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Saving the settings to a file and reading them back.

private const val MAX_IMPORT = 5_000_000

@Composable
internal fun Pages.Export(onEnd: () -> Unit) {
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

internal fun Pages.write(uri: Uri, bytes: ByteArray): Boolean = try {
    context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null
} catch (_: IOException) {
    false
}

@Composable
internal fun Pages.Import(onEnd: () -> Unit) {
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
private fun Pages.Message(text: String, onEnd: () -> Unit) =
    AlertDialog(onDismissRequest = onEnd, text = { Text(text) }, confirmButton = { TextButton(onEnd) { Text(stringResource(R.string.done)) } })
