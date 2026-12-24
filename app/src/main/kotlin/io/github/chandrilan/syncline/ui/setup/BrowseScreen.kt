package io.github.chandrilan.syncline.ui.setup

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.ui.parts.BackButton
import io.github.chandrilan.syncline.ui.parts.Group
import io.github.chandrilan.syncline.ui.parts.Heading
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Item
import io.github.chandrilan.syncline.ui.parts.MainButton
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.OtherButton
import io.github.chandrilan.syncline.ui.parts.PlainPage
import io.github.chandrilan.syncline.ui.parts.explain
import io.github.chandrilan.syncline.ui.parts.inPage
import io.github.chandrilan.syncline.ui.parts.part
import io.github.chandrilan.syncline.ui.parts.reasonTitle
import io.github.chandrilan.syncline.ui.parts.size
import kotlinx.coroutines.launch

/** Where folders can be chosen from: the phone or a storage. */
interface FolderSource {
    /** The names below a path, which is a list of names. */
    suspend fun list(path: List<String>): Listing
    suspend fun create(path: List<String>): Boolean

    /** What to store for a path, or null if it cannot be synced. */
    fun choose(path: List<String>): String?

    /** Where to begin, if there is only one place. */
    val start: List<String> get() = emptyList()

    /** What people call the first name of a path, for example "Internal storage". */
    fun title(name: String): String = name
}

sealed interface Listing {
    /** @property files only to recognize the folder, with their size in bytes */
    data class Folders(val names: List<String>, val files: List<Pair<String, Long>> = emptyList()) : Listing
    data class Failed(val reason: Reason, val message: String? = null) : Listing
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun BrowseScreen(title: String, source: FolderSource, onBack: () -> Unit, onChoose: (String) -> Unit) {
    var path by rememberSaveable { mutableStateOf(source.start) }
    var attempt by remember { mutableIntStateOf(0) }
    var listing by remember { mutableStateOf<Listing?>(null) }
    var created by remember { mutableStateOf<List<String>?>(null) }
    var creating by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(path, attempt) {
        listing = null
        // Just made, so there is no need to wait for the answer that it is empty.
        listing = if (path == created) Listing.Folders(emptyList()) else source.list(path)
        created = null
    }
    val up = { if (path.size <= source.start.size) onBack() else path = path.dropLast(1) }
    BackHandler(onBack = up)
    val shown = path.mapIndexed { i, name -> if (i == 0) source.title(name) else name }
    PlainPage(
        title = shown.lastOrNull() ?: title,
        bar = {
            BackButton(up, stringResource(R.string.back))
            Note(shown.dropLast(1).joinToString(" / "))
        },
    ) {
        when (val now = listing) {
            null -> part { Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) { CircularWavyProgressIndicator() } }
            is Listing.Failed -> part {
                Group(title = stringResource(reasonTitle(now.reason))) { Text(explain(now.reason, null, null)) }
                now.message?.let { Note(it) }
                OtherButton(stringResource(R.string.fix_retry), { attempt++ })
            }
            is Listing.Folders -> {
                if (now.names.isEmpty()) part { Note(stringResource(R.string.no_folders)) }
                for (name in now.names) part("folder $name") {
                    Item(Icons.Folder, if (path.isEmpty()) source.title(name) else name, null, trailing = Icons.Next) { path = path + name }
                }
                part("buttons") {
                    val choice = source.choose(path)
                    Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
                        MainButton(
                            stringResource(if (choice == null) R.string.open_folder_first else if (path.isEmpty()) R.string.take_all else R.string.take_folder),
                            { choice?.let(onChoose) }, enabled = choice != null,
                        )
                        if (choice != null) OtherButton(stringResource(R.string.new_folder), { creating = true })
                    }
                }
                if (now.files.isNotEmpty()) part("files") { Heading(stringResource(R.string.files_here)) }
                items(minOf(now.files.size, MOST_FILES), key = { "file $it" }) { FileRow(now.files[it].first, now.files[it].second) }
                val more = now.files.size - MOST_FILES
                if (more > 0) part("more") { Note(pluralStringResource(R.plurals.more_files, more, more)) }
            }
        }
    }
    if (creating) NewFolder(onDismiss = { creating = false }, create = { source.create(path + it) }) { name ->
        creating = false
        created = path + name
        path = path + name
    }
}

private const val MOST_FILES = 200

@Composable
private fun FileRow(name: String, bytes: Long) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.inPage().semantics(mergeDescendants = true) { }.padding(horizontal = 4.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(Icons.Document, null, tint = color)
        Text(name, Modifier.weight(1f), color = color, style = MaterialTheme.typography.bodyMedium)
        if (bytes >= 0) Text(size(bytes), color = color, style = MaterialTheme.typography.bodySmall)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun NewFolder(onDismiss: () -> Unit, create: suspend (String) -> Boolean, onCreated: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val clean = name.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.new_folder)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    name, { name = it; failed = false }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) }, singleLine = true, isError = failed,
                    enabled = !working, supportingText = if (failed) ({ Text(stringResource(R.string.new_folder_failed)) }) else null,
                )
                if (working) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            val make = {
                working = true
                scope.launch {
                    if (create(clean)) onCreated(clean) else failed = true
                    working = false
                }
                Unit
            }
            TextButton(make, enabled = !working && clean.isNotEmpty() && '/' !in clean && clean != "." && clean != "..") {
                Text(stringResource(if (working) R.string.creating else R.string.create))
            }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
