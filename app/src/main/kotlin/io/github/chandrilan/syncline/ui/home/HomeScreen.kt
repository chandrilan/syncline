package io.github.chandrilan.syncline.ui.home

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.state.Headline
import io.github.chandrilan.syncline.state.Statuses
import io.github.chandrilan.syncline.ui.folder.FolderAction
import io.github.chandrilan.syncline.ui.parts.Icons
import io.github.chandrilan.syncline.ui.parts.Traffic
import io.github.chandrilan.syncline.ui.parts.filesText
import io.github.chandrilan.syncline.ui.parts.ago
import io.github.chandrilan.syncline.ui.parts.headlineTitle
import io.github.chandrilan.syncline.ui.parts.isLargeType
import io.github.chandrilan.syncline.ui.parts.statusIcon
import io.github.chandrilan.syncline.ui.parts.statusText
import io.github.chandrilan.syncline.ui.parts.targets
import io.github.chandrilan.syncline.ui.parts.timeLeft
import io.github.chandrilan.syncline.ui.theme.LocalMotion
import io.github.chandrilan.syncline.ui.theme.LocalRock
import io.github.chandrilan.syncline.ui.theme.Rock
import kotlin.math.PI
import kotlin.math.sin

/**
 * The start page. Every folder is a layer of rock: it flows while it syncs and breaks when it needs the user.
 *
 * @param bottomSpace what the bar at the bottom covers
 * @param layerModifier lets a layer grow into the page of its folder
 */
@Composable
fun HomeScreen(
    folders: List<Folder>, onOpen: (Folder) -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier, bottomSpace: Dp = 96.dp,
    layerModifier: @Composable (Folder) -> Modifier = { Modifier }, onAction: (Folder, FolderAction) -> Unit = { _, _ -> },
) {
    val rock = LocalRock.current
    // Whoever needs the user comes first, so nobody has to scroll for it.
    val sorted = remember(folders) { folders.sortedByDescending { it.status.isYourTurn } }
    // Large type needs more room.
    val scale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val least = 92.dp * scale

    /** @param fills whether the layers share the room, otherwise each is as low as it can be */
    @Composable
    fun Layers(room: Dp, fills: Boolean, scroll: Modifier) {
        val count = sorted.size.coerceAtLeast(if (sorted.isEmpty()) RESTING_LAYERS else 1)
        val layer = if (fills) ((room - TOP - bottomSpace) / count).coerceAtLeast(least) else least
        // Whoever is at work gets room to show it.
        val extra = (if (isLargeType()) 82.dp else 58.dp) * scale
        val heights = List(count) { i -> animateDpAsState(if (sorted.getOrNull(i)?.status is FolderStatus.Running) maxOf(layer, least + extra) else layer).value }
        val total = maxOf(room, heights.fold(TOP + bottomSpace) { sum, height -> sum + height })
        val touches = remember(sorted.map { it.task.id }) { sorted.map { MutableInteractionSource() } }
        Column(
            scroll.fillMaxWidth().height(total).layers(sorted, heights, touches).padding(top = TOP),
        ) {
            sorted.forEachIndexed { i, folder ->
                LayerText(folder, touches[i], layerModifier(folder).height(heights[i]), { onOpen(folder) }) { onAction(folder, it) }
            }
        }
    }
    BoxWithConstraints(modifier.fillMaxSize().background(rock.sky)) {
        if (maxHeight < LOW * scale) {
            // A phone on its side or very large type: the head would leave nothing for the folders, so it scrolls along.
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Head(folders, onSettings)
                Layers(this@BoxWithConstraints.maxHeight, fills = false, Modifier)
            }
        } else Column {
            Head(folders, onSettings)
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) { Layers(maxHeight, fills = true, Modifier.verticalScroll(rememberScrollState())) }
        }
    }
}

private val TOP = 34.dp
private val LOW = 480.dp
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
            Column(Modifier.padding(end = 10.dp)) {
                // Not the text below: it says how long ago, and a screen reader would speak up every minute.
                Text(headlineTitle(LocalResources.current, headline, folders), Modifier.semantics { liveRegion = LiveRegionMode.Polite; heading() }, style = MaterialTheme.typography.displaySmall)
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
private fun LayerText(folder: Folder, touch: MutableInteractionSource, modifier: Modifier, onClick: () -> Unit, onAction: (FolderAction) -> Unit) {
    val rock = LocalRock.current
    val status = folder.status
    val color = if (status.isYourTurn) rock.onTurn else rock.onLayer
    var menu by remember { mutableStateOf(false) }
    Column(
        // The rock itself shows the touch, a rectangle would not fit its shape.
        modifier.fillMaxWidth()
            .combinedClickable(
                touch, indication = null, role = Role.Button, onLongClickLabel = stringResource(R.string.more_actions), onLongClick = { menu = true }, onClick = onClick,
            )
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).padding(horizontal = 22.dp).padding(top = 6.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Icon(statusIcon(status, folder.task.direction), null, tint = color)
            Column(Modifier.weight(1f)) {
                Text(folder.task.name, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleLarge)
                Text(statusText(status), color = color, maxLines = 2, style = MaterialTheme.typography.bodySmall)
            }
            val done = (status as? FolderStatus.Running)?.live?.share
            if (done != null) Text(stringResource(R.string.percent, (done * 100).toInt()), color = color, style = MaterialTheme.typography.headlineMedium)
        }
        if (status is FolderStatus.Running) {
            Traffic(targets(folder.task.direction, status.live), color)
            val file = status.live?.current?.substringAfterLast('/')
            val left = timeLeft(status.live)
            if (isLargeType()) {
                if (status.run.totalTransfers > 0) Text(filesText(status.run), color = color, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                if (left != null) Text(left, color = color, maxLines = 1, style = MaterialTheme.typography.bodySmall)
            } else Row {
                if (status.run.totalTransfers > 0) Text(filesText(status.run) + if (file == null) "" else " · ", color = color, maxLines = 1, style = MaterialTheme.typography.bodySmall)
                Text(file.orEmpty(), Modifier.weight(1f), color = color, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodySmall)
                left?.let { Text(it, Modifier.padding(start = 14.dp), color = color, maxLines = 1, style = MaterialTheme.typography.bodySmall) }
            }
        }
        LayerMenu(folder, menu, { menu = false }, onAction)
    }
}

/** What people want to do with a folder without opening it first. */
@Composable
private fun LayerMenu(folder: Folder, open: Boolean, onDismiss: () -> Unit, onAction: (FolderAction) -> Unit) {
    DropdownMenu(open, onDismiss, offset = DpOffset(22.dp, 0.dp)) {
        @Composable
        fun entry(action: FolderAction, text: Int, icon: ImageVector, danger: Boolean = false) {
            val color = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
            DropdownMenuItem(
                text = { Text(stringResource(text), color = color) }, onClick = { onDismiss(); onAction(action) }, leadingIcon = { Icon(icon, null, tint = color) },
            )
        }
        if (folder.status is FolderStatus.Running) entry(FolderAction.Stop, R.string.stop, Icons.Stop) else entry(FolderAction.Sync, R.string.sync_now, Icons.Play)
        if (folder.task.paused) entry(FolderAction.Resume, R.string.resume, Icons.Bolt) else entry(FolderAction.Pause, R.string.pause, Icons.Pause)
        entry(FolderAction.Preview, R.string.preview, Icons.Eye)
        entry(FolderAction.Edit, R.string.edit, Icons.Edit)
        entry(FolderAction.Delete, R.string.delete_sync, Icons.Delete, danger = true)
    }
}

/** Draws the rock. Reads everything that moves only while drawing, and nothing moves while nothing happens. */
@Composable
private fun Modifier.layers(folders: List<Folder>, heights: List<Dp>, touches: List<MutableInteractionSource>): Modifier {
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
        val share = (folder.status as? FolderStatus.Running)?.let { it.live?.share?.toFloat() ?: 0f }
        val shown by animateFloatAsState(share ?: 0f)
        if (share == null) null else shown
    }
    val touched = touches.map { source ->
        val pressed by source.collectIsPressedAsState()
        val focused by source.collectIsFocusedAsState()
        animateFloatAsState(if (pressed || focused) .14f else 0f)
    }
    return drawWithCache {
        val shape = Rock(size.width, density)
        val depth = Rock.depth(heights.min().toPx(), density)
        val tops = heights.runningFold(TOP.toPx()) { top, height -> top + height.toPx() }
        val path = Path()
        val part = Path()
        val fill = if (rock.onLayer.luminance() < .5f) Color.White.copy(alpha = .42f) else Color.White.copy(alpha = .13f)
        onDrawBehind {
            for (i in heights.indices) {
                val folder = folders.getOrNull(i)
                val status = folder?.status
                val running = status is FolderStatus.Running
                val turn = status?.isYourTurn == true
                val base = tops[i] - 12.dp.toPx()
                fun y(x: Float) = base + shape.edge(x, i, depth, swing.value * density, if (running) phase.value else null, turn)
                val stops = shape.stops(turn)
                path.rewind()
                path.moveTo(0f, y(0f))
                for (x in stops) path.lineTo(x, y(x))
                path.lineTo(size.width, size.height)
                path.lineTo(0f, size.height)
                path.close()
                drawPath(path, if (turn) rock.turn else rock.layers[i % rock.layers.size])
                val share = shares.getOrNull(i)
                if (share != null) {
                    // What is done fills the layer like water, up to a front that moves.
                    val end = share * size.width
                    // The lowest layer reaches down to the end.
                    val bottom = if (i == heights.lastIndex) size.height else tops[i + 1] + depth + 12.dp.toPx()
                    fun front(y: Float) = end + sin(y / 13.dp.toPx() + phase.value * 2 * PI.toFloat()) * 3.dp.toPx()
                    part.rewind()
                    part.moveTo(0f, bottom)
                    part.lineTo(0f, y(0f))
                    for (x in stops) if (x < end) part.lineTo(x, y(x))
                    var down = y(end)
                    while (down < bottom) {
                        part.lineTo(front(down), down)
                        down += 4.dp.toPx()
                    }
                    part.close()
                    clipPath(path) { drawPath(part, fill) }
                }
                val touch = touched.getOrNull(i)?.value ?: 0f
                if (touch > 0f) drawPath(path, (if (turn) rock.onTurn else rock.onLayer).copy(alpha = touch))
            }
        }
    }
}
