package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.sync.Overlap
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class OverlapTest {
    private fun run(id: Long, state: RunState, trigger: Trigger = Trigger.Schedule, wifi: Boolean = false, charging: Boolean = false) =
        RunEntity(id = id, taskId = 1, trigger = trigger, state = state, startedAt = 0, wifiOnly = wifi, chargingOnly = charging)

    private val byHand = run(0, RunState.Waiting, Trigger.Manual)
    private val photos = run(0, RunState.Waiting, Trigger.NewFiles)

    @Test
    fun aRunByHandNeverEndsTheOneAtWork() {
        val atWork = run(1, RunState.Running)
        val next = run(2, RunState.Waiting)
        val overlap = Overlap.of(byHand, listOf(next, atWork), setOf(1, 2))
        assertEquals(atWork, overlap.use)
        assertEquals(emptyList<RunEntity>(), overlap.drop)
    }

    @Test
    fun aRunByHandReplacesThoseThatWait() {
        val waiting = listOf(run(2, RunState.Waiting, charging = true), run(1, RunState.Interrupted, wifi = true))
        val overlap = Overlap.of(byHand, waiting, setOf(1, 2))
        assertNull(overlap.use)
        assertEquals(waiting, overlap.drop)
    }

    @Test
    fun newPhotosDoNotWaitForTheCharger() {
        val night = run(1, RunState.Waiting, charging = true)
        val overlap = Overlap.of(photos, listOf(night), setOf(1))
        assertNull(overlap.use)
        // The run for the photos does its work as well.
        assertEquals(listOf(night), overlap.drop)
    }

    @Test
    fun runsWithDifferentConditionsWaitSideBySide() {
        val overlap = Overlap.of(photos.copy(wifiOnly = true), listOf(run(1, RunState.Waiting, charging = true)), setOf(1))
        assertNull(overlap.use)
        assertEquals(emptyList<RunEntity>(), overlap.drop)
    }

    @Test
    fun aWeekOfflineMeansOneRun() {
        for (state in listOf(RunState.Waiting, RunState.Interrupted)) {
            assertEquals(1L, Overlap.of(photos, listOf(run(1, state)), setOf(1)).use?.id)
        }
        // While a run is at work, a second one waits for what comes after its listing.
        assertNull(Overlap.of(photos, listOf(run(1, RunState.Running)), setOf(1)).use)
    }

    @Test
    fun aRunThatAndroidForgotIsReplacedAndHistoryIsLeftAlone() {
        val lost = run(2, RunState.Waiting)
        val overlap = Overlap.of(photos, listOf(lost, run(1, RunState.Interrupted)), emptySet())
        assertNull(overlap.use)
        assertEquals(listOf(lost), overlap.drop)
    }

    @Test
    fun aPreviewIsNoSync() {
        val preview = run(1, RunState.Waiting).copy(preview = true)
        val overlap = Overlap.of(byHand, listOf(preview), setOf(1))
        assertNull(overlap.use)
        assertEquals(emptyList<RunEntity>(), overlap.drop)
    }
}
