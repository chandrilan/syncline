package io.github.chandrilan.syncline.data

import android.content.Context
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Delete
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Update
import androidx.sqlite.driver.AndroidSQLiteDriver
import kotlinx.coroutines.flow.Flow

@Dao
interface TaskDao {
    @Insert
    suspend fun add(task: TaskEntity): Long

    @Update
    suspend fun update(task: TaskEntity)

    @Delete
    suspend fun delete(task: TaskEntity)

    @Query("SELECT * FROM task WHERE id = :id")
    suspend fun get(id: Long): TaskEntity?

    @Query("SELECT * FROM task ORDER BY name")
    suspend fun all(): List<TaskEntity>

    @Query("SELECT * FROM task ORDER BY name")
    fun observe(): Flow<List<TaskEntity>>

    /** Stops or allows the automatic runs of every task on a storage, as they share the login. */
    @Query("UPDATE task SET loginRejected = :rejected WHERE remote = :remote")
    suspend fun setLoginRejected(remote: String, rejected: Boolean)
}

@Dao
interface ScheduleDao {
    @Insert
    suspend fun add(schedule: ScheduleEntity): Long

    @Update
    suspend fun update(schedule: ScheduleEntity)

    @Delete
    suspend fun delete(schedule: ScheduleEntity)

    @Query("SELECT * FROM schedule WHERE id = :id")
    suspend fun get(id: Long): ScheduleEntity?

    @Query("SELECT * FROM schedule")
    suspend fun all(): List<ScheduleEntity>
}

@Dao
interface RunDao {
    @Insert
    suspend fun add(run: RunEntity): Long

    @Update
    suspend fun update(run: RunEntity)

    @Query("SELECT * FROM run WHERE id = :id")
    suspend fun get(id: Long): RunEntity?

    @Query("SELECT * FROM run WHERE taskId = :taskId ORDER BY id DESC LIMIT 1")
    suspend fun latest(taskId: Long): RunEntity?

    /** Runs that are not over, or that Android stopped and may start again. */
    @Query("SELECT * FROM run WHERE taskId = :taskId AND state IN ('Waiting', 'Running', 'Interrupted') ORDER BY id DESC")
    suspend fun unfinished(taskId: Long): List<RunEntity>

    /** The latest run before [runId] that succeeded or whose problem the user was told. */
    @Query("SELECT * FROM run WHERE taskId = :taskId AND id < :runId AND NOT preview AND (state = 'Succeeded' OR told) ORDER BY id DESC LIMIT 1")
    suspend fun lastNews(taskId: Long, runId: Long): RunEntity?

    @Query("UPDATE run SET told = 1 WHERE id = :id")
    suspend fun setTold(id: Long)

    @Query("SELECT * FROM run WHERE taskId = :taskId ORDER BY id DESC")
    fun observe(taskId: Long): Flow<List<RunEntity>>

    @Query("UPDATE run SET bytes = :bytes, totalBytes = :totalBytes, transfers = :transfers, totalTransfers = :totalTransfers WHERE id = :id AND state = 'Running'")
    suspend fun progress(id: Long, bytes: Long, totalBytes: Long, transfers: Long, totalTransfers: Long)

    /** For the start of the app: whatever still counts as running was cut off with the old process and is owed. */
    @Query("UPDATE run SET state = 'Waiting' WHERE state = 'Running'")
    suspend fun closeLeftovers()

    @Query("SELECT * FROM run WHERE state = 'Waiting' ORDER BY id")
    suspend fun waiting(): List<RunEntity>

    @Query("SELECT EXISTS (SELECT 1 FROM run WHERE state = 'Running')")
    suspend fun isAnyRunning(): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addChanges(changes: List<ChangeEntity>)

    @Query("SELECT * FROM change WHERE runId = :runId ORDER BY path")
    suspend fun changes(runId: Long): List<ChangeEntity>

    /** Keeps the history from growing forever. */
    @Query("DELETE FROM run WHERE taskId = :taskId AND id NOT IN (SELECT id FROM run WHERE taskId = :taskId ORDER BY id DESC LIMIT :keep)")
    suspend fun prune(taskId: Long, keep: Int)
}

/** The only truth about tasks, their state and their progress. */
@Database(entities = [TaskEntity::class, ScheduleEntity::class, RunEntity::class, ChangeEntity::class], version = 1)
abstract class SyncDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
    abstract fun schedules(): ScheduleDao
    abstract fun runs(): RunDao

    companion object {
        /** @param name of the database file, or null to keep it in memory for a test */
        fun open(context: Context, name: String? = "syncline.db"): SyncDatabase {
            val builder =
                if (name == null) Room.inMemoryDatabaseBuilder<SyncDatabase>(context)
                else Room.databaseBuilder<SyncDatabase>(context, name)
            return builder.setDriver(AndroidSQLiteDriver()).build()
        }
    }
}
