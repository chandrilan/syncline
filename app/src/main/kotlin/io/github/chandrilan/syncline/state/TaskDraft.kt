package io.github.chandrilan.syncline.state

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.ScheduleKind
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.engine.ConflictRule
import io.github.chandrilan.syncline.sync.approvalKey
import kotlinx.serialization.Serializable

/** What starts a task. */
enum class Start { NewFiles, Interval, Daily, ByHand }

/** A task while the user fills it in. Can be stored as text, so nothing is lost when Android closes the app. */
@Serializable
data class TaskDraft(
    val name: String = "",
    val localPath: String? = null,
    val remote: String = "",
    val remotePath: String? = null,
    val direction: Direction? = null,
    val delete: Boolean = false,
    val start: Start? = null,
    val intervalMinutes: Int = 30,
    val minuteOfDay: Int = 3 * 60,
    val wifiOnly: Boolean = true,
    val chargingOnly: Boolean = false,
    val conflicts: ConflictRule = ConflictRule.KeepBoth,
    val filters: String = DEFAULT_FILTERS,
    val maxDeletePercent: Int = TaskEntity.DEFAULT_MAX_DELETE_PERCENT,
    val keepBackups: Boolean = true,
    val followUp: Long? = null,
) {
    /** The first line that is no filter, or null. */
    val wrongFilter: String?
        get() = filters.lines().firstOrNull { it.isNotBlank() && !((it.startsWith("+ ") || it.startsWith("- ")) && it.drop(2).isNotBlank()) }

    val hasFolders: Boolean get() = localPath != null && remotePath != null && remote.isNotEmpty()
    val isComplete: Boolean get() = hasFolders && direction != null && start != null && wrongFilter == null

    /** @param old the task that is changed, or null for a new one */
    fun toTask(old: TaskEntity? = null): TaskEntity {
        require(isComplete) { "the draft is not complete" }
        val base = old ?: TaskEntity(name = "", localPath = "", remote = "", remotePath = "", direction = Direction.Upload)
        val direction = requireNotNull(direction)
        val new = base.copy(
            name = name.trim().ifEmpty { localPath!!.substringAfterLast('/') },
            localPath = localPath!!, remote = remote, remotePath = remotePath!!.trim('/'),
            direction = direction, delete = delete && direction != Direction.TwoWay,
            conflicts = conflicts, filters = filters.lines().filter { it.isNotBlank() }.joinToString("\n") { it.trim() },
            maxDeletePercent = maxDeletePercent, followUp = followUp,
            watch = start == Start.NewFiles, watchWifiOnly = wifiOnly, watchChargingOnly = chargingOnly,
        )
        // The user allowed deletions in the old folders, not in these.
        return if (new.approvalKey() == base.approvalKey()) new else new.copy(approvedDeletes = null)
    }

    /** @param old the schedule that is changed, if there was one */
    fun toSchedule(taskId: Long, old: ScheduleEntity? = null): ScheduleEntity? {
        val kind = when (start) {
            Start.Interval -> ScheduleKind.Interval
            Start.Daily -> ScheduleKind.Daily
            else -> return null
        }
        return ScheduleEntity(old?.id ?: 0, taskId, kind, minuteOfDay, intervalMinutes, wifiOnly, chargingOnly)
    }

    /** Whether what a preview once showed does not hold any more. */
    fun needsNewPreview(old: TaskEntity): Boolean = toTask(old).approvalKey() != old.approvalKey()

    companion object {
        const val DEFAULT_FILTERS = "- .thumbnails/**\n- .trashed-*\n- .pending-*"
        val INTERVALS = listOf(15, 30, 60, 360)

        fun of(folder: Folder): TaskDraft {
            val task = folder.task
            val schedule = folder.schedules.firstOrNull()
            return TaskDraft(
                name = task.name, localPath = task.localPath, remote = task.remote, remotePath = task.remotePath, direction = task.direction, delete = task.delete,
                start = when {
                    schedule?.kind == ScheduleKind.Daily -> Start.Daily
                    schedule != null -> Start.Interval
                    task.watch -> Start.NewFiles
                    else -> Start.ByHand
                },
                intervalMinutes = schedule?.intervalMinutes?.takeIf { it > 0 } ?: 30,
                minuteOfDay = schedule?.takeIf { it.kind == ScheduleKind.Daily }?.minuteOfDay ?: (3 * 60),
                wifiOnly = schedule?.wifiOnly ?: task.watchWifiOnly, chargingOnly = schedule?.chargingOnly ?: task.watchChargingOnly,
                conflicts = task.conflicts, filters = task.filters, maxDeletePercent = task.maxDeletePercent,
                keepBackups = task.localBackup != null || task.remoteBackup != null, followUp = task.followUp,
            )
        }
    }
}
