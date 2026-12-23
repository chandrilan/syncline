package io.github.chandrilan.syncline.ui

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.RunEntity
import io.github.chandrilan.syncline.data.RunState
import io.github.chandrilan.syncline.data.ScheduleEntity
import io.github.chandrilan.syncline.data.ScheduleKind
import io.github.chandrilan.syncline.data.TaskEntity
import io.github.chandrilan.syncline.data.Trigger
import io.github.chandrilan.syncline.engine.Side
import io.github.chandrilan.syncline.engine.SyncProgress
import io.github.chandrilan.syncline.engine.rclone.RcloneStats
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus

/** What the pictures show. The same folders as in the draft. */
object Examples {
    private const val MINUTE = 60_000L

    private fun folder(id: Long, name: String, direction: Direction, local: String, remote: String, ago: Long, status: FolderStatus? = null) = Folder(
        task = TaskEntity(id = id, name = name, localPath = "/storage/emulated/0/$local", remote = "cloud", remotePath = remote, direction = direction, watch = id == 1L),
        schedules = if (id == 1L) emptyList() else listOf(
            ScheduleEntity(id, id, ScheduleKind.Interval, intervalMinutes = 30, wifiOnly = true, nextAt = NOW + 18 * MINUTE),
        ),
        status = status ?: FolderStatus.UpToDate(NOW - ago * MINUTE),
        lastSuccess = NOW - ago * MINUTE,
    )

    val camera = folder(1, "Kamera", Direction.Upload, "DCIM/Camera", "Fotos/Handy", 4)
    val documents = folder(2, "Dokumente", Direction.TwoWay, "Documents", "Dokumente", 12)
    val notes = folder(3, "Notizen", Direction.TwoWay, "Notizen", "Notizen", 2)
    val music = folder(4, "Musik", Direction.Download, "Music", "Musik", 380)

    val run = RunEntity(
        id = 9, taskId = 1, trigger = Trigger.Manual, state = RunState.Running, startedAt = NOW - MINUTE,
        bytes = 198_000_000, totalBytes = 310_000_000, transfers = 31, totalTransfers = 48,
    )
    private val live = SyncProgress(
        share = .638, secondsLeft = 340.0, current = "2026/IMG_20261222_184501.jpg", to = Side.Remote,
        transferring = listOf(RcloneStats.Transfer("2026/IMG_20261222_184501.jpg", 4_200_000, 3_100_000, "cloud:x"), RcloneStats.Transfer("2026/VID_20261222_190210.mp4", 98_000_000, 21_000_000, "cloud:x")),
    )
    val running = camera.copy(status = FolderStatus.Running(run, live))
    val runningBothWays = notes.copy(status = FolderStatus.Running(run.copy(taskId = 3, bytes = 40_000_000), SyncProgress(share = .129)))
    val conflict = documents.copy(status = FolderStatus.Conflicts(1), conflicts = listOf("Reise/Reiseplan.md"))

    fun problem(reason: Reason) = documents.copy(
        status = FolderStatus.NeedsYou(
            reason,
            run.copy(taskId = 2, state = RunState.Blocked, trigger = Trigger.Schedule, reason = reason, reasonDeletes = 312, reasonTotal = 842, reasonSide = Side.Local, message = "unexpected EOF"),
        ),
    )

    val safe = listOf(camera, documents, notes, music)
    val many = safe + listOf("Rezepte", "Bücher", "Scans", "Hörbücher").mapIndexed { i, name ->
        folder(10L + i, name, Direction.entries[i % 3], name, name, 5L + 3 * i, if (i == 2) FolderStatus.Paused else null)
    }
}
