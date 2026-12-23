package io.github.chandrilan.syncline.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.state.FilterRule
import io.github.chandrilan.syncline.state.FilterRule.Kind
import io.github.chandrilan.syncline.state.FilterRule.Wish
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Note
import io.github.chandrilan.syncline.ui.parts.OtherButton
import io.github.chandrilan.syncline.ui.parts.Segments
import io.github.chandrilan.syncline.ui.parts.SwitchRow

/**
 * Which files come along, as sentences. The text of rclone's patterns is one switch away.
 *
 * @param wrong the first line that is no filter
 */
@Composable
fun Filters(filters: String, wrong: String?, onChange: (String) -> Unit) {
    var asText by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    // A line that cannot be read can only be repaired as text.
    if (asText || wrong != null) {
        OutlinedTextField(
            filters, onChange, Modifier.fillMaxWidth().padding(top = 8.dp), label = { Text(stringResource(R.string.filters_label)) },
            minLines = 3, isError = wrong != null, shape = MaterialTheme.shapes.small,
            supportingText = { Text(if (wrong != null) stringResource(R.string.filters_wrong, wrong) else stringResource(R.string.filters_text)) },
        )
        Note(stringResource(R.string.filter_wildcards))
    } else {
        val lines = filters.lines().filter { it.isNotBlank() }
        Note(stringResource(if (lines.isEmpty()) R.string.filter_none else R.string.filter_order))
        lines.forEachIndexed { i, line ->
            val rule = FilterRule.of(line.trim())
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(text(rule), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(if (rule.include) R.string.filter_take else R.string.filter_skip),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
                    )
                }
                IconButton({ onChange((lines.take(i) + lines.drop(i + 1)).joinToString("\n")) }, Modifier.size(48.dp)) {
                    Icon(Icons.Close, stringResource(R.string.filter_remove, text(rule)))
                }
            }
        }
        OtherButton(stringResource(R.string.filter_add), { adding = true }, Modifier.padding(top = 4.dp), icon = Icons.Plus)
    }
    SwitchRow(stringResource(R.string.filter_as_text), null, asText || wrong != null, enabled = wrong == null) { asText = it }
    if (adding) NewRule({ adding = false }) { wish, kind, text ->
        adding = false
        onChange(FilterRule.add(filters, wish, kind, text))
    }
}

@Composable
private fun text(rule: FilterRule): String = when (rule.kind) {
    Kind.Ending -> stringResource(R.string.filter_ending, rule.text)
    Kind.Folder -> stringResource(R.string.filter_folder, rule.text)
    Kind.Start -> stringResource(R.string.filter_start, rule.text)
    Kind.Contains -> stringResource(R.string.filter_contains, rule.text)
    Kind.Name -> stringResource(R.string.filter_name, rule.text)
    Kind.Everything -> stringResource(R.string.filter_everything)
    Kind.Pattern -> stringResource(R.string.filter_pattern, rule.text)
}

@Composable
private fun NewRule(onDismiss: () -> Unit, onAdd: (Wish, Kind, String) -> Unit) {
    var wish by rememberSaveable { mutableStateOf(Wish.Skip) }
    var kind by rememberSaveable { mutableStateOf(Kind.Ending) }
    var text by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.filter_add)) },
        text = { RuleForm(wish, kind, text, { wish = it }, { kind = it }) { text = it } },
        confirmButton = {
            TextButton({ onAdd(wish, kind, text) }, enabled = FilterRule(true, kind, text).pattern != null) { Text(stringResource(R.string.filter_add_short)) }
        },
        dismissButton = { TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
fun RuleForm(wish: Wish, kind: Kind, text: String, onWish: (Wish) -> Unit, onKind: (Kind) -> Unit, onText: (String) -> Unit) {
    val line = FilterRule(wish != Wish.Skip, kind, text).line
    Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
        Segments(listOf(R.string.filter_skip, R.string.filter_always, R.string.filter_only).map { stringResource(it) }, wish.ordinal) { onWish(Wish.entries[it]) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((choice, name) in KINDS) FilterChip(kind == choice, { onKind(choice) }, { Text(stringResource(name)) })
        }
        OutlinedTextField(
            text, onText, Modifier.fillMaxWidth(), label = { Text(stringResource(KINDS.getValue(kind))) }, singleLine = true, shape = MaterialTheme.shapes.small,
            supportingText = { Text(if (line == null) stringResource(hint(kind)) else stringResource(R.string.filter_result, line)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        )
        if (kind == Kind.Pattern) Note(stringResource(R.string.filter_wildcards))
    }
}

private fun hint(kind: Kind) = when (kind) {
    Kind.Ending -> R.string.filter_hint_ending
    Kind.Folder -> R.string.filter_hint_folder
    Kind.Pattern -> R.string.filter_hint_pattern
    else -> R.string.filter_hint_name
}

private val KINDS = mapOf(
    Kind.Ending to R.string.filter_kind_ending, Kind.Folder to R.string.filter_kind_folder, Kind.Start to R.string.filter_kind_start,
    Kind.Contains to R.string.filter_kind_contains, Kind.Name to R.string.filter_kind_name, Kind.Pattern to R.string.filter_kind_pattern,
)
