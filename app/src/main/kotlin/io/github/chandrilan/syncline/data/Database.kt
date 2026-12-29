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
import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.AndroidSQLiteDriver
import androidx.sqlite.execSQL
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

    @Query("SELECT * FROM task WHERE id = :id")
    fun observe(id: Long): Flow<TaskEntity?>

    /** For a task that is going to be deleted. */
    @Query("UPDATE task SET followUp = NULL WHERE followUp = :id")
    suspend fun forgetFollowUp(id: Long)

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

    @Query("SELECT * FROM schedule")
    fun observe(): Flow<List<ScheduleEntity>>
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

    /** What each task does now or did last, without previews. A waiting run can be newer than the one at work. */
    @Query("SELECT * FROM run WHERE NOT preview AND (state = 'Running' OR id IN (SELECT MAX(id) FROM run WHERE NOT preview GROUP BY taskId)) ORDER BY id")
    fun observeCurrent(): Flow<List<RunEntity>>

    @Query("SELECT taskId, MAX(finishedAt) AS at FROM run WHERE NOT preview AND state = 'Succeeded' GROUP BY taskId")
    fun observeLastSuccess(): Flow<List<LastSuccess>>

    /** The history of all tasks, latest first. */
    @Query("SELECT * FROM run WHERE NOT preview ORDER BY id DESC LIMIT :limit")
    fun observeHistory(limit: Int): Flow<List<RunEntity>>

    @Query("SELECT * FROM run WHERE id = :id")
    fun observeRun(id: Long): Flow<RunEntity?>

    @Query("SELECT id FROM run")
    suspend fun ids(): List<Long>

    /** The runs that could not sync everything, though nothing else may have happened in them. */
    @Query("SELECT DISTINCT runId FROM change WHERE kind = 'LeftOut'")
    fun observeLeftOut(): Flow<List<Long>>

    /** Files that both sides changed, according to the runs that are still known. */
    @Query("SELECT DISTINCT change.path FROM change JOIN run ON run.id = change.runId WHERE run.taskId = :taskId AND NOT run.preview AND change.kind = 'Conflict' ORDER BY change.path")
    suspend fun conflictPaths(taskId: Long): List<String>

    @Query("UPDATE run SET bytes = :bytes, totalBytes = :totalBytes, transfers = :transfers, totalTransfers = :totalTransfers WHERE id = :id AND state = 'Running'")
    suspend fun progress(id: Long, bytes: Long, totalBytes: Long, transfers: Long, totalTransfers: Long)

    /**
     * For the start of the app: whatever still counts as running was cut off with the old process and is owed.
     * [now] stays with it as the time it ended, which tells it from a run that never began.
     */
    @Query("UPDATE run SET state = 'Waiting', finishedAt = :now WHERE state = 'Running'")
    suspend fun closeLeftovers(now: Long)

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

@Dao
interface EventDao {
    @Insert
    suspend fun add(event: EventEntity): Long

    @Query("SELECT * FROM event ORDER BY id DESC")
    fun observe(): Flow<List<EventEntity>>

    @Query("SELECT * FROM event WHERE taskId = :taskId ORDER BY id")
    suspend fun of(taskId: Long): List<EventEntity>

    @Query("SELECT * FROM event WHERE taskId = :taskId AND kind = :kind ORDER BY id DESC LIMIT 1")
    suspend fun latest(taskId: Long, kind: EventKind): EventEntity?

    /** When the user was last told about something of this [kind]. */
    @Query("SELECT MAX(at) FROM event WHERE taskId = :taskId AND kind = :kind AND told")
    suspend fun lastTold(taskId: Long, kind: EventKind): Long?

    @Query("DELETE FROM event WHERE at < :before")
    suspend fun prune(before: Long)
}

/** When a task last succeeded. */
data class LastSuccess(val taskId: Long, val at: Long?)

/** The only truth about tasks, their state and their progress. */
@Database(entities = [TaskEntity::class, ScheduleEntity::class, RunEntity::class, ChangeEntity::class, EventEntity::class], version = 2)
abstract class SyncDatabase : RoomDatabase() {
    abstract fun tasks(): TaskDao
    abstract fun schedules(): ScheduleDao
    abstract fun runs(): RunDao
    abstract fun events(): EventDao

    companion object {
        /** Adds the notes about reliability. */
        private val FROM_1_TO_2 = object : Migration(1, 2) {
            override suspend fun migrate(connection: SQLiteConnection) {
                connection.execSQL(
                    "CREATE TABLE IF NOT EXISTS `event` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `taskId` INTEGER NOT NULL, `kind` TEXT NOT NULL, " +
                        "`at` INTEGER NOT NULL, `dueAt` INTEGER, `cause` TEXT, `skipped` INTEGER NOT NULL, `files` INTEGER NOT NULL, `differing` INTEGER NOT NULL, " +
                        "`paths` TEXT NOT NULL, `told` INTEGER NOT NULL, FOREIGN KEY(`taskId`) REFERENCES `task`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                )
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_event_taskId` ON `event` (`taskId`)")
                connection.execSQL("CREATE INDEX IF NOT EXISTS `index_event_at` ON `event` (`at`)")
            }
        }

        /** @param name of the database file, or null to keep it in memory for a test */
        fun open(context: Context, name: String? = "syncline.db"): SyncDatabase {
            val builder =
                if (name == null) Room.inMemoryDatabaseBuilder<SyncDatabase>(context)
                else Room.databaseBuilder<SyncDatabase>(context, name)
            return builder.setDriver(AndroidSQLiteDriver()).addMigrations(FROM_1_TO_2).build()
        }
    }
}
