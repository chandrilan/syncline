package io.github.chandrilan.syncline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.ui.parts.Icons

/** The three tabs, with the bar at the bottom floating above them. */
@Composable
fun MainScreen(tab: Tab, onTab: (Tab) -> Unit, onNew: () -> Unit, content: @Composable (bottomSpace: Dp) -> Unit) {
    val below = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    Box(Modifier.fillMaxSize()) {
        content(BAR + below)
        Row(
            Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 16.dp).padding(bottom = 12.dp).widthIn(max = 520.dp).fillMaxWidth(),
            Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
        ) {
            val scheme = MaterialTheme.colorScheme
            Surface(Modifier.weight(1f), shape = RoundedCornerShape(32.dp), color = scheme.inverseSurface, contentColor = scheme.inverseOnSurface, shadowElevation = 6.dp) {
                Row(Modifier.padding(6.dp).selectableGroup()) {
                    Entry(Tab.Folders, tab, Icons.Rock, stringResource(R.string.tab_folders), onTab, Modifier.weight(1f))
                    Entry(Tab.History, tab, Icons.Clock, stringResource(R.string.tab_history), onTab, Modifier.weight(1f))
                    Entry(Tab.Storages, tab, Icons.Cloud, stringResource(R.string.tab_storages), onTab, Modifier.weight(1f))
                }
            }
            val name = stringResource(R.string.new_sync)
            Surface(
                onNew, Modifier.size(66.dp).semantics { contentDescription = name; role = Role.Button }, shape = RoundedCornerShape(24.dp), color = scheme.primary, contentColor = scheme.onPrimary,
                shadowElevation = 6.dp,
            ) { Box(contentAlignment = Alignment.Center) { Icon(Icons.Plus, null, Modifier.size(28.dp)) } }
        }
    }
}

/** What the bar covers. */
private val BAR = 90.dp

@Composable
private fun Entry(tab: Tab, current: Tab, icon: ImageVector, name: String, onTab: (Tab) -> Unit, modifier: Modifier) {
    val on = tab == current
    val scheme = MaterialTheme.colorScheme
    val color = if (on) scheme.onPrimaryContainer else scheme.inverseOnSurface
    Column(
        modifier.clip(RoundedCornerShape(26.dp)).background(if (on) scheme.primaryContainer else Color.Transparent)
            .selectable(on, role = Role.Tab) { onTab(tab) }.heightIn(min = 54.dp).padding(vertical = 6.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.height(22.dp), tint = color)
        val style = MaterialTheme.typography.labelMedium
        // There is no room for very large type, and a word that is cut off helps nobody.
        val shrink = minOf(1f, 1.2f / LocalDensity.current.fontScale)
        Text(name, color = color, maxLines = 1, style = style.copy(fontSize = style.fontSize * shrink, lineHeight = style.lineHeight * shrink))
    }
}
