package io.github.chandrilan.syncline.ui.parts

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.chandrilan.syncline.ui.theme.LocalRock

/** The main thing to do on a page. There is at most one. */
@Composable
fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, onTurn: Boolean = false) {
    val rock = LocalRock.current
    val colors = if (onTurn) ButtonDefaults.buttonColors(containerColor = rock.onTurn, contentColor = Color.White) else ButtonDefaults.buttonColors()
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 58.dp), enabled, colors = colors, shape = RoundedCornerShape(29.dp)) { ButtonContent(text, icon) }
}

/** Everything else there is to do. @param danger something is gone afterwards */
@Composable
fun OtherButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, danger: Boolean = false) {
    val color = if (danger) MaterialTheme.colorScheme.error else LocalContentColor.current
    OutlinedButton(
        onClick, modifier.fillMaxWidth().heightIn(min = 58.dp), enabled, shape = RoundedCornerShape(29.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color), border = BorderStroke(2.dp, color.copy(alpha = if (enabled) 1f else .3f)),
    ) { ButtonContent(text, icon) }
}

@Composable
private fun RowScope.ButtonContent(text: String, icon: ImageVector?) {
    if (icon != null) Icon(icon, null, Modifier.padding(end = 10.dp).size(24.dp))
    Text(text, Modifier.padding(vertical = 4.dp), style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
}

@Composable
fun BackButton(onBack: () -> Unit, label: String) {
    IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.Back, label) }
}

/** A heading inside a page. */
@Composable
fun Heading(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(start = 2.dp, top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
}

@Composable
fun Note(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier.padding(horizontal = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

/** A card with several things that belong together. */
@Composable
fun Group(modifier: Modifier = Modifier, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
            if (title != null) Text(title, Modifier.padding(vertical = 6.dp).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** One fact: what it is and its value. */
@Composable
fun Fact(name: String, value: String, line: Boolean = true) {
    if (line) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) { }.heightIn(min = 46.dp).padding(vertical = 10.dp), Arrangement.spacedBy(16.dp)) {
        Text(name, Modifier.weight(.8f), style = MaterialTheme.typography.titleSmall.copy(hyphens = Hyphens.Auto))
        Text(value, Modifier.weight(1.2f), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.End)
    }
}

/**
 * A row that leads somewhere or can be picked.
 *
 * @param turn the user has to do something here
 * @param selected not null makes it one of several choices
 */
@Composable
fun Item(
    icon: ImageVector, title: String, text: String?, modifier: Modifier = Modifier, turn: Boolean = false, selected: Boolean? = null,
    enabled: Boolean = true, trailing: ImageVector? = null, trailingLabel: String? = null, onClick: (() -> Unit)? = null,
) {
    val rock = LocalRock.current
    val scheme = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val click = when {
        onClick == null || !enabled -> Modifier
        selected != null -> Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
        else -> Modifier.clickable(role = Role.Button, onClick = onClick)
    }
    Surface(
        modifier.fillMaxWidth(), shape, color = if (enabled) scheme.surfaceContainerLowest else Color.Transparent,
        contentColor = if (enabled) scheme.onSurface else scheme.onSurfaceVariant,
        border = if (selected == true) BorderStroke(3.dp, scheme.primary) else if (!enabled) BorderStroke(1.dp, scheme.outlineVariant) else null,
    ) {
        Row(
            click.semantics(mergeDescendants = true) { }.heightIn(min = 72.dp).padding(horizontal = 16.dp, vertical = 12.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(44.dp).background(if (turn) rock.turn else scheme.secondaryContainer, RoundedCornerShape(16.dp)), Alignment.Center,
            ) { Icon(icon, null, tint = if (turn) rock.onTurn else scheme.onSecondaryContainer) }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                if (text != null) Text(text, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            if (trailing != null) Icon(trailing, trailingLabel)
        }
    }
}

@Composable
fun SwitchRow(title: String, text: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange).heightIn(min = 60.dp).padding(vertical = 8.dp),
        Arrangement.spacedBy(16.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            if (text != null) Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked, onCheckedChange = null, enabled = enabled)
    }
}

/** A few short choices side by side. */
@Composable
fun Segments(choices: List<String>, selected: Int, modifier: Modifier = Modifier, onSelect: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier.fillMaxWidth().padding(vertical = 6.dp).height(IntrinsicSize.Min).background(scheme.surfaceContainerHighest, RoundedCornerShape(24.dp))
            .padding(4.dp).selectableGroup(),
    ) {
        choices.forEachIndexed { i, text ->
            val on = i == selected
            Box(
                Modifier.weight(1f).fillMaxHeight().heightIn(min = 48.dp).clip(RoundedCornerShape(20.dp)).background(if (on) scheme.primary else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onSelect(i) }.padding(horizontal = 2.dp, vertical = 6.dp),
                Alignment.Center,
            ) {
                Text(
                    text, color = if (on) scheme.onPrimary else scheme.onSurface, textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium.copy(fontSize = 14.sp, lineHeight = 17.sp),
                )
            }
        }
    }
}

/** Something most people never need. */
@Composable
fun Expandable(title: String, modifier: Modifier = Modifier, startOpen: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(startOpen) }
    val turn by animateFloatAsState(if (open) 180f else 0f)
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column {
            Row(
                Modifier.fillMaxWidth().toggleable(open, role = Role.Button) { open = it }.heightIn(min = 64.dp).padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                Icon(Icons.Expand, null, Modifier.rotate(turn))
            }
            AnimatedVisibility(open) { Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 16.dp), content = content) }
        }
    }
}

/** Text of a machine: commands, logs. */
@Composable
fun MachineText(text: String, modifier: Modifier = Modifier) {
    SelectionContainer(modifier.fillMaxWidth().background(Color(0xFF0E2238), RoundedCornerShape(16.dp))) {
        Text(
            text, Modifier.padding(14.dp), color = Color(0xFFCFE6FF),
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, lineHeight = 19.sp),
        )
    }
}

/** How far through the steps of something. */
@Composable
fun StepDots(step: Int, count: Int, label: String) {
    Row(Modifier.semantics { contentDescription = label }, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        repeat(count) { i ->
            Box(
                Modifier.size(width = if (i == step) 28.dp else 8.dp, height = 8.dp)
                    .background(if (i == step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape),
            )
        }
    }
}
