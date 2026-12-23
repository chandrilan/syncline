package io.github.chandrilan.syncline.ui.parts

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.chandrilan.syncline.R
import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.engine.Side
import io.github.chandrilan.syncline.engine.rclone.RcloneStats
import io.github.chandrilan.syncline.ui.theme.LocalMotion

/** Where files go right now. Before the first one is on its way: wherever they may go. */
fun targets(direction: Direction, live: RcloneStats?): Set<Side> {
    val usual = when (direction) {
        Direction.Upload -> setOf(Side.Remote)
        Direction.Download -> setOf(Side.Local)
        Direction.TwoWay -> setOf(Side.Local, Side.Remote)
    }
    return live?.transferring.orEmpty().mapNotNullTo(mutableSetOf()) { it.to }.ifEmpty { usual }
}

/** The phone on the left, the cloud on the right and between them what flows. */
@Composable
fun Traffic(targets: Set<Side>, color: Color, modifier: Modifier = Modifier) {
    val phase: State<Float> =
        if (LocalMotion.current) rememberInfiniteTransition().animateFloat(0f, 1f, infiniteRepeatable(tween(700, easing = LinearEasing)))
        else remember { mutableFloatStateOf(0f) }
    Row(modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Icon(Icons.Phone, null, tint = color)
        Canvas(Modifier.weight(1f).height(24.dp)) {
            val gap = 14.dp.toPx()
            val lanes = targets.sortedDescending()
            lanes.forEachIndexed { i, target ->
                val y = size.height / 2 + (i - (lanes.size - 1) / 2f) * 11.dp.toPx()
                // Dots move against the phase of their pattern.
                val shift = if (target == Side.Remote) -phase.value else phase.value
                drawLine(color, Offset(0f, y), Offset(size.width, y), 5.dp.toPx(), StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(.1f, gap), shift * (gap + .1f)))
            }
        }
        Icon(Icons.Cloud, null, tint = color)
    }
}

/** "about 6 min. left", or null if rclone cannot tell. */
@Composable
fun timeLeft(live: RcloneStats?): String? {
    val seconds = live?.eta?.toLong() ?: return null
    val minutes = ((seconds + 59) / 60).toInt()
    return when {
        seconds < 45 -> stringResource(R.string.left_moment)
        minutes < 90 -> pluralStringResource(R.plurals.left_minutes, minutes, minutes)
        else -> ((minutes + 30) / 60).let { pluralStringResource(R.plurals.left_hours, it, it) }
    }
}
