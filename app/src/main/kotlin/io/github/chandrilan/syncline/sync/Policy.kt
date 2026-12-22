package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.Trigger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/** What happens after a run. */
object Policy {
    /**
     * How long to wait before the same run is tried again, or null if only the user or the next schedule should.
     *
     * A rejected login is never retried: after about ten wrong ones Nextcloud locks the address for half an hour.
     */
    fun retryIn(run: RunEntity): Duration? {
        if (run.preview || run.state != RunState.Blocked && run.state != RunState.Failed) return null
        // rclone that ends without a word was killed, as Android does when memory runs short.
        val killed = run.reason == Reason.Other && run.message.isNullOrEmpty()
        val delays = if (killed) listOf(3, 15, 60).map { it.minutes } else when (run.reason) {
            // The lock of a killed run expires after two minutes, another run ends some time.
            Reason.Locked -> List(5) { 3.minutes }
            Reason.AlreadyRunning -> List(30) { 2.minutes }
            Reason.Network, Reason.ChangedMeanwhile, Reason.RcloneNotStarted -> listOf(1, 5, 15, 30, 60, 60).map { it.minutes }
            Reason.TooManyRequests -> listOf(35, 60).map { it.minutes }
            else -> emptyList()
        }
        return delays.getOrNull(run.attempt)
    }

    /** Whether the user should hear about it. Waiting for a lock or for another run is nothing to report. */
    fun isProblem(run: RunEntity): Boolean =
        !run.preview && (run.state == RunState.Blocked || run.state == RunState.Failed) &&
            run.reason != Reason.AlreadyRunning && run.reason != Reason.Locked

    /** Whether to report a success. Runs that found nothing to do stay silent. */
    fun isWorthTelling(run: RunEntity): Boolean =
        !run.preview && run.state == RunState.Succeeded &&
            (run.trigger == Trigger.Manual || run.created + run.updated + run.deleted + run.conflicts > 0)
}
