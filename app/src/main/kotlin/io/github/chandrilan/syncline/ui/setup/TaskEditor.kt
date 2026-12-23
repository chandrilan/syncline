package io.github.chandrilan.syncline.ui.setup

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.engine.ConflictRule
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.Start
import io.github.chandrilan.syncline.state.TaskDraft
import io.github.chandrilan.syncline.sync.FollowUps
import io.github.chandrilan.syncline.ui.parts.BackButton
import io.github.chandrilan.syncline.ui.parts.Expandable
import io.github.chandrilan.syncline.ui.parts.Group
import io.github.chandrilan.syncline.ui.parts.Heading
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Item
import io.github.chandrilan.syncline.ui.parts.MainButton
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.OtherButton
import io.github.chandrilan.syncline.ui.parts.PlainPage
import io.github.chandrilan.syncline.ui.parts.Segments
import io.github.chandrilan.syncline.ui.parts.StepDots
import io.github.chandrilan.syncline.ui.parts.SwitchRow
import io.github.chandrilan.syncline.ui.parts.part
import io.github.chandrilan.syncline.ui.parts.shortPath
import io.github.chandrilan.syncline.ui.parts.timeOfDay
import kotlinx.serialization.json.Json

/** Keeps a draft while Android has the app closed. */
val DraftSaver: Saver<TaskDraft, String> = Saver({ Json.encodeToString(it) }, { Json.decodeFromString(it) })

/** Name and title of a storage. */
data class StorageName(val name: String, val title: String)

/**
 * Sets up a new sync in three steps. The preview follows as the last one.
 *
 * @param step from 0 to 2
 * @param onCamera null if it would only be in the way
 * @param onLater null if this is not part of the first setup
 */
@Composable
fun WizardScreen(
    draft: TaskDraft, step: Int, storages: List<StorageName>, others: List<TaskEntity>, onChange: (TaskDraft) -> Unit,
    onBrowsePhone: () -> Unit, onBrowseStorage: () -> Unit, onCamera: (() -> Unit)?, onBack: () -> Unit, onLater: (() -> Unit)? = null, onNext: () -> Unit,
) {
    val title = stringResource(listOf(R.string.which_folders, R.string.which_direction, R.string.when_question)[step])
    PlainPage(
        title,
        bar = {
            BackButton(onBack, stringResource(R.string.back))
            Spacer(Modifier.weight(1f))
            StepDots(step, 4, stringResource(R.string.step, step + 1, 4))
        },
    ) {
        when (step) {
            0 -> {
                part {
                    if (storages.size > 1) {
                        Column {
                            for (storage in storages) {
                                Item(Icons.Cloud, storage.title, null, Modifier.padding(bottom = 8.dp), selected = draft.remote == storage.name) {
                                    if (draft.remote != storage.name) onChange(draft.copy(remote = storage.name, remotePath = null))
                                }
                            }
                        }
                    }
                    FolderItems(draft, storages, onBrowsePhone, onBrowseStorage)
                }
                if (onCamera != null) part {
                    Heading(stringResource(R.string.presets))
                    Item(Icons.Bolt, stringResource(R.string.camera_preset), stringResource(R.string.camera_preset_text), onClick = onCamera)
                }
            }
            1 -> part {
                DirectionItem(draft, Direction.Upload, Icons.Up, R.string.direction_up, R.string.direction_up_text, onChange)
                DirectionItem(draft, Direction.Download, Icons.Down, R.string.direction_down, R.string.direction_down_text, onChange)
                DirectionItem(draft, Direction.TwoWay, Icons.Both, R.string.direction_both, R.string.direction_both_text, onChange)
                if (draft.direction != null && draft.direction != Direction.TwoWay) Group { CarryDeletes(draft, onChange) }
            }
            else -> {
                part {
                    @Composable
                    fun choice(start: Start, icon: ImageVector, name: Int, text: Int) {
                        Item(icon, stringResource(name), stringResource(text), selected = draft.start == start) { onChange(draft.copy(start = start)) }
                        if (draft.start == start) Timing(draft, onChange)
                    }
                    choice(
                        Start.NewFiles, Icons.Bolt, R.string.start_new_files,
                        if (draft.direction == Direction.Download) R.string.start_new_files_down else R.string.start_new_files_text,
                    )
                    choice(Start.Interval, Icons.Clock, R.string.start_regularly, R.string.start_regularly_text)
                    choice(Start.Daily, Icons.Clock, R.string.start_daily_title, R.string.start_daily_text)
                    choice(Start.ByHand, Icons.Play, R.string.start_by_hand, R.string.start_by_hand_text)
                }
                part { Expandable(stringResource(R.string.advanced)) { Advanced(draft, task = null, others, onChange) } }
            }
        }
        part {
            val ready = when (step) {
                0 -> draft.hasFolders
                1 -> draft.direction != null
                else -> draft.isComplete
            }
            MainButton(stringResource(R.string.next), onNext, Modifier.padding(top = 8.dp), enabled = ready)
            if (onLater != null) OtherButton(stringResource(R.string.set_up_later), onLater)
        }
    }
}

/** Changes a sync that exists. */
@Composable
fun EditScreen(
    folder: Folder, draft: TaskDraft, storages: List<StorageName>, others: List<TaskEntity>, onChange: (TaskDraft) -> Unit,
    onBrowsePhone: () -> Unit, onBrowseStorage: () -> Unit, onBack: () -> Unit, onSave: () -> Unit, onPause: () -> Unit, onDelete: () -> Unit,
) = PlainPage(folder.task.name, bar = { BackButton(onBack, stringResource(R.string.back)) }) {
    part { NameField(draft.name) { onChange(draft.copy(name = it)) } }
    part { FolderItems(draft, storages, onBrowsePhone, onBrowseStorage) }
    part {
        Group(title = stringResource(R.string.direction)) {
            Segments(
                listOf(stringResource(R.string.direction_up), stringResource(R.string.direction_down), stringResource(R.string.direction_both)),
                Direction.entries.indexOf(draft.direction),
            ) { onChange(draft.copy(direction = Direction.entries[it])) }
            if (draft.direction != Direction.TwoWay) CarryDeletes(draft, onChange)
        }
        if (draft.isComplete && draft.needsNewPreview(folder.task)) Note(stringResource(R.string.edit_preview_note))
    }
    part {
        Group(title = stringResource(R.string.`when`)) {
            Segments(
                listOf(R.string.short_now, R.string.short_interval, R.string.start_daily_title, R.string.short_by_hand).map { stringResource(it) },
                Start.entries.indexOf(draft.start),
            ) { onChange(draft.copy(start = Start.entries[it])) }
            Timing(draft, onChange)
        }
    }
    part { Expandable(stringResource(R.string.advanced), startOpen = true) { Advanced(draft, folder.task, others, onChange) } }
    part {
        Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
            MainButton(stringResource(R.string.done), onSave, enabled = draft.isComplete)
            OtherButton(stringResource(if (folder.task.paused) R.string.resume else R.string.pause), onPause)
            OtherButton(stringResource(R.string.delete_sync), onDelete, icon = Icons.Delete, danger = true)
        }
    }
}

@Composable
fun NameField(name: String, onChange: (String) -> Unit) {
    OutlinedTextField(name, onChange, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name)) }, singleLine = true, shape = MaterialTheme.shapes.small)
}

@Composable
private fun FolderItems(draft: TaskDraft, storages: List<StorageName>, onBrowsePhone: () -> Unit, onBrowseStorage: () -> Unit) {
    val choose = stringResource(R.string.choose_folder)
    Item(Icons.Folder, stringResource(R.string.on_the_phone), draft.localPath?.let(::shortPath) ?: choose, trailing = Icons.Next, onClick = onBrowsePhone)
    val storage = storages.firstOrNull { it.name == draft.remote }?.title ?: draft.remote
    Item(Icons.Cloud, storage, draft.remotePath?.ifEmpty { "/" } ?: choose, trailing = Icons.Next, onClick = onBrowseStorage)
}

@Composable
private fun DirectionItem(
    draft: TaskDraft, direction: Direction, icon: ImageVector, name: Int, text: Int, onChange: (TaskDraft) -> Unit,
) = Item(icon, stringResource(name), stringResource(text), selected = draft.direction == direction) { onChange(draft.copy(direction = direction)) }

@Composable
private fun CarryDeletes(draft: TaskDraft, onChange: (TaskDraft) -> Unit) {
    val text = if (!draft.delete) R.string.carry_deletes_off else if (draft.direction == Direction.Upload) R.string.carry_deletes_up else R.string.carry_deletes_down
    SwitchRow(stringResource(R.string.carry_deletes), stringResource(text), draft.delete) { onChange(draft.copy(delete = it)) }
}

/** The interval or the time of day, if there is one. */
@Composable
private fun Timing(draft: TaskDraft, onChange: (TaskDraft) -> Unit) {
    when (draft.start) {
        Start.Interval -> {
            val steps = (TaskDraft.INTERVALS + draft.intervalMinutes).distinct().sorted()
            Segments(
                steps.map { if (it % 60 == 0) stringResource(R.string.short_hours, it / 60) else stringResource(R.string.short_minutes, it) },
                steps.indexOf(draft.intervalMinutes),
            ) { onChange(draft.copy(intervalMinutes = steps[it])) }
        }
        Start.Daily -> {
            var picking by rememberSaveable { mutableStateOf(false) }
            OtherButton(timeOfDay(draft.minuteOfDay), { picking = true }, icon = Icons.Clock)
            if (picking) TimeDialog(draft.minuteOfDay, { picking = false }) {
                picking = false
                onChange(draft.copy(minuteOfDay = it))
            }
        }
        else -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(minutes: Int, onDismiss: () -> Unit, onPick: (Int) -> Unit) {
    val state = rememberTimePickerState(minutes / 60, minutes % 60, DateFormat.is24HourFormat(LocalContext.current))
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.time)) },
        text = { TimePicker(state, Modifier.widthIn(max = 400.dp)) },
        confirmButton = { TextButton({ onPick(state.hour * 60 + state.minute) }) { Text(stringResource(R.string.done)) } },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

/** Everything that already has a good value. */
@Composable
private fun Advanced(draft: TaskDraft, task: TaskEntity?, others: List<TaskEntity>, onChange: (TaskDraft) -> Unit) {
    if (draft.start != Start.ByHand) {
        SwitchRow(stringResource(R.string.wifi_only), stringResource(R.string.wifi_only_text), draft.wifiOnly) { onChange(draft.copy(wifiOnly = it)) }
        SwitchRow(stringResource(R.string.charging_only), stringResource(R.string.charging_only_text), draft.chargingOnly) { onChange(draft.copy(chargingOnly = it)) }
    }
    val twoWay = draft.direction == Direction.TwoWay
    if (twoWay) {
        Label(stringResource(R.string.conflict_question))
        Segments(
            listOf(R.string.rule_both, R.string.rule_newer, R.string.phone, R.string.cloud).map { stringResource(it) }, ConflictRule.entries.indexOf(draft.conflicts),
        ) { onChange(draft.copy(conflicts = ConflictRule.entries[it])) }
        Note(stringResource(if (draft.conflicts == ConflictRule.KeepBoth) R.string.conflict_both_text else R.string.conflict_other_text))
    }
    val limit = stringResource(R.string.limit_question, draft.maxDeletePercent)
    Label(limit)
    Slider(
        draft.maxDeletePercent.toFloat(), { onChange(draft.copy(maxDeletePercent = it.toInt().coerceIn(1, 100))) }, Modifier.semantics { contentDescription = limit },
        valueRange = 1f..100f,
    )
    Note(stringResource(R.string.limit_note))
    Label(stringResource(R.string.filters))
    Filters(draft.filters, draft.wrongFilter) { onChange(draft.copy(filters = it)) }
    SwitchRow(
        stringResource(R.string.keep_backups), stringResource(if (twoWay) R.string.keep_backups_two_way else R.string.keep_backups_text),
        checked = draft.keepBackups || twoWay, enabled = !twoWay,
    ) { onChange(draft.copy(keepBackups = it)) }
    val allowed = others.filter { it.id != task?.id && (task == null || FollowUps.isAllowed(task.id, it.id, others)) }
    if (allowed.isNotEmpty()) {
        Label(stringResource(R.string.follow_up))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Item(Icons.Next, stringResource(R.string.nothing), null, selected = draft.followUp == null) { onChange(draft.copy(followUp = null)) }
            for (other in allowed) Item(Icons.Rock, other.name, null, selected = draft.followUp == other.id) { onChange(draft.copy(followUp = other.id)) }
        }
    }
}

@Composable
private fun Label(text: String) = Text(text, Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleSmall)
