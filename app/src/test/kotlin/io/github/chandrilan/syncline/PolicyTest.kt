package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.sync.Policy
import io.github.chandrilan.syncline.sync.Safety
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.time.Duration.Companion.minutes

class PolicyTest {
    private fun failed(reason: Reason, attempt: Int = 0) = RunEntity(
        taskId = 1, trigger = Trigger.Schedule, state = RunState.Failed, startedAt = 0, reason = reason, attempt = attempt,
    )

    @Test
    fun aRejectedLoginIsNeverRetried() {
        assertNull(Policy.retryIn(failed(Reason.LoginRejected)))
    }

    @Test
    fun aLockIsWaitedOutAndNotReported() {
        val locked = failed(Reason.Locked).copy(state = RunState.Blocked)
        assertTrue(Policy.retryIn(locked)!! > 2.minutes)
        assertFalse(Policy.isProblem(locked))
    }

    @Test
    fun aKilledRcloneIsStartedAgain() {
        assertEquals(3.minutes, Policy.retryIn(failed(Reason.Other).copy(message = "")))
        assertNull(Policy.retryIn(failed(Reason.Other).copy(message = "something broke")))
    }

    @Test
    fun retriesEnd() {
        assertEquals(1.minutes, Policy.retryIn(failed(Reason.Network)))
        assertNull(Policy.retryIn(failed(Reason.Network, attempt = 6)))
    }

    @Test
    fun rulesThatNeedTheUserAreNotRetried() {
        for (reason in listOf(Reason.TooManyDeletes, Reason.FolderEmpty, Reason.BaselineUnusable, Reason.NeedsPreview)) {
            assertNull(Policy.retryIn(failed(reason).copy(state = RunState.Blocked)), reason.name)
        }
    }

    @Test
    fun onlyRunsThatDidSomethingAreWorthANotification() {
        val quiet = failed(Reason.Network).copy(state = RunState.Succeeded, reason = null)
        assertFalse(Policy.isWorthTelling(quiet))
        assertTrue(Policy.isWorthTelling(quiet.copy(created = 1)))
        assertTrue(Policy.isWorthTelling(quiet.copy(trigger = Trigger.Manual)))
    }

    @Test
    fun everyTaskGetsBackupFoldersOnTheSameStorage() {
        val task = TaskEntity(
            name = "a", localPath = "/storage/emulated/0/DCIM/Camera", remote = "cloud", remotePath = "a",
            direction = Direction.TwoWay,
        )
        val safe = Safety.withBackups(task, "7")
        assertEquals("/storage/emulated/0/.syncline-backup/7", safe.localBackup)
        assertEquals(".syncline-backup/7", safe.remoteBackup)
        assertEquals("/storage/1A2B-3C4D", Safety.volumeOf("/storage/1A2B-3C4D/Music"))
        assertNull(Safety.withBackups(task.copy(direction = Direction.Upload), "7").localBackup)
        assertEquals(task.copy(localBackup = "/x", remoteBackup = "y"), Safety.withBackups(task.copy(localBackup = "/x", remoteBackup = "y"), "7"))
    }
}
