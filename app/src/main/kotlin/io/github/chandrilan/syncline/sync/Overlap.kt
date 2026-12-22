package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.Trigger

/** What to do with the runs that a task already has when another one is asked for. */
class Overlap(
    /** Does the work of the new run as well, which is then not needed. */
    val use: RunEntity?,
    /** Waiting runs that the new one replaces. Never one that is at work. */
    val drop: List<RunEntity>,
) {
    companion object {
        /**
         * @param unfinished the runs of the task that wait, run or were interrupted
         * @param planned the ids of those that Android will start
         */
        fun of(new: RunEntity, unfinished: List<RunEntity>, planned: Set<Long>): Overlap {
            val same = unfinished.filter { it.preview == new.preview }
            val running = same.firstOrNull { it.state == RunState.Running }
            if (new.trigger == Trigger.Manual && running != null) return Overlap(running, emptyList())

            // An interrupted run without a plan is history, a waiting one got lost, for example by a force stop.
            val waiting = same.filter { it.state != RunState.Running && it.id in planned }
            val lost = same.filter { it.state == RunState.Waiting && it.id !in planned }
            // The user does not want to wait for whatever the others wait for.
            if (new.trigger == Trigger.Manual) return Overlap(null, waiting + lost)
            val use = waiting.firstOrNull { it.waitsForNoMoreThan(new) }
            if (use != null) return Overlap(use, lost)
            return Overlap(null, waiting.filter { new.waitsForNoMoreThan(it) } + lost)
        }

        private fun RunEntity.waitsForNoMoreThan(other: RunEntity) =
            (!wifiOnly || other.wifiOnly) && (!chargingOnly || other.chargingOnly)
    }
}
