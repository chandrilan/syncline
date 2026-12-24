package io.github.chandrilan.syncline.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.ChangeEntity
import io.github.chandrilan.syncline.data.ChangeKind
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.Side
import io.github.chandrilan.syncline.state.Fix
import io.github.chandrilan.syncline.state.fixes
import io.github.chandrilan.syncline.ui.folder.fixText
import io.github.chandrilan.syncline.ui.parts.Group
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.MainButton
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.OtherButton
import io.github.chandrilan.syncline.ui.parts.Page
import io.github.chandrilan.syncline.ui.parts.SideBySide
import io.github.chandrilan.syncline.ui.parts.explain
import io.github.chandrilan.syncline.ui.parts.inPage
import io.github.chandrilan.syncline.ui.parts.kindName
import io.github.chandrilan.syncline.ui.parts.moment
import io.github.chandrilan.syncline.ui.parts.part
import io.github.chandrilan.syncline.ui.parts.reasonTitle

/** One run of the history: how many files, which ones and what went wrong. */
@Composable
fun RunScreen(run: RunEntity, task: TaskEntity?, changes: List<ChangeEntity>, onBack: () -> Unit, onLog: () -> Unit) {
    val started = stringResource(
        when (run.trigger) {
            Trigger.Manual -> R.string.started_by_hand
            Trigger.Schedule -> R.string.started_by_schedule
            Trigger.NewFiles -> R.string.started_by_files
            Trigger.FollowUp -> R.string.started_by_follow_up
        },
    )
    Page(task?.name.orEmpty(), onBack, subtitle = moment(run.startedAt) + "\n" + started) {
        val reason = run.reason
        if (reason != null) part {
            Group(title = stringResource(reasonTitle(reason))) { Text(explain(reason, run, task), style = MaterialTheme.typography.bodyMedium) }
        }
        part { Numbers(run) }
        files(changes)
        part {
            if (run.deleted > 0 && run.state == RunState.Succeeded && (task?.localBackup != null || task?.remoteBackup != null)) Note(stringResource(R.string.deleted_kept))
            OtherButton(stringResource(R.string.log), onLog)
        }
    }
}

/**
 * What a run would do.
 *
 * @param agree the text of the button that starts the sync, or null if there is nothing to agree to
 * @param extra for the setup of a new task
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PreviewScreen(
    run: RunEntity?, task: TaskEntity?, changes: List<ChangeEntity>, agree: String?, online: Boolean, onBack: () -> Unit, onAgree: () -> Unit, onFix: (Fix) -> Unit,
    extra: (@Composable () -> Unit)? = null,
) {
    val state = run?.state
    val works = state == null || state == RunState.Waiting || state == RunState.Running
    val refused = run?.reason
    val nothing = state == RunState.Succeeded && changes.isEmpty()
    val subtitle = when {
        works && !online -> stringResource(R.string.preview_offline)
        works -> stringResource(R.string.preview_waiting)
        nothing -> stringResource(R.string.preview_nothing)
        state == RunState.Succeeded -> stringResource(R.string.preview_done)
        refused != null -> stringResource(reasonTitle(refused))
        else -> stringResource(R.string.preview_failed)
    }
    Page(stringResource(R.string.preview), onBack, subtitle = subtitle, turn = !works && refused != null, head = {
        if (works) LinearWavyProgressIndicator(Modifier.fillMaxWidth().padding(top = 20.dp), color = LocalContentColor.current)
    }) {
        if (extra != null) part { extra() }
        if (works || run == null) return@Page
        if (refused != null) part {
            Text(explain(refused, run, task), style = MaterialTheme.typography.bodyMedium)
        }
        // A refused run still knows what it wanted to do.
        if (state == RunState.Succeeded || changes.isNotEmpty()) part { Numbers(run) }
        if (state == RunState.Succeeded && !nothing) part {
            val kept = task?.localBackup != null || task?.remoteBackup != null
            Note(stringResource(if (kept) R.string.preview_backups else R.string.preview_no_backups))
        }
        if (state == RunState.Succeeded && agree != null) part { MainButton(agree, onAgree) }
        if (refused != null && task != null) part {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                fixes(refused, task.direction).filter { it != Fix.LookAtFiles && it != Fix.Preview }.forEachIndexed { i, fix ->
                    if (i == 0) MainButton(fixText(fix, run), { onFix(fix) }) else OtherButton(fixText(fix, run), { onFix(fix) })
                }
            }
        }
        files(changes)
    }
}

/** How many files were touched, large enough to see a wrong one at once. */
@Composable
private fun Numbers(run: RunEntity) = Group {
    SideBySide(Modifier.fillMaxWidth()) {
        for ((count, name) in listOf(run.created to R.string.new_, run.updated to R.string.changed_, run.deleted to R.string.deleted_)) {
            Column(Modifier.semantics(mergeDescendants = true) { }) {
                Text("%,d".format(count), style = MaterialTheme.typography.headlineMedium)
                Text(stringResource(name), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private const val MOST_FILES = 500

/** What needs a look comes first, then deletions. */
private fun LazyListScope.files(changes: List<ChangeEntity>) {
    if (changes.isEmpty()) return
    val sorted = changes.sortedWith(compareBy({ ORDER.indexOf(it.kind) }, { it.path }))
    items(minOf(sorted.size, MOST_FILES), key = { sorted[it].run { "$side $kind $path" } }) { i ->
        val change = sorted[i]
        Row(
            Modifier.inPage().semantics(mergeDescendants = true) { }.padding(horizontal = 4.dp, vertical = 9.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Icon(kindIcon(change.kind), null)
            Column {
                Text(change.path, style = MaterialTheme.typography.titleSmall)
                val side = stringResource(if (change.side == Side.Local) R.string.phone else R.string.cloud)
                val text = if (change.kind in WITHOUT_SIDE) kindName(change) else stringResource(R.string.side_file, kindName(change), side)
                Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    val more = sorted.size - MOST_FILES
    if (more > 0) part { Note(pluralStringResource(R.plurals.more_files, more, more)) }
}

private val WITHOUT_SIDE = setOf(ChangeKind.Conflict, ChangeKind.Failed, ChangeKind.LeftOut)
private val ORDER = listOf(ChangeKind.Failed, ChangeKind.LeftOut, ChangeKind.Conflict, ChangeKind.Deleted, ChangeKind.Updated, ChangeKind.Created)

private fun kindIcon(kind: ChangeKind) = when (kind) {
    ChangeKind.Created -> Icons.Plus
    ChangeKind.Updated -> Icons.Edit
    ChangeKind.Deleted -> Icons.Delete
    ChangeKind.Conflict, ChangeKind.Failed, ChangeKind.LeftOut -> Icons.Alert
}

/** Whether a problem of the past still needs a mark in the history. */
fun hasProblem(run: RunEntity): Boolean = run.state == RunState.Blocked && run.reason != Reason.AlreadyRunning || run.state == RunState.Failed
