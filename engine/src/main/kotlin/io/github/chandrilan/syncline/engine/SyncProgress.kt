package io.github.chandrilan.syncline.engine

import io.github.chandrilan.syncline.engine.rclone.RcloneMessage
import io.github.chandrilan.syncline.engine.rclone.RcloneStats

/** How far a run is, over all its files. */
public data class SyncProgress(
    /** The finished part of the whole run from 0 to 1. Never goes back. Null before there is anything to transfer. */
    val share: Double? = null,
    val bytes: Long = 0,
    /** What is known so far. In a two-way run the files of the second direction come on top once it starts. */
    val totalBytes: Long = 0,
    val files: Long = 0,
    val totalFiles: Long = 0,
    /** The file on its way. Stays the same until it has arrived, even if others move at the same time. */
    val current: String? = null,
    /** Where files go right now, null if that is not known yet. */
    val to: Side? = null,
    /** Null if nobody can tell. */
    val secondsLeft: Double? = null,
    val transferring: List<RcloneStats.Transfer> = emptyList(),
)

/**
 * Makes one steady progress out of what rclone reports. rclone only counts the files it has come across, and bisync
 * copies one direction after the other: its own numbers reach 100 % after the first and then fall back.
 */
internal class ProgressMeter(private val twoWay: Boolean) {
    /** How many files bisync wants to copy to each side. It says so before it starts. */
    private val queued = mutableMapOf<Side, Int>()
    private var to: Side? = null
    private var share = 0.0
    private var bytes = 0L
    private var current: String? = null

    fun read(message: RcloneMessage): SyncProgress? {
        if (twoWay) {
            QUEUED.find(message.text)?.let { queued.merge(side(it), 1, Int::plus) }
            STARTS.find(message.text)?.let { to = side(it) }
        }
        return message.stats?.let(::measure)
    }

    private fun side(match: MatchResult) = if (match.groupValues[1] == "1") Side.Local else Side.Remote

    private fun measure(stats: RcloneStats): SyncProgress {
        // What comes up later takes its part from what is left, not from what has been shown.
        val limit = limit()
        val left = stats.totalBytes - bytes
        // If everything known is done, the run is either over or about to find more.
        if (left > 0 && stats.bytes < stats.totalBytes) share += (limit - share).coerceAtLeast(0.0) * (stats.bytes - bytes).coerceAtLeast(0) / left
        bytes = maxOf(bytes, stats.bytes)
        val moving = stats.transferring.map { it.name }
        if (current !in moving) current = moving.firstOrNull() ?: current
        return SyncProgress(
            share = if (stats.totalBytes > 0) share else null,
            bytes = stats.bytes, totalBytes = stats.totalBytes,
            files = stats.transfers, totalFiles = maxOf(stats.totalTransfers, queued.values.sum().toLong()),
            current = current, to = to ?: stats.transferring.firstNotNullOfOrNull { it.to },
            // rclone only knows the time for one direction.
            secondsLeft = stats.eta.takeIf { limit == 1.0 }, transferring = stats.transferring,
        )
    }

    /** How far the direction that runs now may fill the whole: files for the phone come first. */
    private fun limit(): Double {
        if (!twoWay || to == Side.Remote) return 1.0
        // The first run queues nothing, so nobody knows how much the second direction will be.
        if (queued.isEmpty()) return .5
        return (queued[Side.Local] ?: 0).toDouble() / queued.values.sum()
    }

    private companion object {
        val QUEUED = Regex("""Queue copy to +Path([12])""")
        val STARTS = Regex("""(?:Do queued copies to|Resync is copying files to) +- +Path([12])""")
    }
}
