package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.TaskEntity

/** Tasks that start one after the other. */
object FollowUps {
    /** Whether [next] may start after [task]. Not if that leads back to [task], or the runs would never end. */
    fun isAllowed(task: Long, next: Long, tasks: List<TaskEntity>): Boolean {
        val after = tasks.associate { it.id to it.followUp }
        val seen = mutableSetOf(task)
        var current: Long? = next
        while (current != null) {
            if (!seen.add(current)) return false
            current = after[current]
        }
        return true
    }
}
