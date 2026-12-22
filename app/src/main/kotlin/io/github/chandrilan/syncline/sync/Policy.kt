package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.Trigger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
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
        val byItself = run.trigger != Trigger.Manual
        val delays = if (killed) listOf(3, 15, 60).map { it.minutes } else when (run.reason) {
            // The rclone of an app that was killed may live on. Its lock expires two minutes after it ends.
            Reason.Locked -> List(5) { 3.minutes }
            // However long that one takes. These attempts are not counted.
            Reason.AlreadyRunning -> return 2.minutes
            Reason.Network, Reason.ChangedMeanwhile, Reason.RcloneNotStarted -> listOf(1, 5, 15, 30, 60, 60).map { it.minutes }
            Reason.TooManyRequests -> listOf(35, 60).map { it.minutes }
            // Something unknown may pass as well. Whoever started the run by hand wants to know at once.
            Reason.Other -> if (byItself) listOf(5, 30).map { it.minutes } else emptyList()
            else -> emptyList()
        }
        return delays.getOrNull(run.attempt)
    }

    /** The attempts that count after [done]. Waiting for another run is no failed attempt. */
    fun attemptsAfter(done: RunEntity): Int = if (done.reason == Reason.AlreadyRunning) done.attempt else done.attempt + 1

    /** Whether the user should hear about it. */
    fun isProblem(run: RunEntity): Boolean = !run.preview && (run.state == RunState.Blocked || run.state == RunState.Failed)

    /**
     * Whether a problem is worth a sound. One that stays, such as a missing folder, would otherwise make one with
     * every planned run. It is told again once a day.
     *
     * @param before the latest run before this one that succeeded or whose problem was told
     */
    fun isNews(run: RunEntity, before: RunEntity?): Boolean =
        before == null || before.state == RunState.Succeeded || run.trigger == Trigger.Manual || run.reason != before.reason ||
            (run.finishedAt ?: 0) - (before.finishedAt ?: 0) !in 0..REMIND_AFTER.inWholeMilliseconds

    /** A little less than a day, so that a daily run that fails is told every day. */
    private val REMIND_AFTER = 20.hours

    /** Whether to report a success. Runs that found nothing to do stay silent. */
    fun isWorthTelling(run: RunEntity): Boolean =
        !run.preview && run.state == RunState.Succeeded &&
            (run.trigger == Trigger.Manual || run.created + run.updated + run.deleted + run.conflicts > 0)
}
