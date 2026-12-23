package io.github.chandrilan.syncline.state

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.engine.Conflicts
import io.github.chandrilan.syncline.engine.rclone.RcloneStats
import java.nio.file.Paths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.update

/** A task with everything the interface says about it. */
data class Folder(
    val task: TaskEntity,
    val schedules: List<ScheduleEntity>,
    val status: FolderStatus,
    /** Files with several versions, relative to the local folder. */
    val conflicts: List<String> = emptyList(),
    val lastSuccess: Long? = null,
) {
    val nextAt: Long? get() = schedules.filter { it.enabled }.mapNotNull { it.nextAt }.minOrNull()
}

/** Reads the state of all tasks from the database, the only truth. */
class Overview(private val database: SyncDatabase, conditions: Flow<Conditions>, live: Flow<Map<Long, RcloneStats>>) {
    private val look = MutableStateFlow(0)

    /** Looks for conflicts again, after the user solved one. */
    fun lookAgain() = look.update { it + 1 }

    /** Looking into folders is slow, so not with every step of the progress. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private val conflicts: Flow<Map<Long, List<String>>> = combine(
        database.tasks().observe(),
        database.runs().observeCurrent().map { runs -> runs.filter { it.state != RunState.Running }.map { it.id to it.state } }.distinctUntilChanged(),
        look,
    ) { tasks, _, _ -> tasks }.mapLatest { tasks ->
        tasks.filter { it.direction == Direction.TwoWay }.associate { task -> task.id to openConflicts(task) }
    }.flowOn(Dispatchers.IO).distinctUntilChanged()

    private suspend fun openConflicts(task: TaskEntity): List<String> {
        val folder = Paths.get(task.localPath)
        return database.runs().conflictPaths(task.id).filter { Conflicts.versions(folder, it).size > 1 }
    }

    private val plans = combine(database.schedules().observe(), database.runs().observeLastSuccess()) { schedules, successes ->
        schedules.groupBy { it.taskId } to successes.associate { it.taskId to it.at }
    }

    private val now = combine(conditions, live, ::Pair)

    val folders: Flow<List<Folder>> =
        combine(database.tasks().observe(), plans, database.runs().observeCurrent(), conflicts, now) { tasks, (schedules, successes), runs, conflicts, (conditions, live) ->
            val byTask = runs.groupBy { it.taskId }
            tasks.map { task ->
                val own = schedules[task.id].orEmpty()
                val open = conflicts[task.id].orEmpty()
                val byItself = task.watch || own.any { it.enabled }
                Folder(task, own, Statuses.of(task, byTask[task.id].orEmpty(), byItself, open.size, conditions, live), open, successes[task.id])
            }
        }.distinctUntilChanged()
}
