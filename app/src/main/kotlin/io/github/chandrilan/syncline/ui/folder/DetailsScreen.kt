package io.github.chandrilan.syncline.ui.folder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.engine.Inspection
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.ui.parts.Fact
import io.github.chandrilan.syncline.ui.parts.Group
import io.github.chandrilan.syncline.ui.parts.Heading
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.MachineText
import io.github.chandrilan.syncline.ui.parts.MainButton
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.OtherButton
import io.github.chandrilan.syncline.ui.parts.Page
import io.github.chandrilan.syncline.ui.parts.moment
import io.github.chandrilan.syncline.ui.parts.part
import io.github.chandrilan.syncline.ui.parts.statusText

/** Nothing here is simplified. */
data class Details(val command: String?, val common: Inspection.Common?, val from: Long?, val files: Int?, val log: String?, val batteryLimited: Boolean)

@Composable
fun DetailsScreen(folder: Folder, details: Details?, onCopy: (String) -> Unit, onReport: () -> Unit, onBack: () -> Unit) {
    val none = stringResource(R.string.nothing)
    val command = details?.command
    val log = details?.log
    Page(stringResource(R.string.all_details), onBack, subtitle = stringResource(R.string.details_text, folder.task.name)) {
        if (details == null) return@Page
        part {
            Group {
                Fact(stringResource(R.string.details_next), folder.nextAt?.let { moment(it) } ?: none, line = false)
                Fact(stringResource(R.string.details_waits_for), if (folder.status is FolderStatus.Waiting) statusText(folder.status) else none)
                Fact(stringResource(R.string.details_battery), stringResource(if (details.batteryLimited) R.string.details_battery_some else R.string.details_battery_none))
            }
        }
        if (details.common != null) part {
            Group(title = stringResource(R.string.details_baseline)) {
                if (details.from != null) Fact(stringResource(R.string.details_baseline_from), moment(details.from), line = false)
                if (details.files != null) Fact(stringResource(R.string.details_baseline_files), "%,d".format(details.files))
                Fact(
                    stringResource(R.string.details_baseline_state),
                    stringResource(
                        when (details.common) {
                            Inspection.Common.None -> R.string.baseline_none
                            Inspection.Common.Empty -> R.string.baseline_empty
                            Inspection.Common.Usable -> R.string.baseline_ok
                            Inspection.Common.Unusable -> R.string.baseline_unusable
                        },
                    ),
                )
            }
        }
        if (command != null) part {
            Heading(stringResource(R.string.details_command))
            MachineText(command)
        }
        part {
            Heading(stringResource(R.string.details_log))
            if (log == null) Note(stringResource(R.string.details_log_none)) else MachineText(log.takeLast(MOST_SHOWN))
        }
        part {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MainButton(stringResource(R.string.copy_all), { onCopy(listOfNotNull(command, log?.takeLast(MOST_COPIED)).joinToString("\n\n")) })
                OtherButton(stringResource(R.string.create_report), onReport)
            }
        }
    }
}

private const val MOST_SHOWN = 30_000

/** The clipboard does not take more than about a megabyte. */
private const val MOST_COPIED = 200_000

@Composable
fun DeleteScreen(folder: Folder, onKeep: () -> Unit, onDelete: () -> Unit) =
    Page(stringResource(R.string.delete_sync_title, folder.task.name), onKeep, subtitle = stringResource(R.string.delete_sync_text)) {
        part {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                MainButton(stringResource(R.string.keep), onKeep)
                OtherButton(stringResource(R.string.delete_sync), onDelete, icon = Icons.Delete, danger = true)
            }
        }
    }
