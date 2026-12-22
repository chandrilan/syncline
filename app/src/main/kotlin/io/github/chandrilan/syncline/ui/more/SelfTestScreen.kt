package io.github.chandrilan.syncline.ui.more

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.engine.SelfTest.Check
import io.github.chandrilan.syncline.engine.SelfTest.Verdict
import io.github.chandrilan.syncline.selftest.SelfTestReport
import io.github.chandrilan.syncline.selftest.SelfTestReport.State
import io.github.chandrilan.syncline.ui.parts.Expandable
import io.github.chandrilan.syncline.ui.parts.Fact
import io.github.chandrilan.syncline.ui.parts.Group
import io.github.chandrilan.syncline.ui.parts.Heading
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Item
import io.github.chandrilan.syncline.ui.parts.MachineText
import io.github.chandrilan.syncline.ui.parts.MainButton
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.OtherButton
import io.github.chandrilan.syncline.ui.parts.Page
import io.github.chandrilan.syncline.ui.parts.moment
import io.github.chandrilan.syncline.ui.parts.part

/** @property hasPlace false if the app does not know a share or bucket to test in */
data class TestableStorage(val name: String, val title: String, val hasPlace: Boolean = true)

/**
 * The self-test: what it does, how far it is and what it found.
 *
 * @param report the latest one, or null
 */
@Composable
fun SelfTestScreen(
    report: SelfTestReport?, storages: List<TestableStorage>, hasFiles: Boolean, isRestricted: Boolean, onStart: (String) -> Unit, onStop: () -> Unit,
    onPermission: (Permission) -> Unit, onReport: () -> Unit, onBack: () -> Unit,
) {
    val state = report?.state
    val busy = state == State.Running || state == State.WaitsForBackground
    Page(stringResource(R.string.self_test), onBack, subtitle = stringResource(subtitle(state)), turn = state == State.Failed) {
        if (state == State.Running) part { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        if (report != null) part("results") {
            Results(report)
            val details = report.results.mapNotNull { it.detail } + listOfNotNull(report.background?.detail)
            if (details.isNotEmpty()) Expandable(stringResource(R.string.self_test_details)) { MachineText(details.joinToString("\n\n")) }
            Note(stringResource(R.string.self_test_from, moment(report.startedAt), storages.firstOrNull { it.name == report.storage }?.title ?: report.storage))
        }
        part("actions") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when {
                    busy -> OtherButton(stringResource(R.string.stop), onStop)
                    !hasFiles -> Item(Icons.Folder, stringResource(R.string.permission_files), stringResource(R.string.permission_files_missing), turn = true) { onPermission(Permission.Files) }
                    storages.isEmpty() -> Note(stringResource(R.string.self_test_no_storage))
                    storages.size == 1 && storages.single().hasPlace ->
                        MainButton(stringResource(if (report == null) R.string.self_test_start else R.string.self_test_again), { onStart(storages.single().name) })
                    else -> {
                        Heading(stringResource(R.string.self_test_which))
                        for (storage in storages) Item(
                            Icons.Cloud, storage.title, if (storage.hasPlace) null else stringResource(R.string.self_test_needs_sync), enabled = storage.hasPlace,
                        ) { onStart(storage.name) }
                    }
                }
                if (state == State.Failed) OtherButton(stringResource(R.string.create_report), onReport)
                if (!busy && isRestricted) {
                    Item(Icons.Bolt, stringResource(R.string.permission_battery), stringResource(R.string.permission_battery_missing), turn = true) { onPermission(Permission.Battery) }
                }
            }
        }
        if (!busy) part("about") { Note(stringResource(R.string.self_test_about)) }
    }
}

private fun subtitle(state: State?): Int = when (state) {
    null -> R.string.self_test_intro
    State.Running -> R.string.self_test_running
    State.WaitsForBackground -> R.string.self_test_waits
    State.Passed -> R.string.self_test_passed
    State.Failed -> R.string.self_test_failed
    State.Incomplete -> R.string.self_test_incomplete
    State.Stopped -> R.string.self_test_stopped
}

@Composable
private fun Results(report: SelfTestReport) {
    val running = report.state == State.Running
    report.volumes.forEachIndexed { index, volume ->
        val results = report.results.filter { it.volume == index }
        if (results.isEmpty() && !(running && index == 0)) return@forEachIndexed
        if (report.volumes.size > 1) Heading(stringResource(if (volume.isCard) R.string.self_test_card else R.string.self_test_phone))
        Group {
            val shown = if (running && index == 0) Check.entries else Check.entries.filter { check -> results.any { it.check == check.name } }
            shown.forEachIndexed { i, check ->
                Fact(checkName(check), verdictName(results.firstOrNull { it.check == check.name }?.verdict), line = i > 0)
            }
        }
    }
    report.background?.let { Group { Fact(stringResource(R.string.check_background), verdictName(it.verdict), line = false) } }
}

@Composable
private fun checkName(check: Check): String = stringResource(
    when (check) {
        Check.Connect -> R.string.check_connect
        Check.BothWays -> R.string.check_both_ways
        Check.ChangeTimes -> R.string.check_change_times
        Check.Names -> R.string.check_names
        Check.Deletions -> R.string.check_deletions
        Check.Conflict -> R.string.check_conflict
        Check.Interruption -> R.string.check_interruption
    },
)

@Composable
private fun verdictName(verdict: Verdict?): String = stringResource(
    when (verdict) {
        null -> R.string.verdict_open
        Verdict.Passed -> R.string.verdict_passed
        Verdict.Failed -> R.string.verdict_failed
        Verdict.Skipped -> R.string.verdict_skipped
    },
)
