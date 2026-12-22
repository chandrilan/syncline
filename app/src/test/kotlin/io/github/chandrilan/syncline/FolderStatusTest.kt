package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.state.Conditions
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.state.Headline
import io.github.chandrilan.syncline.state.Statuses
import io.github.chandrilan.syncline.state.WaitReason
import io.github.chandrilan.syncline.sync.approvalKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FolderStatusTest {
    private val task = TaskEntity(id = 1, name = "Notes", localPath = "/n", remote = "cloud", remotePath = "n", direction = Direction.TwoWay)
        .let { it.copy(approvedSetup = it.approvalKey()) }

    private fun run(state: RunState, reason: Reason? = null, id: Long = 1, wifi: Boolean = false, charging: Boolean = false) = RunEntity(
        id = id, taskId = 1, trigger = Trigger.Schedule, state = state, startedAt = 5, finishedAt = 9, reason = reason, wifiOnly = wifi, chargingOnly = charging,
    )

    private fun status(vararg runs: RunEntity, task: TaskEntity = this.task, byItself: Boolean = true, conflicts: Int = 0, now: Conditions = Conditions()) =
        Statuses.of(task, runs.toList(), byItself, conflicts, now)

    @Test
    fun `the run at work counts, not a newer one that waits`() {
        assertTrue(status(run(RunState.Running, id = 1), run(RunState.Waiting, id = 2)) is FolderStatus.Running)
    }

    @Test
    fun `says what a run waits for`() {
        val waiting = run(RunState.Waiting, wifi = true, charging = true)
        assertEquals(FolderStatus.Waiting(WaitReason.Online), status(waiting, now = Conditions(online = false, unmetered = false)))
        assertEquals(FolderStatus.Waiting(WaitReason.Wifi), status(waiting, now = Conditions(unmetered = false, charging = false)))
        assertEquals(FolderStatus.Waiting(WaitReason.Charger), status(waiting, now = Conditions(charging = false)))
        assertEquals(FolderStatus.Waiting(WaitReason.Android), status(waiting))
        assertEquals(FolderStatus.Waiting(WaitReason.Problem(Reason.Network)), status(run(RunState.Waiting, Reason.Network)))
    }

    @Test
    fun `a problem that passes only needs the user if nothing else starts a run`() {
        val offline = run(RunState.Failed, Reason.Network)
        assertFalse(status(offline).isYourTurn)
        assertTrue(status(offline, byItself = false).isYourTurn)
        assertTrue(status(offline, task = task.copy(paused = true)).isYourTurn)
    }

    @Test
    fun `everything else is the user's turn`() {
        for (reason in Reason.entries - Statuses.PASSING) assertTrue(status(run(RunState.Blocked, reason)).isYourTurn) { "$reason" }
        assertTrue(status(run(RunState.Succeeded), task = task.copy(loginRejected = true)).isYourTurn)
        assertTrue(status(task = task.copy(approvedSetup = null)).isYourTurn)
        assertEquals(FolderStatus.Conflicts(2), status(run(RunState.Succeeded), conflicts = 2))
    }

    @Test
    fun `nothing is called safe that never was copied`() {
        val done = FolderStatus.UpToDate(1)
        assertEquals(Headline.Safe, Statuses.headline(listOf(done, FolderStatus.Paused)))
        assertEquals(Headline.NotYet, Statuses.headline(listOf(done, FolderStatus.New)))
        assertEquals(Headline.NotYet, Statuses.headline(listOf(done, FolderStatus.Stopped(1))))
        assertEquals(Headline.Paused, Statuses.headline(listOf(FolderStatus.Paused)))
        assertEquals(Headline.Empty, Statuses.headline(emptyList()))
        assertEquals(Headline.YourTurn(1, others = true), Statuses.headline(listOf(FolderStatus.Conflicts(1), FolderStatus.Running(run(RunState.Running)))))
    }
}
