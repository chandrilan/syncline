package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.data.Cause
import io.github.chandrilan.syncline.data.EventEntity
import io.github.chandrilan.syncline.data.EventKind
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.ScheduleKind
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.state.Reliability
import io.github.chandrilan.syncline.state.Reliability.Verdict
import io.github.chandrilan.syncline.sync.PhoneState
import io.github.chandrilan.syncline.sync.Punctuality
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PunctualityTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour
    private val due = 1_000 * day
    private val daily = ScheduleEntity(taskId = 1, kind = ScheduleKind.Daily, nextAt = due)
    private fun every(minutes: Int) = ScheduleEntity(taskId = 1, kind = ScheduleKind.Interval, intervalMinutes = minutes, nextAt = due)
    private val phone = PhoneState(bootedAt = due - 9 * day, startedAt = due - 2 * day, wasForceStopped = false, restricted = false, savesPower = false)

    @Test
    fun `a little later is in time`() {
        assertFalse(Punctuality.isLate(daily, due + 59 * minute))
        assertTrue(Punctuality.isLate(daily, due + 61 * minute))
        assertFalse(Punctuality.isLate(every(360), due + 11 * hour))
        assertFalse(Punctuality.isLate(daily.copy(nextAt = null), due + 9 * day))
    }

    @Test
    fun `counts what was skipped`() {
        assertEquals(0, Punctuality.skipped(daily, due + 23 * hour))
        assertEquals(3, Punctuality.skipped(daily, due + 3 * day + hour))
        assertEquals(10, Punctuality.skipped(every(30), due + 5 * hour))
        // As the schedule itself does.
        assertEquals(20, Punctuality.skipped(every(5), due + 5 * hour))
    }

    @Test
    fun `names the most likely reason`() {
        val now = due + 8 * hour
        assertEquals(Cause.Unknown, Punctuality.why(due, now, phone))
        assertEquals(Cause.Battery, Punctuality.why(due, now, phone.copy(restricted = true, savesPower = true)))
        assertEquals(Cause.PowerSaving, Punctuality.why(due, now, phone.copy(savesPower = true)))
        val justBooted = phone.copy(bootedAt = now - 5 * minute, startedAt = now - minute, restricted = true)
        assertEquals(Cause.PhoneOff, Punctuality.why(due, now, justBooted))
        // The phone was on for hours before anything started.
        assertEquals(Cause.Battery, Punctuality.why(due, now, justBooted.copy(bootedAt = now - 5 * hour)))
        assertEquals(Cause.ForceStopped, Punctuality.why(due, now, phone.copy(wasForceStopped = true, startedAt = now - minute, restricted = true)))
        // That was before, and the app has run since.
        assertEquals(Cause.Unknown, Punctuality.why(due, now, phone.copy(wasForceStopped = true)))
        assertEquals(Cause.Conditions, Punctuality.why(due, now, phone.copy(restricted = true), hasConditions = true))
    }

    @Test
    fun `only the first wait of a run by itself counts`() {
        val run = RunEntity(taskId = 1, trigger = Trigger.Schedule, state = RunState.Waiting, startedAt = due)
        assertTrue(Punctuality.waitedLong(run, due + 2 * hour))
        assertFalse(Punctuality.waitedLong(run, due + minute))
        assertFalse(Punctuality.waitedLong(run.copy(attempt = 1), due + 2 * hour))
        assertFalse(Punctuality.waitedLong(run.copy(state = RunState.Interrupted), due + 2 * hour))
        // Android ended the app in the middle of it.
        assertFalse(Punctuality.waitedLong(run.copy(finishedAt = due + minute), due + 2 * hour))
        assertFalse(Punctuality.waitedLong(run.copy(trigger = Trigger.Manual), due + 2 * hour))
    }

    private fun start(at: Long, cause: Cause? = null) = EventEntity(taskId = 1, kind = EventKind.Start, at = at, dueAt = at, cause = cause)
    private fun comparison(at: Long, differing: Int = 0) = EventEntity(taskId = 1, kind = EventKind.Comparison, at = at, files = 9, differing = differing)

    @Test
    fun `is only called reliable after two weeks with proof`() {
        val now = due
        fun verdict(vararg events: EventEntity) = Reliability.of(events.toList(), now).verdict
        assertEquals(Verdict.Nothing, verdict())
        assertEquals(Verdict.Collecting, verdict(start(now - 3 * day), comparison(now - 3 * day)))
        assertEquals(Verdict.Collecting, verdict(start(now - 15 * day), start(now - day)))
        val good = arrayOf(start(now - 15 * day), start(now - day), comparison(now - day))
        assertEquals(Verdict.Good, verdict(*good))
        assertEquals(Verdict.Good, verdict(*good, start(now - 2 * day, Cause.PhoneOff)))
        assertEquals(Verdict.Unexplained, verdict(*good, start(now - 2 * day, Cause.Unknown)))
        assertEquals(Verdict.Differing, verdict(*good, start(now - 2 * day, Cause.Unknown), comparison(now - 5 * day, 1)))
        // What is older than the window is forgiven.
        assertEquals(Verdict.Good, verdict(*good, comparison(now - 15 * day, 1)))
        val numbers = Reliability.of(good.toList() + start(now - 2 * day, Cause.Battery), now)
        assertEquals(listOf(2, 1, 1, 14), listOf(numbers.starts, numbers.inTime, numbers.incidents.size, numbers.days))
    }
}
