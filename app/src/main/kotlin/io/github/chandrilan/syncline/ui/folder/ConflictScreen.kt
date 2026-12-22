package io.github.chandrilan.syncline.ui.folder

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.engine.Conflicts
import io.github.chandrilan.syncline.engine.Side
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.MainButton
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.OtherButton
import io.github.chandrilan.syncline.ui.parts.Page
import io.github.chandrilan.syncline.ui.parts.moment
import io.github.chandrilan.syncline.ui.parts.part
import io.github.chandrilan.syncline.ui.parts.size

/** A version and the first lines of it, if it is a text. */
data class ShownVersion(val version: Conflicts.Version, val text: String?)

/**
 * One file with several versions. Nothing is chosen in advance.
 *
 * @param path of the file, or null if everything is solved
 * @param left how many other files have versions
 */
@Composable
fun ConflictScreen(
    path: String?, versions: List<ShownVersion>, left: Int, onBack: () -> Unit, onOpen: (Conflicts.Version) -> Unit, onKeep: (Conflicts.Version?) -> Unit,
) {
    if (path == null) {
        Page(stringResource(R.string.conflicts_solved), onBack, subtitle = stringResource(R.string.conflicts_solved_text)) {
            part { MainButton(stringResource(R.string.back), onBack) }
        }
        return
    }
    Page(stringResource(R.string.which_version), onBack, subtitle = stringResource(R.string.which_version_text, path), turn = true) {
        for (pair in versions.withIndex().chunked(2)) part {
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) {
                for ((i, shown) in pair) VersionCard(name(shown.version, i), shown, Modifier.weight(1f)) { onOpen(shown.version) }
            }
        }
        part {
            Column(Modifier.padding(top = 6.dp), Arrangement.spacedBy(10.dp)) {
                versions.forEachIndexed { i, shown -> MainButton(stringResource(R.string.version_keep, name(shown.version, i)), { onKeep(shown.version) }) }
                OtherButton(stringResource(R.string.version_keep_all), { onKeep(null) })
            }
            Note(stringResource(R.string.version_backup))
            if (left > 0) Note(pluralStringResource(R.plurals.conflicts_left, left, left))
        }
    }
}

@Composable
private fun name(version: Conflicts.Version, index: Int) = when (version.side) {
    Side.Local -> stringResource(R.string.phone)
    Side.Remote -> stringResource(R.string.cloud)
    null -> stringResource(R.string.version_number, index + 1)
}

@Composable
private fun VersionCard(name: String, shown: ShownVersion, modifier: Modifier, onOpen: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(onOpen, modifier.fillMaxHeight().semantics { role = Role.Button }, shape = MaterialTheme.shapes.large, color = scheme.surfaceContainerLowest) {
        Column(Modifier.padding(12.dp), Arrangement.spacedBy(4.dp)) {
            if (shown.text != null) {
                Surface(Modifier.fillMaxWidth().heightIn(min = 120.dp), shape = MaterialTheme.shapes.small, color = scheme.surfaceContainerHighest) {
                    Text(shown.text, Modifier.padding(12.dp), maxLines = 7, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                }
            }
            Text(name, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.titleMedium)
            Text(moment(shown.version.changed.toEpochMilli()), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Text(size(shown.version.size), color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
                Icon(Icons.Eye, null)
                Text(stringResource(R.string.version_open), style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}
