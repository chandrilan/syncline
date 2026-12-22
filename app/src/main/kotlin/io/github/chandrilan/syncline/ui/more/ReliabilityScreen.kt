package io.github.chandrilan.syncline.ui.more

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Cause
import io.github.chandrilan.syncline.data.EventEntity
import io.github.chandrilan.syncline.data.EventKind
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.state.Reliability
import io.github.chandrilan.syncline.sync.causeText
import io.github.chandrilan.syncline.sync.span
import io.github.chandrilan.syncline.ui.parts.Fact
import io.github.chandrilan.syncline.ui.parts.Group
import io.github.chandrilan.syncline.ui.parts.Heading
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Item
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.Page
import io.github.chandrilan.syncline.ui.parts.moment
import io.github.chandrilan.syncline.ui.parts.part

/**
 * Whether one can rely on the app: runs in time and both sides the same, over the last two weeks.
 *
 * @param reliability null while it is read
 */
@Composable
fun ReliabilityScreen(
    reliability: Reliability?, tasks: List<TaskEntity>, isRestricted: Boolean, onPermission: (Permission) -> Unit, onSelfTest: () -> Unit, onFolder: (Long) -> Unit, onBack: () -> Unit,
) {
    val verdict = reliability?.verdict
    val subtitle = when (verdict) {
        null -> null
        Reliability.Verdict.Nothing -> stringResource(R.string.reliability_nothing)
        Reliability.Verdict.Collecting -> stringResource(R.string.reliability_collecting, reliability.days, Reliability.WINDOW_DAYS)
        Reliability.Verdict.Good -> stringResource(R.string.reliability_good)
        Reliability.Verdict.Unexplained -> stringResource(R.string.reliability_unexplained)
        Reliability.Verdict.Differing -> stringResource(R.string.reliability_differing)
    }
    Page(stringResource(R.string.reliability), onBack, subtitle = subtitle, turn = verdict == Reliability.Verdict.Differing) {
        if (reliability == null) return@Page
        part("facts") {
            Group {
                Fact(stringResource(R.string.reliability_in_time), stringResource(R.string.reliability_of, reliability.inTime, reliability.starts), line = false)
                Fact(stringResource(R.string.reliability_comparisons), reliability.comparisons.toString())
                Fact(stringResource(R.string.reliability_since), reliability.since?.let { moment(it) } ?: "–")
            }
            if (isRestricted) Item(Icons.Bolt, stringResource(R.string.permission_battery), stringResource(R.string.reliability_battery), turn = true) { onPermission(Permission.Battery) }
            Item(Icons.Shield, stringResource(R.string.self_test), stringResource(R.string.self_test_text), onClick = onSelfTest)
        }
        part("incidents title") {
            Heading(stringResource(R.string.reliability_incidents))
            if (reliability.incidents.isEmpty()) Note(stringResource(R.string.reliability_no_incidents))
        }
        for (event in reliability.incidents.take(MOST_INCIDENTS)) part("event ${event.id}") {
            val task = tasks.firstOrNull { it.id == event.taskId }
            Item(icon(event), "${task?.name.orEmpty()}, ${moment(event.at)}", what(event), turn = event.differing > 0, onClick = task?.let { { onFolder(it.id) } })
        }
        part("about") { Note(stringResource(R.string.reliability_about)) }
    }
}

private fun icon(event: EventEntity): ImageVector = if (event.kind == EventKind.Comparison) Icons.Alert else Icons.Clock

@Composable
private fun what(event: EventEntity): String {
    if (event.kind == EventKind.Comparison) {
        val paths = event.paths.lines()
        return pluralStringResource(R.plurals.event_differing, event.differing, event.differing) + "\n" + paths.take(3).joinToString("\n") + if (event.differing > 3) "\n…" else ""
    }
    val span = LocalContext.current.span(event.at - (event.dueAt ?: event.at))
    return when (event.kind) {
        EventKind.Stuck -> stringResource(R.string.event_stuck, span)
        else -> {
            val late = stringResource(if (event.kind == EventKind.Wait) R.string.event_waited else R.string.event_late, span)
            val more = if (event.skipped > 0) " " + pluralStringResource(R.plurals.event_skipped, event.skipped, event.skipped) else ""
            late + more + " " + stringResource(causeText(event.cause ?: Cause.Unknown))
        }
    }
}

private const val MOST_INCIDENTS = 50
