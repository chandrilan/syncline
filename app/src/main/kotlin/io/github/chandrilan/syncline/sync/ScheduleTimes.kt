package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.ScheduleKind
import java.time.Instant
import java.time.ZoneId

/** When a schedule is due. */
object ScheduleTimes {
    /** Android does not start anything more often. */
    const val MINIMUM_INTERVAL_MINUTES = 15

    /** Whether the time of [schedule] has passed without a run, for example while the phone was off or asleep. */
    fun isOverdue(schedule: ScheduleEntity, now: Instant): Boolean =
        schedule.enabled && schedule.nextAt != null && schedule.nextAt <= now.toEpochMilli()

    /**
     * The next time after [now]. An interval keeps its rhythm from [ScheduleEntity.nextAt], so late starts
     * do not add up. A time of day that a clock change skips is moved forward by the skipped time.
     */
    fun next(schedule: ScheduleEntity, now: Instant, zone: ZoneId): Instant = when (schedule.kind) {
        ScheduleKind.Daily -> {
            val today = now.atZone(zone).toLocalDate()
            (0L..2L).asSequence()
                .map { today.plusDays(it).atTime(schedule.minuteOfDay / 60, schedule.minuteOfDay % 60).atZone(zone).toInstant() }
                .first { it > now }
        }
        ScheduleKind.Interval -> {
            val step = maxOf(schedule.intervalMinutes, MINIMUM_INTERVAL_MINUTES) * 60_000L
            val last = schedule.nextAt
            // An anchor further ahead than one step is from before a change of the clock or of the interval.
            if (last == null || last > now.toEpochMilli() + step) now.plusMillis(step)
            else if (last > now.toEpochMilli()) Instant.ofEpochMilli(last)
            else Instant.ofEpochMilli(last + ((now.toEpochMilli() - last) / step + 1) * step)
        }
    }
}
