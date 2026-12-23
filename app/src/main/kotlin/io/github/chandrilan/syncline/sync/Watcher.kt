package io.github.chandrilan.syncline.sync

import io.github.chandrilan.syncline.data.Cause
import io.github.chandrilan.syncline.data.EventEntity
import io.github.chandrilan.syncline.data.EventKind
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.ScheduleKind
import io.github.chandrilan.syncline.data.SyncDatabase
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.Comparison
import io.github.chandrilan.syncline.state.Conditions
import io.github.chandrilan.syncline.state.Statuses
import io.github.chandrilan.syncline.state.WaitReason
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

/** What the phone tells about itself right now. All times in milliseconds since 1970. */
data class PhoneState(
    val bootedAt: Long,
    /** When this process of the app was started. */
    val startedAt: Long,
    /** Whether the user ended the process before this one in the settings of Android. */
    val wasForceStopped: Boolean,
    /** Whether Android restricts the app in the background to save power. */
    val restricted: Boolean,
    val savesPower: Boolean,
)

/** Decides whether something started late, and what the likely reason is. */
object Punctuality {
    private val GRACE = 1.hours.inWholeMilliseconds

    /** Android starts work when it suits the phone, so a little later is normal. */
    fun allowance(schedule: ScheduleEntity): Long =
        if (schedule.kind == ScheduleKind.Daily) GRACE else maxOf(GRACE, 2 * step(schedule))

    fun isLate(schedule: ScheduleEntity, now: Long): Boolean = schedule.nextAt != null && now - schedule.nextAt > allowance(schedule)

    /** How many further times of [schedule] have passed since the one that was missed. */
    fun skipped(schedule: ScheduleEntity, now: Long): Int =
        ((now - (schedule.nextAt ?: now)).coerceAtLeast(0) / step(schedule)).toInt()

    /** Whether a run that nobody started by hand waited unusually long until it was carried out for the first time. */
    fun waitedLong(run: RunEntity, now: Long): Boolean =
        run.trigger != Trigger.Manual && run.state == RunState.Waiting && run.finishedAt == null && run.attempt == 0 &&
            now - run.startedAt > GRACE

    fun why(dueAt: Long, now: Long, phone: PhoneState, hasConditions: Boolean = false): Cause {
        val bootedLater = phone.bootedAt > dueAt
        return when {
            // Whatever comes long after the phone is on again has another reason.
            bootedLater && now - phone.bootedAt <= GRACE -> Cause.PhoneOff
            phone.wasForceStopped && phone.startedAt > dueAt -> Cause.ForceStopped
            hasConditions -> Cause.Conditions
            phone.restricted -> Cause.Battery
            phone.savesPower -> Cause.PowerSaving
            bootedLater -> Cause.PhoneOff
            else -> Cause.Unknown
        }
    }

    private fun step(schedule: ScheduleEntity): Long =
        if (schedule.kind == ScheduleKind.Daily) 1.days.inWholeMilliseconds
        else maxOf(schedule.intervalMinutes, ScheduleTimes.MINIMUM_INTERVAL_MINUTES) * 60_000L
}

/** Notes whether schedules start in time and whether both sides are the same afterwards. */
class Watcher(
    private val database: SyncDatabase,
    private val phone: () -> PhoneState,
    private val conditions: suspend () -> Conditions,
    private val notes: Notes,
    private val now: () -> Long = System::currentTimeMillis,
) {
    /** Tells the user. */
    interface Notes {
        fun late(task: TaskEntity, event: EventEntity)
        fun stuck(task: TaskEntity, since: Long, reason: WaitReason)
    }

    /** Called when [schedule] starts a run, before its next time is planned. */
    suspend fun due(schedule: ScheduleEntity) {
        val dueAt = schedule.nextAt ?: return
        val late = Punctuality.isLate(schedule, now())
        add(
            EventEntity(
                taskId = schedule.taskId, kind = EventKind.Start, at = now(), dueAt = dueAt, cause = if (late) Punctuality.why(dueAt, now(), phone()) else null,
                skipped = if (late) Punctuality.skipped(schedule, now()) else 0,
            ),
        )
    }

    /** Called when Android lets the app carry out [run]. */
    suspend fun performing(run: RunEntity) {
        if (!Punctuality.waitedLong(run, now())) return
        val cause = Punctuality.why(run.startedAt, now(), phone(), hasConditions = run.wifiOnly || run.chargingOnly)
        add(EventEntity(taskId = run.taskId, kind = EventKind.Wait, at = now(), dueAt = run.startedAt, cause = cause))
    }

    private suspend fun add(event: EventEntity) {
        val task = database.tasks().get(event.taskId) ?: return
        // The user knows about the others.
        val matters = event.cause in setOf(Cause.Battery, Cause.PowerSaving, Cause.Unknown)
        val tell = matters && !toldWithin(task, event.kind, DAY)
        val stored = event.copy(told = tell)
        database.events().add(stored)
        if (tell) notes.late(task, stored)
    }

    private suspend fun toldWithin(task: TaskEntity, kind: EventKind, time: Long) = database.events().lastTold(task.id, kind).let { it != null && now() - it < time }

    /** Once a day, and again with every run while something differs. */
    suspend fun wantsComparison(task: TaskEntity): Boolean {
        val last = database.events().latest(task.id, EventKind.Comparison)
        return last == null || last.differing > 0 || now() - last.at !in 0..DAY
    }

    suspend fun compared(task: TaskEntity, result: Comparison) {
        database.events().add(
            EventEntity(
                taskId = task.id, kind = EventKind.Comparison, at = now(), files = result.files, differing = result.differing.size,
                paths = result.differing.sorted().take(MOST_PATHS).joinToString("\n"),
            ),
        )
    }

    /** Finds runs that wait for something that does not come, and forgets what is old. */
    suspend fun lookAround() {
        database.events().prune(now() - KEEP)
        for (task in database.tasks().all().filter { !it.paused }) {
            val waiting = database.runs().unfinished(task.id).filter { it.state == RunState.Waiting && !it.preview && now() - it.startedAt > STUCK_AFTER }
            val run = waiting.minByOrNull { it.startedAt } ?: continue
            if (toldWithin(task, EventKind.Stuck, STUCK_AFTER)) continue
            database.events().add(EventEntity(taskId = task.id, kind = EventKind.Stuck, at = now(), dueAt = run.startedAt, told = true))
            notes.stuck(task, run.startedAt, Statuses.waitsFor(run, conditions()))
        }
    }

    private companion object {
        /** A little less, so that a daily run is compared and told about every day. */
        val DAY = 20.hours.inWholeMilliseconds
        val STUCK_AFTER = 3.days.inWholeMilliseconds
        val KEEP = 60.days.inWholeMilliseconds
        const val MOST_PATHS = 100
    }
}
