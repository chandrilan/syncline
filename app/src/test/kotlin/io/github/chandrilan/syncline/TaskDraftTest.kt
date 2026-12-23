package io.github.chandrilan.syncline

import io.github.chandrilan.syncline.data.Direction
import io.github.chandrilan.syncline.data.Reason
import io.github.chandrilan.syncline.data.ScheduleKind
import io.github.chandrilan.syncline.state.Fix
import io.github.chandrilan.syncline.state.Folder
import io.github.chandrilan.syncline.state.FolderStatus
import io.github.chandrilan.syncline.state.Start
import io.github.chandrilan.syncline.state.TaskDraft
import io.github.chandrilan.syncline.state.fixes
import io.github.chandrilan.syncline.sync.parseFilters
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class TaskDraftTest {
    private val draft = TaskDraft(localPath = "/storage/emulated/0/Notes", remote = "cloud", remotePath = "/Notes/", direction = Direction.TwoWay, start = Start.Daily)

    @Test
    fun `a stored task comes back as the same draft`() {
        for (start in Start.entries) for (direction in Direction.entries) {
            val before = draft.copy(name = "Notes", remotePath = "Notes", start = start, direction = direction, wifiOnly = start != Start.ByHand)
            val task = before.toTask().copy(localBackup = "/b")
            val folder = Folder(task, listOfNotNull(before.toSchedule(1)), FolderStatus.New)
            assertEquals(before.copy(wifiOnly = before.wifiOnly), TaskDraft.of(folder)) { "$start $direction" }
        }
    }

    @Test
    fun `is named after its folder and never deletes twice`() {
        val task = draft.copy(delete = true).toTask()
        assertEquals("Notes", task.name)
        assertEquals("Notes", task.remotePath)
        assertFalse(task.delete)
        assertEquals(ScheduleKind.Daily, draft.toSchedule(5)!!.kind)
        assertNull(draft.copy(start = Start.ByHand).toSchedule(5))
    }

    @Test
    fun `finds the line that is no filter`() {
        assertNull(draft.wrongFilter)
        assertEquals("*.tmp", draft.copy(filters = "- a\n\n*.tmp").wrongFilter)
        assertEquals("- ", draft.copy(filters = "- ").wrongFilter)
        assertEquals(3, parseFilters(TaskDraft.DEFAULT_FILTERS).size)
    }

    @Test
    fun `other folders need a new preview, another time does not`() {
        val task = draft.toTask()
        assertFalse(draft.copy(name = "x", start = Start.ByHand).needsNewPreview(task))
        assertTrue(draft.copy(remotePath = "Other").needsNewPreview(task))
    }

    @Test
    fun `deletions are only allowed in the folders that the user saw`() {
        val task = draft.copy(direction = Direction.Upload, delete = true).toTask().copy(approvedDeletes = 500)
        val same = draft.copy(direction = Direction.Upload, delete = true)
        assertEquals(500, same.copy(name = "x").toTask(task).approvedDeletes)
        assertNull(same.copy(remotePath = "Other").toTask(task).approvedDeletes)
        assertNull(same.copy(localPath = "/storage/emulated/0/Other").toTask(task).approvedDeletes)
    }

    @Test
    fun `every problem has a way out and none starts with deleting`() {
        for (reason in Reason.entries) for (direction in Direction.entries) {
            val fixes = fixes(reason, direction)
            assertTrue(fixes.isNotEmpty()) { "$reason" }
            assertFalse(fixes.first() == Fix.AllowDeletes || fixes.first() == Fix.GoOn) { "$reason" }
            // Merging again only exists for two-way tasks.
            if (direction != Direction.TwoWay) assertFalse(Fix.BringBack in fixes)
        }
    }
}
