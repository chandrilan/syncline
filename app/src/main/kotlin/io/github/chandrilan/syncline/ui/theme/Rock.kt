package io.github.chandrilan.syncline.ui.theme

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * The shape of the layers: a syncline, which is a trough that rock was folded into. Plain numbers, shared by the
 * start page and the widget.
 *
 * All lengths are in the same unit, [unit] is how many of them make one dp.
 */
class Rock(private val width: Float, private val unit: Float) {
    /**
     * The upper edge of a layer.
     *
     * @param index from the top, bends every layer a little differently
     * @param depth of the trough
     * @param swing how far the trough hangs off its place right now
     * @param phase of the ripples of a running sync, null if it rests
     * @param fault whether the layer is broken and its right part pushed up
     */
    fun edge(x: Float, index: Int, depth: Float, swing: Float = 0f, phase: Float? = null, fault: Boolean = false): Float {
        val u = x / width
        val trough = exp(-(u - TROUGH) * (u - TROUGH) / .03f) * (depth + swing)
        val bend = sin(u * 6f + index * 1.3f) * 2.5f * unit
        val ripple = if (phase == null) 0f else sin(u * 14f - phase * 2f * PI.toFloat()) * 2.5f * unit
        val push = if (fault && u > FAULT) -FAULT_HEIGHT * unit else 0f
        return trough + bend + ripple + push
    }

    /** Where to draw, with both sides of a fault close together so that it is a clean break. */
    fun stops(fault: Boolean): List<Float> {
        val step = 8f * unit
        val plain = generateSequence(0f) { it + step }.takeWhile { it < width }.toList() + width
        if (!fault) return plain
        val at = width * FAULT
        return (plain + listOf(at, at + 6f * unit)).sorted()
    }

    companion object {
        /** Position of the trough and of a fault, as a share of the width. */
        const val TROUGH = .76f
        const val FAULT = .62f
        const val FAULT_HEIGHT = 22f

        /** How deep a trough may be that a layer of this height still has room for its text. */
        fun depth(layerHeight: Float, unit: Float): Float = minOf(44f * unit, layerHeight * .36f)
    }
}
