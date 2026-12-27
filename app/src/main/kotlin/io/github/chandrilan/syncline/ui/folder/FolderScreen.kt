package io.github.chandrilan.syncline.ui.folder

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.engine.Side
import io.github.chandrilan.syncline.engine.rclone.RcloneStats
import io.github.chandrilan.syncline.state.Fix
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.state.Start
import io.github.chandrilan.syncline.state.TaskDraft
import io.github.chandrilan.syncline.state.WaitReason
import io.github.chandrilan.syncline.state.fixes
import io.github.chandrilan.syncline.ui.parts.Expandable
import io.github.chandrilan.syncline.ui.parts.Fact
import io.github.chandrilan.syncline.ui.parts.Group
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Item
import io.github.chandrilan.syncline.ui.parts.MainButton
import io.github.chandrilan.syncline.ui.parts.OtherButton
import io.github.chandrilan.syncline.ui.parts.Page
import io.github.chandrilan.syncline.ui.parts.conditionText
import io.github.chandrilan.syncline.ui.parts.directionName
import io.github.chandrilan.syncline.ui.parts.explain
import io.github.chandrilan.syncline.ui.parts.moment
import io.github.chandrilan.syncline.ui.parts.part
import io.github.chandrilan.syncline.ui.parts.ruleName
import io.github.chandrilan.syncline.ui.parts.shortPath
import io.github.chandrilan.syncline.ui.parts.size
import io.github.chandrilan.syncline.ui.parts.startText
import io.github.chandrilan.syncline.ui.parts.statusText
import io.github.chandrilan.syncline.ui.parts.summary
import io.github.chandrilan.syncline.ui.theme.LocalMotion

/** What can be done on the page of a folder, apart from the fixes. */
enum class FolderAction { Sync, Stop, Pause, Resume, Solve, Preview, Edit, History, Details, Merge, Delete }

/**
 * One folder: what it is doing, what the user can do, and how it is set up.
 *
 * @param storage what the user calls the storage
 * @param last the latest run, for the history
 * @param followUp name of the task that starts afterwards
 */
@Composable
fun FolderScreen(
    folder: Folder, storage: String, last: RunEntity?, followUp: String?, onBack: (() -> Unit)?, onAction: (FolderAction) -> Unit, onFix: (Fix) -> Unit,
    modifier: Modifier = Modifier, headModifier: Modifier = Modifier,
) {
    val task = folder.task
    val draft = remember(folder.task, folder.schedules) { TaskDraft.of(folder) }
    val turn = folder.status.isYourTurn
    Page(
        title = task.name, subtitle = statusText(folder.status, long = true), onBack = onBack, turn = turn, modifier = modifier, headModifier = headModifier,
        actions = { IconButton({ onAction(FolderAction.Edit) }, Modifier.size(48.dp)) { Icon(Icons.Edit, stringResource(R.string.edit)) } },
        head = {
            Flow(task.direction, folder.status is FolderStatus.Running)
            Column(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) { WhatNow(folder, onAction, onFix) }
        },
    ) {
        val moving = (folder.status as? FolderStatus.Running)?.live?.transferring.orEmpty()
        if (moving.isNotEmpty()) part("moving") { Group(title = stringResource(R.string.moving_now)) { for (file in moving) Moving(file, task.direction) } }
        part {
            Group {
                Fact(stringResource(R.string.phone), shortPath(task.localPath), line = false)
                Fact(storage, task.remotePath.ifEmpty { "/" })
                Fact(stringResource(R.string.direction), directionText(draft))
                Fact(stringResource(R.string.`when`), startText(draft))
                if (!task.paused) {
                    val at = folder.nextAt
                    if (at != null) Fact(stringResource(R.string.next_run), moment(at))
                    else if (draft.start == Start.NewFiles) Fact(stringResource(R.string.next_run), stringResource(R.string.next_new_files))
                }
            }
        }
        part {
            Item(Icons.Eye, stringResource(R.string.preview), stringResource(R.string.preview_text)) { onAction(FolderAction.Preview) }
            val lastText = if (last == null) stringResource(R.string.history_none) else stringResource(R.string.history_last, moment(last.startedAt), summary(last))
            Item(Icons.Clock, stringResource(R.string.tab_history), lastText) { onAction(FolderAction.History) }
        }
        part {
            Expandable(stringResource(R.string.advanced)) {
                Fact(stringResource(R.string.only_when), conditionText(draft), line = false)
                if (task.direction == Direction.TwoWay) Fact(stringResource(R.string.on_conflict), ruleName(task.conflicts))
                Fact(stringResource(R.string.delete_limit), stringResource(R.string.percent, task.maxDeletePercent))
                val filters = task.filters.lines().count { it.isNotBlank() }
                Fact(stringResource(R.string.filters), pluralStringResource(R.plurals.filter_count, filters, filters))
                val onPhone = task.localBackup?.let { stringResource(R.string.backup_on_phone, shortPath(it)) }
                val backups = listOfNotNull(task.remoteBackup?.let { "$storage: $it" }, onPhone)
                Fact(stringResource(R.string.backup_folder), backups.joinToString("\n").ifEmpty { stringResource(R.string.backup_none) })
                Fact(stringResource(R.string.then_starts), followUp ?: stringResource(R.string.nothing))
                Column(Modifier.padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
                    OtherButton(stringResource(R.string.change), { onAction(FolderAction.Edit) })
                    if (!task.paused) OtherButton(stringResource(R.string.pause), { onAction(FolderAction.Pause) })
                    if (task.direction == Direction.TwoWay) OtherButton(stringResource(R.string.fix_merge), { onAction(FolderAction.Merge) })
                }
            }
        }
        part { Item(Icons.Document, stringResource(R.string.all_details), stringResource(R.string.all_details_text)) { onAction(FolderAction.Details) } }
    }
}

/** One file on its way: which one, where to and how far. */
@Composable
private fun Moving(file: RcloneStats.Transfer, direction: Direction) {
    val toPhone = (file.to ?: if (direction == Direction.Download) Side.Local else Side.Remote) == Side.Local
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.padding(vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(if (toPhone) Icons.Down else Icons.Up, stringResource(if (toPhone) R.string.to_the_phone else R.string.to_the_cloud))
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            Text(file.name.substringAfterLast('/'), maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.titleSmall)
            if (file.size > 0) LinearProgressIndicator({ (file.bytes.toFloat() / file.size).coerceIn(0f, 1f) }, Modifier.fillMaxWidth())
            Text(
                stringResource(R.string.bytes_of, size(file.bytes), size(file.size)), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun directionText(draft: TaskDraft): String {
    val direction = draft.direction ?: return ""
    val name = directionName(direction)
    return when {
        direction == Direction.TwoWay -> name
        draft.delete -> stringResource(R.string.direction_deletes, name)
        else -> stringResource(R.string.direction_never_deletes, name)
    }
}

/** The one thing to do now. */
@Composable
private fun ColumnScope.WhatNow(folder: Folder, onAction: (FolderAction) -> Unit, onFix: (Fix) -> Unit) {
    @Composable
    fun sync(text: Int = R.string.sync_now) = MainButton(stringResource(text), { onAction(FolderAction.Sync) }, icon = Icons.Play)

    @Composable
    fun say(text: String) = Text(text, style = MaterialTheme.typography.bodyMedium)
    when (val status = folder.status) {
        is FolderStatus.Running -> MainButton(stringResource(R.string.stop), { onAction(FolderAction.Stop) }, icon = Icons.Stop)
        is FolderStatus.Conflicts -> {
            say(stringResource(R.string.explain_conflicts))
            MainButton(stringResource(R.string.choose_version), { onAction(FolderAction.Solve) }, onTurn = true)
        }
        is FolderStatus.NeedsYou -> {
            say(explain(status.reason, status.run, folder.task))
            fixes(status.reason, folder.task.direction).forEachIndexed { i, fix ->
                val text = fixText(fix, status.run)
                if (i == 0) MainButton(text, { onFix(fix) }, onTurn = true) else OtherButton(text, { onFix(fix) })
            }
        }
        is FolderStatus.Waiting -> {
            say(
                when (val reason = status.reason) {
                    WaitReason.Android -> stringResource(R.string.explain_wait_android)
                    WaitReason.Wifi -> stringResource(R.string.explain_wait_wifi)
                    WaitReason.Charger -> stringResource(R.string.explain_wait_charger)
                    WaitReason.Online -> stringResource(R.string.explain_network)
                    is WaitReason.Problem -> explain(reason.reason, null, folder.task)
                },
            )
            sync(R.string.start_anyway)
        }
        FolderStatus.Paused -> {
            MainButton(stringResource(R.string.resume), { onAction(FolderAction.Resume) }, icon = Icons.Play)
            OtherButton(stringResource(R.string.sync_now), { onAction(FolderAction.Sync) })
        }
        else -> sync()
    }
}

@Composable
fun fixText(fix: Fix, run: RunEntity?): String = when (fix) {
    Fix.Preview -> stringResource(R.string.fix_preview)
    Fix.LookAtFiles -> stringResource(R.string.fix_look)
    Fix.BringBack -> stringResource(R.string.fix_bring_back)
    Fix.AllowDeletes -> maxOf(run?.reasonDeletes ?: 0, run?.deleted ?: 0).let { pluralStringResource(R.plurals.fix_allow_deletes, it, it) }
    Fix.GoOn -> stringResource(R.string.fix_go_on)
    Fix.MergeAgain -> stringResource(R.string.fix_merge)
    Fix.Retry -> stringResource(R.string.fix_retry)
    Fix.Edit -> stringResource(R.string.fix_edit)
    Fix.Login -> stringResource(R.string.fix_login)
    Fix.AllowAccess -> stringResource(R.string.fix_access)
    Fix.MakeRoom -> stringResource(R.string.fix_room)
    Fix.Log -> stringResource(R.string.fix_log)
    Fix.Report -> stringResource(R.string.report)
}

/** The phone, the cloud and what goes from one to the other. */
@Composable
private fun ColumnScope.Flow(direction: Direction, running: Boolean) {
    val description = stringResource(
        when (direction) {
            Direction.Upload -> R.string.direction_flow_up
            Direction.Download -> R.string.direction_flow_down
            Direction.TwoWay -> R.string.direction_flow_both
        },
    )
    val color = LocalContentColor.current
    val phase: State<Float> =
        if (running && LocalMotion.current) rememberInfiniteTransition().animateFloat(1f, 0f, infiniteRepeatable(tween(500, easing = LinearEasing)))
        else remember { mutableFloatStateOf(0f) }
    val cloud = remember { PathParser().parsePathString("M286,80h50a19,19 0 0 0 3,-38a29,29 0 0 0 -56,-5a22,22 0 0 0 3,43z").toPath() }
    Canvas(
        Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).widthIn(max = 360.dp).fillMaxWidth().aspectRatio(360f / 104f)
            .semantics { contentDescription = description },
    ) {
        // The drawing itself sits a little to the right.
        scale(size.width / 360f, pivot = Offset.Zero) { translate(left = -12f) {
            val line = Stroke(7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawRoundRect(color, Offset(30f, 8f), Size(50f, 88f), CornerRadius(13f), style = line)
            drawPath(cloud, color, style = line)
            fun arrow(toCloud: Boolean, y: Float) = translate(top = y) {
                val from = if (toCloud) 112f else 236f
                val to = if (toCloud) 236f else 112f
                val back = if (toCloud) -12f else 12f
                val dots = if (running) PathEffect.dashPathEffect(floatArrayOf(.1f, 18f), phase.value * 18.1f) else null
                drawLine(color, Offset(from, 52f), Offset(to, 52f), 7f, StrokeCap.Round, dots)
                val tip = Path().apply { moveTo(to + back, 41f); lineTo(to, 52f); lineTo(to + back, 63f) }
                drawPath(tip, color, style = line)
            }
            val gap = if (direction == Direction.TwoWay) 14f else 0f
            if (direction != Direction.Download) arrow(toCloud = true, y = -gap)
            if (direction != Direction.Upload) arrow(toCloud = false, y = gap)
        } }
    }
}
