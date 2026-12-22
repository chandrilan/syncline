package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.ScheduleKind
import io.github.chandrilan.syncline.sync.ScheduleTimes
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime

class ScheduleTimesTest {
    private val berlin = ZoneId.of("Europe/Berlin")

    private fun time(text: String): Instant = ZonedDateTime.parse("$text[Europe/Berlin]").toInstant()
    private fun daily(hour: Int, minute: Int) =
        ScheduleEntity(taskId = 1, kind = ScheduleKind.Daily, minuteOfDay = hour * 60 + minute)

    /** The old app compared the minute only, so a plan for 23:15 could start at 14:15. */
    @Test
    fun aDailyTimeMeansThatHour() {
        val next = ScheduleTimes.next(daily(23, 15), time("2026-12-22T14:15:00+01:00"), berlin)
        assertEquals(time("2026-12-22T23:15:00+01:00"), next)
    }

    @Test
    fun aDailyTimeThatIsDueNowComesTomorrow() {
        val now = time("2026-12-22T23:15:00+01:00")
        assertEquals(time("2026-12-23T23:15:00+01:00"), ScheduleTimes.next(daily(23, 15), now, berlin))
    }

    @Test
    fun aTimeThatTheClockSkipsStillRunsThatNight() {
        val next = ScheduleTimes.next(daily(2, 30), time("2027-03-28T00:00:00+01:00"), berlin)
        assertEquals(time("2027-03-28T03:30:00+02:00"), next)
    }

    @Test
    fun aTimeThatTheClockRepeatsRunsOnce() {
        val first = ScheduleTimes.next(daily(2, 30), time("2027-10-31T00:00:00+02:00"), berlin)
        assertEquals(time("2027-10-31T02:30:00+02:00"), first)
        assertEquals(time("2027-11-01T02:30:00+01:00"), ScheduleTimes.next(daily(2, 30), first, berlin))
    }

    @Test
    fun anIntervalKeepsItsRhythm() {
        val hourly = ScheduleEntity(taskId = 1, kind = ScheduleKind.Interval, intervalMinutes = 60)
        val now = Instant.ofEpochMilli(10 * HOUR)
        assertEquals(now.plusMillis(HOUR), ScheduleTimes.next(hourly, now, berlin))
        val late = ScheduleTimes.next(hourly.copy(nextAt = 7 * HOUR + 5), now, berlin)
        assertEquals(Instant.ofEpochMilli(10 * HOUR + 5), late)
        assertEquals(now.plusMillis(HOUR), ScheduleTimes.next(hourly.copy(nextAt = 99 * HOUR), now, berlin))
    }

    @Test
    fun aStartThatAndroidStillOwesIsNoticed() {
        val now = Instant.ofEpochMilli(10 * HOUR)
        assertTrue(ScheduleTimes.isOverdue(daily(2, 0).copy(nextAt = 9 * HOUR), now))
        assertFalse(ScheduleTimes.isOverdue(daily(2, 0).copy(nextAt = 11 * HOUR), now))
        assertFalse(ScheduleTimes.isOverdue(daily(2, 0), now))
        assertFalse(ScheduleTimes.isOverdue(daily(2, 0).copy(nextAt = 9 * HOUR, enabled = false), now))
    }

    private companion object {
        const val HOUR = 3_600_000L
    }
}
