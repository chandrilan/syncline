package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.BlockReason
import io.github.chandrilan.syncline.engine.Change
import io.github.chandrilan.syncline.engine.Filter
import io.github.chandrilan.syncline.engine.Problem
import io.github.chandrilan.syncline.engine.Side
import io.github.chandrilan.syncline.engine.SyncMode
import io.github.chandrilan.syncline.engine.SyncOutcome
import io.github.chandrilan.syncline.engine.SyncReport
import io.github.chandrilan.syncline.sync.approvalKey
import io.github.chandrilan.syncline.sync.askAgain
import io.github.chandrilan.syncline.sync.finished
import io.github.chandrilan.syncline.sync.needsPreview
import io.github.chandrilan.syncline.sync.toSyncTask
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TaskMappingTest {
    private val task = TaskEntity(
        name = "Photos", localPath = "/storage/emulated/0/DCIM", remote = "cloud", remotePath = "Photos/",
        direction = Direction.TwoWay, localBackup = "/storage/emulated/0/.backup", remoteBackup = ".backup",
        filters = "- *.tmp\n+ Camera/**",
    )

    @Test
    fun becomesATaskOfTheEngine() {
        val sync = task.toSyncTask()
        assertEquals("cloud:Photos", sync.remote.address)
        assertEquals(listOf(Filter(false, "*.tmp"), Filter(true, "Camera/**")), sync.filters)
        assertTrue(sync.mode is SyncMode.TwoWay)
    }

    @Test
    fun aTwoWayTaskNeedsBothBackupFolders() {
        assertThrows(IllegalArgumentException::class.java) { task.copy(localBackup = null).toSyncTask() }
        assertThrows(IllegalArgumentException::class.java) { task.copy(remoteBackup = null).toSyncTask() }
    }

    @Test
    fun aPreviewCountsUntilFoldersDirectionOrFiltersChange() {
        assertTrue(task.needsPreview())
        val approved = task.copy(approvedSetup = task.approvalKey())
        assertFalse(approved.needsPreview())
        assertFalse(approved.copy(name = "Pictures", maxDeletePercent = 50).needsPreview())
        assertTrue(approved.copy(remotePath = "Other").needsPreview())
        assertTrue(approved.copy(localPath = "/storage/emulated/0/Music").needsPreview())
        assertTrue(approved.copy(filters = "").needsPreview())
    }

    @Test
    fun oneWayTasksNeedNoPreview() {
        assertFalse(task.copy(direction = Direction.Upload).needsPreview())
    }

    @Test
    fun oneWayTasksThatDeleteNeedAPreviewOfTheirFolders() {
        val deletes = task.copy(direction = Direction.Upload, delete = true)
        assertTrue(deletes.needsPreview())
        val approved = deletes.copy(approvedSetup = deletes.approvalKey(), approvedDeletes = 9)
        assertFalse(approved.needsPreview())
        assertTrue(approved.copy(remotePath = "Other").needsPreview())
        // Another account under the same name.
        assertTrue(approved.askAgain().needsPreview())
        assertNull(approved.askAgain().approvedDeletes)
    }

    @Test
    fun recordsHowARunEnded() {
        val run = RunEntity(taskId = 1, trigger = Trigger.Manual, state = RunState.Running, startedAt = 1)

        val blocked = run.finished(SyncOutcome.Blocked(BlockReason.TooManyDeletes(Side.Remote, 9, 10, 25)), now = 2)
        assertEquals(RunState.Blocked, blocked.state)
        assertEquals(Reason.TooManyDeletes, blocked.reason)
        assertEquals(listOf(9, 10), listOf(blocked.reasonDeletes, blocked.reasonTotal))

        val changes = SyncReport(setOf(Change(Side.Local, "a", Change.Kind.Created)))
        val failed = run.finished(SyncOutcome.Failed(Problem.Other("boom"), changes), now = 2)
        assertEquals(RunState.Failed, failed.state)
        assertEquals("boom", failed.message)
        assertEquals(1, failed.created)
    }
}
