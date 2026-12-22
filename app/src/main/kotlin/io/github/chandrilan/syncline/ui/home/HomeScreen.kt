package io.github.chandrilan.syncline.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.state.Headline
import io.github.chandrilan.syncline.state.Statuses
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.ago
import io.github.chandrilan.syncline.ui.parts.headlineTitle
import io.github.chandrilan.syncline.ui.parts.progress
import io.github.chandrilan.syncline.ui.parts.statusIcon
import io.github.chandrilan.syncline.ui.parts.statusText
import io.github.chandrilan.syncline.ui.theme.LocalMotion
import io.github.chandrilan.syncline.ui.theme.LocalRock
import io.github.chandrilan.syncline.ui.theme.Rock

/**
 * The start page. Every folder is a layer of rock: it flows while it syncs and breaks when it needs the user.
 *
 * @param bottomSpace what the bar at the bottom covers
 * @param layerModifier lets a layer grow into the page of its folder
 */
@Composable
fun HomeScreen(
    folders: List<Folder>, onOpen: (Folder) -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier, bottomSpace: Dp = 96.dp,
    layerModifier: @Composable (Folder) -> Modifier = { Modifier },
) {
    val rock = LocalRock.current
    // Whoever needs the user comes first, so nobody has to scroll for it.
    val sorted = remember(folders) { folders.sortedByDescending { it.status.isYourTurn } }
    Column(modifier.fillMaxSize().background(rock.sky)) {
        Head(folders, onSettings)
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            // Large type needs more room.
            val least = 92.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
            val count = sorted.size.coerceAtLeast(if (sorted.isEmpty()) RESTING_LAYERS else 1)
            val layer = ((maxHeight - TOP - bottomSpace) / count).coerceAtLeast(least)
            val total = maxOf(maxHeight, TOP + layer * count + bottomSpace)
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).height(total).layers(sorted, count, layer).padding(top = TOP),
            ) {
                for (folder in sorted) LayerText(folder, layerModifier(folder).height(layer)) { onOpen(folder) }
            }
        }
    }
}

private val TOP = 34.dp
private const val RESTING_LAYERS = 4

@Composable
private fun Head(folders: List<Folder>, onSettings: () -> Unit) {
    val rock = LocalRock.current
    CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides rock.onSky) {
        Column(
            Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                .padding(start = 22.dp, end = 12.dp, top = 6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                IconButton(onSettings, Modifier.size(48.dp)) { Icon(Icons.Settings, stringResource(R.string.settings)) }
            }
            val headline = Statuses.headline(folders.map { it.status })
            Column(Modifier.padding(end = 10.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite; heading() }) {
                Text(headlineTitle(LocalResources.current, headline, folders), style = MaterialTheme.typography.displaySmall)
                Text(text(headline, folders), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun text(headline: Headline, folders: List<Folder>): String = when (headline) {
    Headline.Empty -> stringResource(R.string.home_empty_text)
    Headline.Safe -> {
        val last = folders.mapNotNull { it.lastSuccess }.maxOrNull()
        pluralStringResource(R.plurals.home_safe_text, folders.size, folders.size, if (last == null) "" else ago(last))
    }
    Headline.Waiting -> stringResource(R.string.home_waiting_text)
    Headline.Paused -> stringResource(R.string.home_paused_text)
    Headline.NotYet -> stringResource(R.string.home_not_yet_text)
    is Headline.Running -> stringResource(R.string.home_running_text)
    is Headline.YourTurn -> stringResource(if (headline.others) R.string.home_turn_text_others else R.string.home_turn_text)
}

@Composable
private fun LayerText(folder: Folder, modifier: Modifier, onClick: () -> Unit) {
    val rock = LocalRock.current
    val color = if (folder.status.isYourTurn) rock.onTurn else rock.onLayer
    Row(
        modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = 22.dp).padding(top = 6.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        Icon(statusIcon(folder.status, folder.task.direction), null, tint = color)
        Column(Modifier.weight(1f)) {
            Text(folder.task.name, color = color, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
            Text(statusText(folder.status), color = color, maxLines = 2, style = MaterialTheme.typography.bodySmall)
        }
        val done = (folder.status as? FolderStatus.Running)?.let { progress(it.run) }
        if (done != null) Text(stringResource(R.string.percent, (done * 100).toInt()), color = color, style = MaterialTheme.typography.headlineMedium)
    }
}

/** Draws the rock. Reads everything that moves only while drawing, and nothing moves while nothing happens. */
@Composable
private fun Modifier.layers(folders: List<Folder>, count: Int, layer: Dp): Modifier {
    val rock = LocalRock.current
    val moves = LocalMotion.current
    val states = folders.map { it.status::class }
    val swing = remember { Animatable(0f) }
    LaunchedEffect(states, moves) {
        if (!moves) return@LaunchedEffect swing.snapTo(0f)
        // A change makes the rock swing and settle.
        swing.snapTo(-14f)
        swing.animateTo(0f, spring(dampingRatio = .22f, stiffness = 45f))
    }
    val runs = folders.any { it.status is FolderStatus.Running }
    val phase: State<Float> =
        if (runs && moves) rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(2_600, easing = LinearEasing), RepeatMode.Restart))
        else remember { mutableFloatStateOf(0f) }
    val shares = folders.map { folder ->
        val share = (folder.status as? FolderStatus.Running)?.let { progress(it.run) ?: 0f }
        val shown by animateFloatAsState(share ?: 0f)
        if (share == null) null else shown
    }
    return drawWithCache {
        val shape = Rock(size.width, density)
        val height = layer.toPx()
        val depth = Rock.depth(height, density)
        val path = Path()
        val stream = Path()
        val dash = 22.dp.toPx()
        onDrawBehind {
            for (i in 0 until count) {
                val folder = folders.getOrNull(i)
                val status = folder?.status
                val running = status is FolderStatus.Running
                val turn = status?.isYourTurn == true
                val base = TOP.toPx() + i * height - 12.dp.toPx()
                fun y(x: Float) = base + shape.edge(x, i, depth, swing.value * density, if (running) phase.value else null, turn)
                val stops = shape.stops(turn)
                path.rewind()
                path.moveTo(0f, y(0f))
                for (x in stops) path.lineTo(x, y(x))
                path.lineTo(size.width, size.height)
                path.lineTo(0f, size.height)
                path.close()
                drawPath(path, if (turn) rock.turn else rock.layers[i % rock.layers.size])
                val share = shares.getOrNull(i) ?: continue
                // The stream of files, as far as the sync has come.
                val end = maxOf(share, .04f) * size.width
                stream.rewind()
                stream.moveTo(0f, y(0f) + 13.dp.toPx())
                for (x in stops) if (x <= end) stream.lineTo(x, y(x) + 13.dp.toPx())
                val direction = if (folder?.task?.direction == Direction.Download) 1f else -1f
                drawPath(
                    stream, Color.White,
                    style = Stroke(5.dp.toPx(), cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(.1f, dash), direction * phase.value * 6 * dash)),
                )
            }
        }
    }
}
