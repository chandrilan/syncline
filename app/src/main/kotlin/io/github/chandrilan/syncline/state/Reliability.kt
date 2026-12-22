package io.github.chandrilan.syncline.state

import io.github.chandrilan.syncline.data.Cause
import io.github.chandrilan.syncline.data.EventEntity
import io.github.chandrilan.syncline.data.EventKind
import kotlin.time.Duration.Companion.days

/**
 * The last two weeks in numbers: did everything start in time, and were both sides the same?
 *
 * @property since when the first of [starts] and [comparisons] happened, null if there is nothing yet
 * @property starts how often a schedule started something, [inTime] of them when it should
 * @property incidents everything that was late or stuck, or where files differed. Latest first
 */
data class Reliability(val since: Long?, val days: Int, val starts: Int, val inTime: Int, val comparisons: Int, val incidents: List<EventEntity>) {
    enum class Verdict { Nothing, Collecting, Good, Unexplained, Differing }

    val verdict: Verdict
        get() = when {
            incidents.any { it.differing > 0 } -> Verdict.Differing
            incidents.any { it.cause == Cause.Unknown } -> Verdict.Unexplained
            since == null -> Verdict.Nothing
            // Without a comparison nobody knows whether anything got lost.
            days < WINDOW_DAYS || comparisons == 0 -> Verdict.Collecting
            else -> Verdict.Good
        }

    companion object {
        const val WINDOW_DAYS = 14

        /** @param events of all tasks, in any order */
        fun of(events: List<EventEntity>, now: Long): Reliability {
            val window = WINDOW_DAYS.days.inWholeMilliseconds
            val recent = events.filter { it.at > now - window }.sortedByDescending { it.at }
            val starts = recent.filter { it.kind == EventKind.Start }
            val since = events.minOfOrNull { it.at }
            return Reliability(
                since = since?.coerceAtLeast(now - window),
                days = if (since == null) 0 else ((now - since).coerceIn(0, window) / 1.days.inWholeMilliseconds).toInt(),
                starts = starts.size,
                inTime = starts.count { it.cause == null },
                comparisons = recent.count { it.kind == EventKind.Comparison },
                incidents = recent.filter { it.cause != null || it.differing > 0 || it.kind == EventKind.Stuck },
            )
        }
    }
}
