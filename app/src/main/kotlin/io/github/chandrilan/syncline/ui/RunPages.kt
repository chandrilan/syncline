package io.github.chandrilan.syncline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.ChangeEntity
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.engine.Conflicts
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.ui.folder.ConflictScreen
import io.github.chandrilan.syncline.ui.folder.Details
import io.github.chandrilan.syncline.ui.folder.ShownVersion
import io.github.chandrilan.syncline.ui.history.PreviewScreen
import io.github.chandrilan.syncline.ui.history.RunScreen
import java.io.IOException
import java.nio.file.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

// What a run did or would do, and the files of which two versions exist.

@Composable
internal fun Pages.changes(run: RunEntity?): List<ChangeEntity> {
    val changes by produceState(emptyList(), run?.id, run?.state) { value = run?.let { app.database.runs().changes(it.id) }.orEmpty() }
    return changes
}

@Composable
internal fun Pages.observed(id: Long): RunEntity? {
    val run by remember(id) { app.database.runs().observeRun(id) }.collectAsStateWithLifecycle(null)
    return run
}

@Composable
internal fun Pages.RunPage(id: Long) {
    val run = observed(id) ?: return
    RunScreen(run, folder(run.taskId)?.task, changes(run), go::back) { go.open(Screen.Details(run.taskId, id)) }
}

@Composable
internal fun Pages.PreviewPage(key: Screen.Preview) {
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
internal fun Pages.ConflictPage(id: Long) {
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
private fun Pages.beginning(version: Conflicts.Version): String? = try {
    val bytes = version.file.toFile().inputStream().use { it.readNBytes(600) }
    val text = bytes.toString(Charsets.UTF_8)
    // The last character may be cut in half.
    text.dropLast(1).takeIf { it.isNotBlank() && '\uFFFD' !in it && '\u0000' !in it }
} catch (_: IOException) {
    null
}
