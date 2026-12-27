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
    fun aLockIsWaitedOut() {
        val locked = failed(Reason.Locked).copy(state = RunState.Blocked)
        assertTrue(Policy.retryIn(locked)!! > 2.minutes)
        assertTrue(Policy.isProblem(locked))
    }

    @Test
    fun aKilledRcloneIsStartedAgain() {
        assertEquals(3.minutes, Policy.retryIn(failed(Reason.Other).copy(message = "")))
    }

    @Test
    fun somethingUnknownIsTriedAgainUnlessTheUserIsWatching() {
        val unknown = failed(Reason.Other).copy(message = "something broke")
        assertEquals(5.minutes, Policy.retryIn(unknown))
        assertNull(Policy.retryIn(unknown.copy(attempt = 2)))
        assertNull(Policy.retryIn(unknown.copy(trigger = Trigger.Manual)))
    }

    /** The first upload of a photo collection takes hours. */
    @Test
    fun waitingForAnotherRunNeverEndsAndIsNoFailedAttempt() {
        val waiting = failed(Reason.AlreadyRunning, attempt = 3).copy(state = RunState.Blocked)
        assertEquals(2.minutes, Policy.retryIn(waiting))
        assertEquals(3, Policy.attemptsAfter(waiting))
        assertEquals(4, Policy.attemptsAfter(failed(Reason.Network, attempt = 3)))
    }

    @Test
    fun aProblemThatStaysIsToldOnceADay() {
        val told = failed(Reason.FolderMissing).copy(finishedAt = 1_000, told = true)
        val again = failed(Reason.FolderMissing).copy(finishedAt = 1_000 + 15 * 60_000)
        assertTrue(Policy.isNews(again, before = null))
        assertFalse(Policy.isNews(again, told))
        assertTrue(Policy.isNews(again.copy(reason = Reason.LoginRejected), told))
        assertTrue(Policy.isNews(again.copy(trigger = Trigger.Manual), told))
        assertTrue(Policy.isNews(again, told.copy(state = RunState.Succeeded, reason = null)))
        assertTrue(Policy.isNews(again.copy(finishedAt = 24 * 3_600_000L), told))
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
        // A chosen place on the storage, the phone keeps its own. Shares keep theirs.
        assertEquals("Apps/Syncline-Backup/7", Safety.withBackups(task, "7", place = "Apps/Syncline-Backup").remoteBackup)
        assertEquals("a/.syncline-backup/7", Safety.withBackups(task, "7", inShares = true, place = ".syncline").remoteBackup)
        assertEquals("/storage/1A2B-3C4D", Safety.volumeOf("/storage/1A2B-3C4D/Music"))
        assertNull(Safety.withBackups(task.copy(direction = Direction.Upload), "7").localBackup)
        // The top level of these storages holds shares or buckets, not folders.
        assertEquals("a/.syncline-backup/7", Safety.withBackups(task, "7", inShares = true).remoteBackup)
        assertEquals("files/.syncline-backup/7", Safety.withBackups(task.copy(remotePath = "/files/x/y"), "7", inShares = true).remoteBackup)
        val config = "[nas]\nhost = x\ntype = smb\n\n[cloud]\ntype = webdav\n[nas2]\n"
        assertEquals(listOf(true, false, false, false), listOf("nas", "cloud", "nas2", "gone").map { Safety.hasShares(config, it) })
        assertEquals(task.copy(localBackup = "/x", remoteBackup = "y"), Safety.withBackups(task.copy(localBackup = "/x", remoteBackup = "y"), "7"))
    }
}
