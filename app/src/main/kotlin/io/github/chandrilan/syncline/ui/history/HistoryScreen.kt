package io.github.chandrilan.syncline.ui.history

import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.ui.parts.Heading
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Item
import io.github.chandrilan.syncline.ui.parts.LocalNow
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.OtherButton
import io.github.chandrilan.syncline.ui.parts.PlainPage
import io.github.chandrilan.syncline.ui.parts.part
import io.github.chandrilan.syncline.ui.parts.reasonTitle
import io.github.chandrilan.syncline.ui.parts.summary
import java.time.Instant
import java.time.ZoneId
import java.util.Date

/**
 * What the app has done.
 *
 * @param only the task to show, or null for all
 */
@Composable
fun HistoryScreen(runs: List<RunEntity>, tasks: List<TaskEntity>, only: Long?, onOnly: (Long?) -> Unit, bottomSpace: Dp = 96.dp, leftOut: Set<Long> = emptySet(), onOpen: (RunEntity) -> Unit) {
    var showQuiet by rememberSaveable { mutableStateOf(false) }
    val names = tasks.associate { it.id to it.name }
    val finished = remember(runs, only) { runs.filter { (only == null || it.taskId == only) && it.state != RunState.Running && it.state != RunState.Waiting } }
    fun quiet(run: RunEntity) = isQuiet(run) && run.id !in leftOut
    val quiet = finished.count(::quiet)
    val shown = if (showQuiet) finished else finished.filterNot(::quiet)
    PlainPage(stringResource(R.string.tab_history), bottomSpace = bottomSpace + 16.dp) {
        if (tasks.size > 1) part("chips") {
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                for ((id, name) in listOf<Pair<Long?, String>>(null to stringResource(R.string.all)) + tasks.map { it.id to it.name }) {
                    FilterChip(
                        selected = only == id, onClick = { onOnly(id) }, label = { Text(name) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary, selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                        ),
                    )
                }
            }
        }
        if (finished.isEmpty()) part { Note(stringResource(R.string.history_empty)) }
        var day: Long? = null
        for (run in shown) {
            val runDay = dayOf(run.startedAt)
            val newDay = runDay != day
            day = runDay
            part(run.id) {
                if (newDay) Heading(dayName(run.startedAt))
                val reason = run.reason
                val what = if (reason != null && hasProblem(run)) stringResource(reasonTitle(reason)) else if (run.state == RunState.Interrupted) stringResource(R.string.history_stopped) else if (run.id in leftOut) stringResource(R.string.history_left_out) else summary(run)
                val time = DateFormat.getTimeFormat(LocalContext.current).format(Date(run.startedAt))
                Item(if (hasProblem(run) || run.conflicts > 0 || run.id in leftOut) Icons.Alert else if (run.state == RunState.Interrupted) Icons.Pause else Icons.Check, names[run.taskId].orEmpty(), "$time, $what") { onOpen(run) }
            }
        }
        if (quiet > 0) part {
            OtherButton(if (showQuiet) stringResource(R.string.history_quiet_hide) else pluralStringResource(R.plurals.history_quiet_show, quiet, quiet), { showQuiet = !showQuiet })
        }
    }
}

/** A run that found nothing to do. Most are, and nobody wants to read them. */
private fun isQuiet(run: RunEntity) = run.state == RunState.Succeeded && run.created + run.updated + run.deleted + run.conflicts == 0

private fun dayOf(at: Long): Long = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

@Composable
private fun dayName(at: Long): String = when (dayOf(LocalNow.current()) - dayOf(at)) {
    0L -> stringResource(R.string.today)
    1L -> stringResource(R.string.yesterday)
    else -> DateUtils.formatDateTime(LocalContext.current, at, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY)
}
