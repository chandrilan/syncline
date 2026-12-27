package io.github.chandrilan.syncline.ui.storage

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.engine.storage.Provider
import io.github.chandrilan.syncline.engine.storage.Storage
import io.github.chandrilan.syncline.engine.storage.Storages
import io.github.chandrilan.syncline.ui.parts.Fact
import io.github.chandrilan.syncline.ui.parts.Group
import io.github.chandrilan.syncline.ui.parts.Heading
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Item
import io.github.chandrilan.syncline.ui.parts.MainButton
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.Page
import io.github.chandrilan.syncline.ui.parts.PlainPage
import io.github.chandrilan.syncline.ui.parts.explain
import io.github.chandrilan.syncline.ui.parts.part
import io.github.chandrilan.syncline.ui.parts.reasonTitle
import io.github.chandrilan.syncline.ui.parts.size

/** The storages that are connected, and what else can be. */
@Composable
fun StoragesScreen(
    storages: List<Storage>, tasks: List<TaskEntity>, free: Map<String, Long>, onOpen: (Storage) -> Unit, onConnect: (String?) -> Unit,
    onMore: () -> Unit, onImport: () -> Unit, bottomSpace: Dp = 96.dp,
) = PlainPage(stringResource(R.string.tab_storages), bottomSpace = bottomSpace + 16.dp) {
    if (storages.isEmpty()) part { Note(stringResource(R.string.storages_none)) }
    for (storage in storages) part("storage ${storage.name}") {
        val own = tasks.filter { it.remote == storage.name }
        val rejected = storage.needsLogin || own.any { it.loginRejected }
        val count = pluralStringResource(R.plurals.storage_folders, own.size, own.size)
        val space = free[storage.name]
        val text = when {
            rejected -> stringResource(R.string.storage_login_needed)
            space != null -> stringResource(R.string.storage_folders_free, count, size(space))
            else -> count
        }
        Item(Icons.Cloud, storage.title, text, turn = rejected) { onOpen(storage) }
    }
    part {
        Heading(stringResource(R.string.storage_add))
        Item(Icons.Cloud, "Nextcloud", stringResource(R.string.provider_nextcloud_text)) { onConnect(null) }
        Item(Icons.Cloud, "WebDAV", stringResource(R.string.provider_webdav_text)) { onConnect("webdav") }
        Item(Icons.Drive, "SFTP", stringResource(R.string.provider_sftp_text)) { onConnect("sftp") }
        Item(Icons.Drive, "SMB", stringResource(R.string.provider_smb_text)) { onConnect("smb") }
        Item(Icons.Cloud, "S3", stringResource(R.string.provider_s3_text)) { onConnect("s3") }
        Item(Icons.Plus, stringResource(R.string.providers_more), stringResource(R.string.providers_more_text), onClick = onMore)
        Item(Icons.Document, stringResource(R.string.conf_import), stringResource(R.string.conf_import_text), onClick = onImport)
    }
    part {
        Heading(stringResource(R.string.storage_later))
        for (name in listOf("Google Drive", "OneDrive", "Dropbox")) Item(Icons.Cloud, name, stringResource(R.string.storage_unsupported), enabled = false)
    }
}

/** Short names for rclone's descriptions, which are whole sentences for some. */
fun providerName(provider: Provider): String = when (provider.type) {
    "webdav" -> "WebDAV"
    "sftp" -> "SFTP"
    "smb" -> "SMB"
    "s3" -> "S3"
    else -> provider.description.substringBefore(" (").substringBefore(", including").trim().ifEmpty { provider.type }
}

@Composable
fun ProvidersScreen(providers: List<Provider>, onBack: () -> Unit, onConnect: (Provider) -> Unit) =
    Page(stringResource(R.string.providers_more), onBack, subtitle = stringResource(R.string.providers_untested)) {
        for (provider in providers) part(provider.type) { Item(Icons.Cloud, providerName(provider), stringResource(R.string.untested)) { onConnect(provider) } }
    }

/** What a check of the connection found. */
sealed interface Check {
    data object Running : Check
    data object Ok : Check
    data class Failed(val reason: Reason, val message: String? = null) : Check
}

@Composable
fun StoragePage(
    storage: Storage, tasks: List<TaskEntity>, space: Storages.Space?, check: Check?, onBack: () -> Unit,
    onCheck: () -> Unit, onLogin: () -> Unit, onRename: (String) -> Unit, onRemove: () -> Unit,
    /** Null for storages whose backup folders cannot be chosen. */
    backupPlace: String? = null, onBackupPlace: () -> Unit = {},
) {
    var renaming by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf(false) }
    val remove = if (storage.hasOwnPassword) R.string.storage_remove_nextcloud else R.string.storage_remove_text
    val rejected = storage.needsLogin || tasks.any { it.loginRejected }
    val subtitle = stringResource(if (rejected) R.string.storage_login_needed else R.string.storage_connected)
    Page(storage.title, onBack, subtitle = subtitle, turn = rejected, head = if (!rejected) null else ({
        MainButton(stringResource(R.string.fix_login), onLogin, Modifier.padding(top = 16.dp), onTurn = true)
    })) {
        part {
            Group {
                val free = space?.free
                val total = space?.total
                Fact(
                    stringResource(R.string.storage_free),
                    if (free == null) stringResource(R.string.storage_free_unknown) else if (total == null) size(free) else stringResource(R.string.storage_free_of, size(free), size(total)),
                    line = false,
                )
                if (free != null && total != null && total > 0) {
                    LinearProgressIndicator({ 1f - free.toFloat() / total }, Modifier.fillMaxWidth().padding(vertical = 8.dp))
                }
                Fact(stringResource(R.string.storage_syncs), tasks.joinToString(", ") { it.name }.ifEmpty { stringResource(R.string.storage_syncs_none) })
            }
        }
        part {
            val text = when (check) {
                null -> stringResource(R.string.storage_check_text)
                Check.Running -> stringResource(R.string.storage_checking)
                Check.Ok -> stringResource(R.string.storage_check_ok)
                is Check.Failed -> stringResource(reasonTitle(check.reason)) + "\n" + (check.message ?: explain(check.reason, null, null))
            }
            Item(if (check is Check.Failed) Icons.Alert else Icons.Check, stringResource(R.string.storage_check), text, onClick = onCheck)
            Item(Icons.Shield, stringResource(R.string.fix_login), stringResource(R.string.storage_login_text), onClick = onLogin)
            Item(Icons.Edit, stringResource(R.string.storage_rename), stringResource(R.string.storage_rename_text)) { renaming = true }
            if (backupPlace != null) {
                Item(Icons.Shield, stringResource(R.string.backup_place), stringResource(R.string.backup_place_text, backupPlace), onClick = onBackupPlace)
            }
            val used = tasks.isNotEmpty()
            Item(Icons.Delete, stringResource(R.string.storage_remove), stringResource(if (used) R.string.storage_remove_used else remove), enabled = !used) {
                removing = true
            }
        }
    }
    if (renaming) Rename(storage.title, { renaming = false }) { renaming = false; onRename(it) }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false },
        title = { Text(stringResource(R.string.storage_remove_title, storage.title)) },
        text = { Text(stringResource(remove)) },
        confirmButton = { TextButton({ removing = false; onRemove() }) { Text(stringResource(R.string.storage_remove)) } },
        dismissButton = { TextButton({ removing = false }) { Text(stringResource(R.string.keep)) } },
    )
}

@Composable
private fun Rename(old: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(old) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.storage_rename)) },
        text = { OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) }, singleLine = true) },
        confirmButton = { TextButton({ onDone(name.trim()) }, enabled = name.isNotBlank()) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
